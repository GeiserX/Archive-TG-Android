package io.github.geiserx.tgarchive.ui.navigation

import android.content.Context
import android.os.Build
import coil3.ImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.map.Mapper
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.Options
import coil3.serviceLoaderEnabled
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.media.MediaPolicy
import io.github.geiserx.tgarchive.session.Session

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
                if (client != null) add(OkHttpNetworkFetcherFactory(callFactory = { client }))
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
