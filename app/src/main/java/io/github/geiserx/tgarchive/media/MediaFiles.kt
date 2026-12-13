package io.github.geiserx.tgarchive.media

import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.session.Session
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Request

/** Bytes of staged originals kept at most; the oldest go first (PRIVACY.md). */
const val STAGING_BUDGET = 300L * 1024 * 1024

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
 * A Save As waiting for the system picker: the item and the session it was
 * asked in. It lives only in memory, so a picker that returns after process
 * death, sign-out or Clear Cache finds nothing to finish.
 */
class PendingSave internal constructor(val generation: Long, val target: MediaTarget)

/**
 * Original files staged for Open, Share and Save As (docs/DESIGN.md
 * "Documents and export"), under `<root>/g<generation>/<ref hash>/<key hash>/<name>`.
 *
 * Each request fetches the original again through the session's own client,
 * so the server checks access every time; its HTTP cache only revalidates.
 * Each transfer streams to its own temporary file, renamed over the final
 * name in one step when complete, so a cancelled or failed download leaves
 * nothing behind and two transfers of one item never touch each other's
 * file. The whole root is derived data: [wipe] deletes it on sign-out and on
 * Clear Cache, after [cancelAll] stopped every transfer and forgot every
 * pending Save As.
 *
 * @param assets opens a bundled demo file by its asset path.
 * @param byExtension the platform's extension to MIME table.
 */
class MediaFiles(
    val root: File,
    private val assets: (String) -> InputStream,
    private val byExtension: (String) -> String?,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val budget: Long = STAGING_BUDGET,
) {
    private val running = mutableSetOf<Job>()
    private val saves = mutableMapOf<String, PendingSave>()

    /**
     * Stages the original of [target] for [session]. [current] reads the
     * active session again before and after the transfer: a session that
     * ended or lost download rights in between gets nothing.
     */
    suspend fun stage(session: Session, target: MediaTarget, current: () -> Session?): StagedFile = tracked {
        check(session, target, current)
        val source = MediaPolicy.original(session, target)
        if (source == MediaSource.Missing) throw MediaFileException(FileFailure.MISSING)
        val name = MediaFileNames.stagedName(target.media)
        val mime = MediaFileNames.mimeType(target.media, byExtension)
        withContext(io) {
            val directory = File(root, "g${session.generation}")
                .resolve(MediaFileNames.directory(target.ref))
                .resolve(MediaFileNames.directory(target.key.orEmpty()))
            // A generated name of its own: another transfer of the same item never deletes it.
            val partial = local {
                if (!directory.isDirectory && !directory.mkdirs()) throw MediaFileException(FileFailure.FAILED)
                File.createTempFile(".transfer-", ".part", directory)
            }
            try {
                transfer(session, source, partial)
                check(session, target, current)
                // rename(2) replaces an older copy in one step; readers of it keep their bytes.
                val destination = File(directory, name)
                if (!partial.renameTo(destination)) throw MediaFileException(FileFailure.FAILED)
                // The shown name is the cleaned one: a share target sees no path.
                StagedFile(destination, mime, name)
            } finally {
                partial.delete()
            }
        }
    }

    /** Remembers a Save As until the picker returns; the token is all the screen keeps. */
    fun holdSave(generation: Long, target: MediaTarget): String {
        val token = UUID.randomUUID().toString()
        synchronized(saves) { saves[token] = PendingSave(generation, target) }
        return token
    }

    /** The Save As [token] names, once; null after process death, sign-out or Clear Cache. */
    fun takeSave(token: String?): PendingSave? = token?.let { synchronized(saves) { saves.remove(it) } }

    /**
     * Finishes a Save As the picker returned: [current] must still be the
     * session it was asked in, with download rights. The original is fetched
     * again, so the server rechecks access, then copied to [output]. The
     * copy is a transfer like any other: [cancelAll] stops it. Any failure or
     * cancellation calls [discard] so the half-written document goes.
     */
    suspend fun export(
        save: PendingSave,
        current: () -> Session?,
        output: () -> OutputStream?,
        discard: () -> Unit,
    ): Unit = tracked {
        var complete = false
        try {
            val session = current()
            if (session == null || session.generation != save.generation) throw MediaFileException(FileFailure.SESSION_ENDED)
            val staged = stage(session, save.target, current)
            withContext(io) {
                local {
                    (output() ?: throw MediaFileException(FileFailure.FAILED)).use { out ->
                        staged.file.inputStream().use { copy(it, out) }
                    }
                }
            }
            check(session, save.target, current)
            complete = true
        } finally {
            if (!complete) {
                withContext(NonCancellable + io) {
                    try {
                        discard()
                    } catch (_: Exception) {
                        // Best effort: the failure the caller sees is the one that stopped the copy.
                    }
                }
            }
        }
    }

    /** Cancels every transfer in flight, forgets every pending Save As, and waits for the transfers to clean up. */
    suspend fun cancelAll() {
        synchronized(saves) { saves.clear() }
        val jobs = synchronized(running) { running.toList() }
        jobs.forEach { it.cancel() }
        jobs.forEach { it.join() }
    }

    /** Deletes every staged file. A copy the user saved elsewhere is theirs and survives. */
    suspend fun wipe() = withContext(io) { root.deleteRecursively() }

    /** Runs [block] as a transfer [cancelAll] can stop; nested calls in one job count once. */
    private suspend fun <T> tracked(block: suspend () -> T): T {
        val job = currentCoroutineContext().job
        val added = synchronized(running) { running.add(job) }
        try {
            return block()
        } finally {
            if (added) synchronized(running) { running.remove(job) }
        }
    }

    private fun check(session: Session, target: MediaTarget, current: () -> Session?) {
        val now = current()
        if (now == null || now.generation != session.generation) throw MediaFileException(FileFailure.SESSION_ENDED)
        if (!MediaPolicy.canDownload(now, target.media)) throw MediaFileException(FileFailure.DOWNLOADS_OFF)
    }

    /**
     * Local disk work: a full disk, a name the file system refuses or a
     * provider that cannot write becomes [FileFailure.FAILED]; a cancellation stays one.
     */
    private suspend fun <T> local(block: suspend () -> T): T = try {
        block()
    } catch (_: IOException) {
        currentCoroutineContext().ensureActive()
        throw MediaFileException(FileFailure.FAILED)
    }

    /** Streams [source] into [into]. */
    private suspend fun transfer(session: Session, source: MediaSource, into: File) {
        when (source) {
            is MediaSource.Asset -> {
                val input = try {
                    assets(source.path.trimStart('/'))
                } catch (_: FileNotFoundException) {
                    throw MediaFileException(FileFailure.MISSING)
                } catch (_: IOException) {
                    throw MediaFileException(FileFailure.FAILED)
                }
                input.use { local { into.outputStream().use { out -> copy(it, out) } } }
            }
            is MediaSource.Remote -> {
                val client = MediaPolicy.client(session) ?: throw MediaFileException(FileFailure.FAILED)
                val call = client.newCall(Request.Builder().url(source.url).build())
                cancelling(call) {
                    val response = try {
                        call.execute()
                    } catch (_: IOException) {
                        currentCoroutineContext().ensureActive()
                        throw MediaFileException(FileFailure.FAILED)
                    }
                    response.use {
                        when (response.code) {
                            200 -> local { into.outputStream().use { out -> copy(response.body.byteStream(), out) } }
                            401 -> throw MediaFileException(FileFailure.SESSION_ENDED)
                            403 -> throw MediaFileException(FileFailure.DOWNLOADS_OFF)
                            404 -> throw MediaFileException(FileFailure.MISSING)
                            else -> throw MediaFileException(FileFailure.FAILED)
                        }
                    }
                }
            }
            MediaSource.Missing -> throw MediaFileException(FileFailure.MISSING)
        }
    }

    /**
     * Runs [block] with [call] cancelled the moment this coroutine is: a
     * thread blocked in the headers or a body read cannot see a cancellation
     * itself, so a guard on another thread ends the call and the read fails at once.
     */
    private suspend fun <T> cancelling(call: Call, block: suspend () -> T): T = coroutineScope {
        val guard = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            block()
        } finally {
            guard.cancel()
        }
    }

    private suspend fun copy(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(64 * 1024)
        val context = currentCoroutineContext()
        while (true) {
            context.ensureActive()
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
        }
    }
}
