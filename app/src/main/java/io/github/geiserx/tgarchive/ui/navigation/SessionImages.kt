package io.github.geiserx.tgarchive.ui.navigation

import android.content.Context
import android.os.Build
import coil3.Extras
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.getExtra
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.intercept.Interceptor
import coil3.map.Mapper
import coil3.network.DeDupeConcurrentRequestStrategy
import coil3.network.NetworkClient
import coil3.network.NetworkFetcher
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.okhttp.asNetworkClient
import coil3.request.CachePolicy
import coil3.request.ImageResult
import coil3.request.Options
import coil3.serviceLoaderEnabled
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.media.MediaPolicy
import io.github.geiserx.tgarchive.session.Session
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Call
import okhttp3.OkHttpClient

/**
 * Builds and keeps the image loader of the active session (docs/DESIGN.md
 * "One transport"):
 *
 * - Archive files go through the session's own OkHttp client, so they carry its
 *   cookie, its HTTP cache and its access rules. The demo has no client, so its
 *   loader has no network fetcher at all and can only read bundled assets.
 * - A [MediaRequest] model (avatars) resolves through
 *   `session.repository.source(...)`; bundled files load from
 *   `file:///android_asset/<path>`.
 * - Coil's service loader is off, so no fetcher with Coil's default client
 *   joins in, and there is no Coil disk cache: the session's HTTP cache holds
 *   the files and is wiped with the session. The memory cache is off too, so
 *   every image goes past the server's access check (the HTTP cache revalidates).
 *
 * Downloads stay bounded. Coil runs one request per URL at a time, and the
 * ones that waited revalidate through the HTTP cache. At most [LIST_ORIGINALS]
 * originals load for a list at once, from the first byte to the decoded bitmap,
 * and a picture that leaves the screen stops its download ([CancellingClient]).
 *
 * One loader per session generation: a new session shuts the old loader down.
 */
class SessionImages(context: Context) {
    private val app = context.applicationContext
    private var current: Pair<Long, ImageLoader>? = null

    /** The loader of [session], built on first use. */
    @Synchronized
    fun loaderFor(session: Session): ImageLoader {
        current?.let { (generation, loader) -> if (generation == session.generation) return loader }
        current?.second?.shutdown()
        val loader = build(session)
        current = session.generation to loader
        return loader
    }

    /** Drops decoded images (sign-out, Clear Cache). The next session builds a new loader anyway. */
    @Synchronized
    fun clear() {
        current?.second?.memoryCache?.clear()
    }

    private fun build(session: Session): ImageLoader {
        val client = MediaPolicy.client(session)
        return ImageLoader.Builder(app)
            .serviceLoaderEnabled(false)
            .diskCache(null)
            // No pre-network memory hits: a decoded image shows again only after
            // the server lets the request through, so a revoked file stays hidden.
            .memoryCachePolicy(CachePolicy.DISABLED)
            .components {
                add(SessionMediaMapper(session))
                add(ListOriginalLimit())
                if (client != null) add(networkFetcher(client))
                // Animated WebP stickers and GIFs; the platform decoder needs API 28.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(AnimatedImageDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .build()
    }
}

/** Marks the original of a photo that a list loads over its thumbnail. */
internal val ListOriginal = Extras.Key(default = false)

private const val LIST_ORIGINALS = 3

private class ListOriginalLimit : Interceptor {
    private val permits = Semaphore(LIST_ORIGINALS)

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult =
        if (chain.request.getExtra(ListOriginal)) permits.withPermit { chain.proceed() } else chain.proceed()
}

@OptIn(ExperimentalCoilApi::class)
private fun networkFetcher(client: OkHttpClient) = NetworkFetcher.Factory(
    networkClient = { CancellingClient(client) },
    concurrentRequestStrategy = { DeDupeConcurrentRequestStrategy() },
)

/**
 * Coil's OkHttp client cancels a call only until its headers arrive, and then
 * reads the body to the end. This one cancels the call at any point.
 */
internal class CancellingClient(private val calls: Call.Factory) : NetworkClient {
    override suspend fun <T> executeRequest(
        request: NetworkRequest, block: suspend (response: NetworkResponse) -> T,
    ): T = coroutineScope {
        val call = AtomicReference<Call>()
        val done = AtomicBoolean()
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { if (!done.get()) call.get()?.cancel() }
        }
        try {
            Call.Factory { calls.newCall(it).also(call::set) }.asNetworkClient().executeRequest(request, block)
        } finally {
            done.set(true)
            watcher.cancel()
        }
    }
}

/** Turns a [MediaRequest] into what Coil fetches: a URL, a bundled asset, or nothing. */
internal class SessionMediaMapper(private val session: Session) : Mapper<MediaRequest, String> {
    override fun map(data: MediaRequest, options: Options): String? = session.repository.source(data).model()
}

/** The Coil model of a media source, or null when it must not load. */
internal fun MediaSource.model(): String? = when (this) {
    is MediaSource.Remote -> url.toString()
    is MediaSource.Asset -> "file:///android_asset/" + path.trimStart('/')
    MediaSource.Missing -> null
}
