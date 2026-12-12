package io.github.geiserx.tgarchive.media

import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.session.Session
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.Request

/** A file staged in the app's private cache, ready for a content URI. */
data class StagedFile(val file: File, val mimeType: String, val displayName: String)

/** Why a file did not stage. Each reason has its own message. */
enum class FileFailure {
    DOWNLOADS_OFF, MISSING, SESSION_ENDED, FAILED,

    /** No installed app opens this type. */
    NO_APP,
}

class MediaFileException(val failure: FileFailure) : Exception(failure.name)

/**
 * Original files staged for Open, Share and Save As (docs/DESIGN.md
 * "Documents and export"), under `<root>/g<generation>/<ref hash>/<key hash>/<name>`.
 *
 * Each request fetches the original again through the session's own client,
 * so the server checks access every time; its HTTP cache only revalidates.
 * The file streams to a `.part` file and is renamed when complete, so a
 * cancelled or failed download leaves nothing behind. The whole root is
 * derived data: [wipe] deletes it on sign-out and on Clear Cache.
 *
 * @param assets opens a bundled demo file by its asset path.
 * @param byExtension the platform's extension to MIME table.
 */
class MediaFiles(
    val root: File,
    private val assets: (String) -> InputStream,
    private val byExtension: (String) -> String?,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val running = mutableSetOf<Job>()

    /**
     * Stages the original of [target] for [session]. [current] reads the
     * active session again before and after the transfer: a session that
     * ended or lost download rights in between gets nothing.
     */
    suspend fun stage(session: Session, target: MediaTarget, current: () -> Session?): StagedFile {
        check(session, target, current)
        val source = MediaPolicy.original(session, target)
        if (source == MediaSource.Missing) throw MediaFileException(FileFailure.MISSING)
        val name = MediaFileNames.stagedName(target.media)
        val mime = MediaFileNames.mimeType(target.media, byExtension)
        val job = currentCoroutineContext().job
        synchronized(running) { running += job }
        try {
            return withContext(io) {
                val directory = File(root, "g${session.generation}")
                    .resolve(MediaFileNames.directory(target.ref))
                    .resolve(MediaFileNames.directory(target.key.orEmpty()))
                if (!directory.isDirectory && !directory.mkdirs()) throw MediaFileException(FileFailure.FAILED)
                val destination = File(directory, name)
                val partial = File(directory, "$name.part")
                try {
                    open(session, source).use { input ->
                        partial.outputStream().use { output -> copy(input, output) }
                    }
                    check(session, target, current)
                    if (destination.exists() && !destination.delete()) throw MediaFileException(FileFailure.FAILED)
                    if (!partial.renameTo(destination)) throw MediaFileException(FileFailure.FAILED)
                    // The shown name is the cleaned one: a share target sees no path.
                    StagedFile(destination, mime, name)
                } finally {
                    partial.delete()
                }
            }
        } finally {
            synchronized(running) { running -= job }
        }
    }

    /** Cancels every staging in flight and waits for it to clean up. */
    suspend fun cancelAll() {
        val jobs = synchronized(running) { running.toList() }
        jobs.forEach { it.cancel() }
        jobs.forEach { it.join() }
    }

    /** Deletes every staged file. A copy the user saved elsewhere is theirs and survives. */
    suspend fun wipe() = withContext(io) { root.deleteRecursively() }

    private fun check(session: Session, target: MediaTarget, current: () -> Session?) {
        val now = current()
        if (now == null || now.generation != session.generation) throw MediaFileException(FileFailure.SESSION_ENDED)
        if (!MediaPolicy.canDownload(now, target.media)) throw MediaFileException(FileFailure.DOWNLOADS_OFF)
    }

    private suspend fun open(session: Session, source: MediaSource): InputStream = when (source) {
        is MediaSource.Asset -> try {
            assets(source.path.trimStart('/'))
        } catch (_: FileNotFoundException) {
            throw MediaFileException(FileFailure.MISSING)
        }
        is MediaSource.Remote -> {
            val client = MediaPolicy.client(session) ?: throw MediaFileException(FileFailure.FAILED)
            val call = client.newCall(Request.Builder().url(source.url).build())
            val cancel = currentCoroutineContext().job.invokeOnCompletion { call.cancel() }
            val response = try {
                call.execute()
            } catch (_: IOException) {
                cancel.dispose()
                currentCoroutineContext().ensureActive()
                throw MediaFileException(FileFailure.FAILED)
            }
            when (response.code) {
                200 -> object : java.io.FilterInputStream(response.body.byteStream()) {
                    override fun close() {
                        cancel.dispose()
                        response.close()
                    }
                }
                else -> {
                    cancel.dispose()
                    response.close()
                    throw MediaFileException(when (response.code) {
                        401 -> FileFailure.SESSION_ENDED
                        403 -> FileFailure.DOWNLOADS_OFF
                        404 -> FileFailure.MISSING
                        else -> FileFailure.FAILED
                    })
                }
            }
        }
        MediaSource.Missing -> throw MediaFileException(FileFailure.MISSING)
    }

    private suspend fun copy(input: InputStream, output: java.io.OutputStream) {
        val buffer = ByteArray(64 * 1024)
        val context = currentCoroutineContext()
        while (true) {
            context.ensureActive()
            val read = try {
                input.read(buffer)
            } catch (_: IOException) {
                context.ensureActive()
                throw MediaFileException(FileFailure.FAILED)
            }
            if (read < 0) break
            output.write(buffer, 0, read)
        }
    }
}
