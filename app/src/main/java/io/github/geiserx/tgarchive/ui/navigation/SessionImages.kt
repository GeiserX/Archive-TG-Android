package io.github.geiserx.tgarchive.ui.navigation

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import coil3.Extras
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.getExtra
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.intercept.Interceptor
import coil3.map.Mapper
import coil3.memory.MemoryCache
import coil3.network.DeDupeConcurrentRequestStrategy
import coil3.network.NetworkClient
import coil3.network.NetworkFetcher
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.okhttp.asNetworkClient
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.request.Options
import coil3.serviceLoaderEnabled
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.media.MediaPolicy
import io.github.geiserx.tgarchive.session.Session
import io.github.geiserx.tgarchive.ui.shared.Avatar
import io.github.geiserx.tgarchive.ui.shared.clearRefusals
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer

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
 *   the files and is wiped with the session. Requests do not use the memory cache
 *   either, so every image goes past the server's access check (the HTTP cache
 *   revalidates). Only [Avatar] keeps its pictures there, to show while that check runs.
 *
 * Downloads stay bounded. Coil runs one request per URL at a time, and the
 * ones that waited revalidate through the HTTP cache. At most [LIST_ORIGINALS]
 * originals load for a list at once, from the first byte to the decoded bitmap,
 * and a picture that leaves the screen stops its download ([CancellingClient]).
 * Such an original stops at [LIST_ORIGINAL_BYTES], whatever size the server
 * told, and does not load at all while Data Saver is on. [clear] ends every
 * load, also the ones that still wait for their turn.
 *
 * One loader per session generation: a new session shuts the old loader down.
 */
class SessionImages(
    context: Context,
    /** Data Saver holds this app back on the network it uses now. */
    private val savesData: () -> Boolean = { context.savesData() },
) {
    private val app = context.applicationContext
    private val loads = Loads()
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

    /** Ends every load and drops decoded images and refusals (sign-out, Clear Cache). A picture that shows later starts a new load. */
    @Synchronized
    fun clear() {
        loads.stop()
        current?.second?.let { loader ->
            loader.memoryCache?.clear()
            clearRefusals(loader)
        }
    }

    private fun build(session: Session): ImageLoader {
        val client = MediaPolicy.client(session)
        return ImageLoader.Builder(app)
            .serviceLoaderEnabled(false)
            .diskCache(null)
            .memoryCache { MemoryCache.Builder().maxSizeBytes(AVATAR_BYTES).build() }
            // No pre-network memory hits: a decoded image shows again only after
            // the server lets the request through, so a revoked file stays hidden.
            .memoryCachePolicy(CachePolicy.DISABLED)
            .components {
                add(SessionMediaMapper(session))
                add(loads)
                add(ListOriginalLimit { client != null && savesData() })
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

/** Room for the avatars of a few screens of chats. */
private const val AVATAR_BYTES = 16L * 1024 * 1024

/** A bigger original stays in the viewer: a list shows its thumbnail. */
internal const val LIST_ORIGINAL_BYTES = 5L * 1024 * 1024

/** The original is left for the viewer: it is too big for a list, or Data Saver is on. */
internal class LeftForViewer : IOException("Loads in the viewer only")

/** [SessionImages.clear] ended the load. Nothing else loads in its place. */
internal class LoadStopped : IOException("Stopped")

private class ListOriginalLimit(private val savesData: () -> Boolean) : Interceptor {
    private val permits = Semaphore(LIST_ORIGINALS)

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        if (!chain.request.getExtra(ListOriginal)) return chain.proceed()
        return permits.withPermit {
            if (savesData()) ErrorResult(null, chain.request, LeftForViewer()) else chain.proceed()
        }
    }
}

/** Every load of a session, so that all of them can end at once, whatever each one waits for. */
private class Loads : Interceptor {
    private val turn = AtomicReference(Job())

    fun stop() = turn.getAndSet(Job()).cancel()

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult = coroutineScope {
        // Taken before the load starts: a stop from here on ends it.
        val turn = turn.get()
        val load = async { chain.proceed() }
        val end = turn.invokeOnCompletion { load.cancel() }
        try {
            load.await()
        } catch (cancelled: CancellationException) {
            ensureActive() // the picture itself went away
            ErrorResult(null, chain.request, LoadStopped())
        } finally {
            end.dispose()
        }
    }
}

/** Data Saver is on for this app, and the network it uses now is metered. */
internal fun Context.savesData(): Boolean {
    val network = getSystemService(ConnectivityManager::class.java) ?: return false
    return network.isActiveNetworkMetered &&
        network.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
}

@OptIn(ExperimentalCoilApi::class)
private fun networkFetcher(client: OkHttpClient): NetworkFetcher.Factory {
    // The same pool, cache and rules, with an end to every body.
    val limited = client.newBuilder().addInterceptor { chain ->
        val response = chain.proceed(chain.request())
        // Closing a body alone reads on for a moment, to reuse the connection and fill the cache.
        fun leave(): Nothing {
            chain.call().cancel()
            response.close()
            throw LeftForViewer()
        }
        if (response.body.contentLength() > LIST_ORIGINAL_BYTES) leave()
        val body = object : ForwardingSource(response.body.source()) {
            private var left = LIST_ORIGINAL_BYTES
            override fun read(sink: Buffer, byteCount: Long): Long {
                val count = super.read(sink, minOf(byteCount, left + 1))
                if (count > 0) left -= count
                if (left < 0) leave()
                return count
            }
        }.buffer()
        response.newBuilder()
            .body(body.asResponseBody(response.body.contentType(), response.body.contentLength())).build()
    }.build()
    return NetworkFetcher.Factory(
        networkClient = { CancellingClient { if (it.extras[ListOriginal] == true) limited else client } },
        concurrentRequestStrategy = { DeDupeConcurrentRequestStrategy() },
    )
}

/**
 * Coil's OkHttp client cancels a call only until its headers arrive, and then
 * reads the body to the end. This one cancels the call at any point.
 */
internal class CancellingClient(private val calls: (NetworkRequest) -> Call.Factory) : NetworkClient {
    override suspend fun <T> executeRequest(
        request: NetworkRequest, block: suspend (response: NetworkResponse) -> T,
    ): T = coroutineScope {
        val call = AtomicReference<Call>()
        val done = AtomicBoolean()
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { if (!done.get()) call.get()?.cancel() }
        }
        try {
            Call.Factory { calls(request).newCall(it).also(call::set) }.asNetworkClient().executeRequest(request, block)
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
