package io.github.geiserx.tgarchive.media

import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.session.Session
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Request

/**
 * Bytes of staged originals to keep; the oldest go first (PRIVACY.md). A target: the newest
 * file stays even when it alone is larger, and so do files a Save As still reads.
 */
const val STAGING_BUDGET = 300L * 1024 * 1024

// The directory of its own each Save As stages into.
private const val OWN = ".own-"

/** How long a finished save waits for the name its provider gave the file. */
private const val NAME_WAIT_MS = 1_000L

/** How long a stopped save waits for its provider to let go. */
private const val PROVIDER_WAIT_MS = 2_000L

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
class PendingSave internal constructor(val generation: Long, val target: MediaTarget, internal val staged: File? = null)

/**
 * What a file action tells the reader: why it failed, or the name of the file
 * it [saved], null when the provider did not tell it. Each one is its own
 * object, so two alike in a row are still two.
 */
class FileNotice internal constructor(val failure: FileFailure?, val saved: String? = null) {
    /** Set once the reader sees it: the screen it came up on, and the frame time. Here, so a rotation keeps it. */
    internal var shown: Shown? = null

    internal class Shown(val screen: Any, val since: Long)
}

/**
 * The Save As copy running or last ended: [notice] is null while it runs.
 * It belongs to [MediaFiles], not to a screen, so a rotation or a new screen
 * sees it.
 */
data class ExportStatus(val generation: Long, val target: MediaTarget, val notice: FileNotice? = null, internal val id: Long = 0) {
    val failure: FileFailure? get() = notice?.failure
}

/**
 * Original files staged for Open, Share and Save As (docs/DESIGN.md
 * "Documents and export"), under `<root>/<process>-g<generation>/<ref hash>/<key hash>/<name>`;
 * a Save As copy sits one directory deeper, in a directory of its own.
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
    // Save As copies run here, outside any screen, until they finish or [cancelAll] stops them.
    private val exports: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    // The active session as the app knows it, not as a screen last saw it; null in unit tests.
    private val live: (() -> Session?)? = null,
) {
    // Generations start again in each process. A file an earlier one could not delete never stands in a new session's folder.
    private val process = UUID.randomUUID().toString()

    /** Where the files of one session stand. */
    internal fun folder(generation: Long) = File(root, "$process-g$generation")
    private val running = mutableSetOf<Job>()
    private val saves = mutableMapOf<String, PendingSave>()
    private val exportIds = AtomicLong()
    // A provider is still being asked for a name. It can hang, so only one is asked at a time.
    private val naming = AtomicBoolean()
    // Renames, trims and pins of staged files happen one at a time.
    private val staging = Any()
    // Staged files exports still read, with how many read each; trimming and deletes skip them.
    private val pinned = mutableMapOf<File, Int>()

    /** The Save As copy running or last ended, for whichever screen shows now. */
    var exporting by mutableStateOf<ExportStatus?>(null)
        private set

    // A failed Open, Share or Save As staging, with its session's generation.
    private var stagingFailure by mutableStateOf<Pair<Long, FileNotice>?>(null)

    /**
     * What to tell the reader in session [generation], on whichever screen is open: a failed
     * Open, Share or Save As staging, else how the last Save As copy ended.
     */
    fun notice(generation: Long?): FileNotice? =
        stagingFailure?.takeIf { it.first == generation }?.second
            ?: exporting?.takeIf { it.generation == generation }?.notice

    fun failure(generation: Long?): FileFailure? = notice(generation)?.failure

    /**
     * Shows [failure] of session [generation] until [dismissFailures] or the next action. It replaces
     * how a Save As copy ended if the reader saw that, so that one does not come back after it.
     */
    fun fail(generation: Long, failure: FileFailure) {
        synchronized(running) { if (exporting?.notice?.shown != null) exporting = null }
        stagingFailure = generation to FileNotice(failure)
    }

    /** The reader saw the notice shown: how a Save As copy behind it ended shows next. */
    fun dismissFailure() {
        if (stagingFailure != null) stagingFailure = null else dismissExportFailure()
    }

    /** [dismissFailure], only while [notice] is still the one shown. */
    fun dismiss(generation: Long, notice: FileNotice) {
        if (notice(generation) === notice) dismissFailure()
    }

    /** A new Open, Share or Save As starts: no older failure shows any more. */
    fun dismissFailures() {
        stagingFailure = null
        dismissExportFailure()
    }

    /** A Save As copy is running. One runs at a time, so its failure always reaches the screen. */
    val exportBusy: Boolean
        get() = exporting?.let { it.notice == null } == true

    /**
     * Stages the original of [target] for [session]. [current] reads the
     * active session again before and after the transfer: a session that
     * ended or lost download rights in between gets nothing.
     */
    suspend fun stage(
        session: Session,
        target: MediaTarget,
        own: Boolean = false,
        onStaged: (StagedFile) -> Unit = {},
        current: () -> Session?,
    ): StagedFile = stage(session, target, current, pin = false, own = own, onStaged = onStaged)

    /**
     * [own] stages into a directory of its own, for a Save As: its cleanup can then delete the
     * file without touching the copy an Open or Share of the same item staged. [onStaged] sees
     * the file under the lock, right after the pin, so a caller cancelled before this returns
     * can still release it.
     */
    private suspend fun stage(
        session: Session,
        target: MediaTarget,
        current: () -> Session?,
        pin: Boolean,
        own: Boolean,
        onStaged: (StagedFile) -> Unit = {},
    ): StagedFile = tracked {
        check(session, target, current)
        val source = MediaPolicy.original(session, target)
        if (source == MediaSource.Missing) throw MediaFileException(FileFailure.MISSING)
        val name = MediaFileNames.stagedName(target.media)
        val mime = MediaFileNames.mimeType(target.media, byExtension)
        withContext(io) {
            val directory = folder(session.generation)
                .resolve(MediaFileNames.directory(target.ref))
                .resolve(MediaFileNames.directory(target.key.orEmpty()))
                .let { if (own) it.resolve("$OWN${UUID.randomUUID()}") else it }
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
                // The shown name is the cleaned one: a share target sees no path.
                val staged = StagedFile(destination, mime, name)
                synchronized(staging) {
                    if (!partial.renameTo(destination)) throw MediaFileException(FileFailure.FAILED)
                    destination.setLastModified(System.currentTimeMillis())
                    if (pin) pinned[destination] = (pinned[destination] ?: 0) + 1
                    onStaged(staged)
                    trim(keep = destination)
                }
                staged
            } finally {
                partial.delete()
                if (own) directory.delete() // Only when empty: nothing staged.
            }
        }
    }

    /**
     * Deletes the oldest staged originals until all of them fit in [budget].
     * [keep], the file just staged, always stays, even when it alone is larger.
     * A transfer still writing (a `.transfer-` file) is never counted or touched,
     * nor is a file an export still reads. An app reading an older file
     * through an open descriptor keeps its bytes. Runs under [staging].
     */
    private fun trim(keep: File) {
        val staged = root.walkTopDown().filter { it.isFile && !it.name.startsWith(".transfer-") }.toList()
        var total = staged.sumOf { it.length() }
        for (file in staged.sortedBy { it.lastModified() }) {
            if (total <= budget) break
            if (file == keep || file in pinned) continue
            val size = file.length()
            if (delete(file)) total -= size
        }
    }

    /** Deletes [file], and the directory of its own a Save As staged it in once empty. */
    private fun delete(file: File): Boolean {
        val deleted = file.delete()
        file.parentFile?.takeIf { it.name.startsWith(OWN) }?.delete()
        return deleted
    }

    /** Remembers a Save As until the picker returns; the token is all the screen keeps. */
    fun holdSave(generation: Long, target: MediaTarget, staged: File? = null): String {
        val token = UUID.randomUUID().toString()
        synchronized(saves) { saves[token] = PendingSave(generation, target, staged) }
        return token
    }

    /**
     * A picker that closed without a place, or never opened: forget the save
     * and delete the copy staged for it. The delete runs here, not on the
     * screen, so leaving the screen at once does not skip it.
     */
    fun dropSave(token: String?): Job? {
        val staged = takeSave(token)?.staged ?: return null
        return discard(staged)
    }

    /** Deletes a Save As copy nothing holds, off the caller's thread, unless an export reads it. */
    fun discard(staged: File): Job = exports.launch(io) { deleteUnpinned(staged) }

    /** Deletes [file] unless an export still reads it. */
    private fun deleteUnpinned(file: File) = synchronized(staging) {
        if (file !in pinned) delete(file)
    }

    /** Drops one export's hold on [file], then deletes it if nobody else reads it. */
    private fun unpinAndDelete(file: File) = synchronized(staging) {
        val left = (pinned[file] ?: 1) - 1
        if (left > 0) pinned[file] = left else pinned -= file
        if (left <= 0) delete(file)
    }

    /** Runs [block] outside any screen, as a document the picker created but nothing may fill is deleted. */
    fun detached(block: () -> Unit): Job = exports.launch(io) { block() }

    /**
     * Runs [export] outside the calling screen, so a rotation or leaving the
     * screen does not stop it. [exporting] shows it while it runs and keeps how
     * it ended until [dismissExportFailure]: the failure, or the document's [name]. [cancelAll] stops it as before.
     * While another copy runs it starts nothing, deletes the document and
     * returns null: a second copy would hide the first one's result.
     */
    fun startExport(
        save: PendingSave,
        current: () -> Session?,
        output: () -> OutputStream?,
        discard: () -> Unit,
        name: () -> String? = { null },
    ): Job? {
        val reader = live ?: current
        val status = ExportStatus(save.generation, save.target, id = exportIds.incrementAndGet())
        val entered = AtomicBoolean()
        fun cleanup() {
            detached {
                try {
                    discard()
                } catch (_: Exception) {
                    // Best effort, as in export().
                }
                save.staged?.let(::deleteUnpinned)
            }
        }
        val job = exports.launch(start = CoroutineStart.LAZY) {
            entered.set(true)
            val notice = try {
                export(save, reader, output, discard)
                // The reader may have picked another name, and the provider may have changed it.
                // Asked apart from this job: sign-out and Clear Cache wait for the job, not for a slow provider.
                val saved = CompletableDeferred<String?>()
                val asks = naming.compareAndSet(false, true)
                if (asks) detached {
                    val found = try { name() } catch (_: RuntimeException) { null } finally { naming.set(false) }
                    saved.complete(found)
                }
                FileNotice(null, saved = if (asks) withTimeoutOrNull(NAME_WAIT_MS) { saved.await() } else null)
            } catch (e: MediaFileException) {
                FileNotice(e.failure)
            } catch (e: CancellationException) {
                replaceExporting(status, null)
                throw e
            } catch (_: Exception) {
                // The provider refused the document (SecurityException and the like).
                FileNotice(FileFailure.FAILED)
            }
            replaceExporting(status, status.copy(notice = notice))
        }
        // Shown and registered together, before it starts, so a [cancelAll] at any point stops it.
        val started = synchronized(running) {
            if (exportBusy) return@synchronized false
            exporting = status
            running += job
            true
        }
        if (!started) {
            job.cancel()
            cleanup()
            return null
        }
        job.invokeOnCompletion {
            synchronized(running) { running -= job }
            // Cancelled before its body ran: export() never cleaned up, so do it here.
            if (!entered.get()) cleanup()
        }
        job.start()
        return job
    }

    /** Changes [exporting] only while it still shows [expected]: a newer copy keeps its own status. */
    private fun replaceExporting(expected: ExportStatus, next: ExportStatus?) = synchronized(running) {
        if (exporting?.id == expected.id) exporting = next
    }

    /** The reader saw how the last Save As copy ended. */
    fun dismissExportFailure() = synchronized(running) {
        if (exporting?.notice != null) exporting = null
    }

    /** The Save As [token] names, once; null after process death, sign-out or Clear Cache. */
    fun takeSave(token: String?): PendingSave? = token?.let { synchronized(saves) { saves.remove(it) } }

    /**
     * Finishes a Save As the picker returned: [current] must still be the
     * session it was asked in, with download rights. The original is fetched
     * again, so the server rechecks access, then copied to [output]. The
     * copy is a transfer like any other: [cancelAll] stops it. Any failure or
     * cancellation calls [discard] so the half-written document goes.
     *
     * [output] and [discard] run in the document's provider, another app that
     * can block for as long as it likes. A cancelled copy waits for it for a
     * moment only; the copy then ends by itself, without another write, and
     * its document goes, as soon as the provider lets go.
     */
    suspend fun export(
        save: PendingSave,
        current: () -> Session?,
        output: () -> OutputStream?,
        discard: () -> Unit,
    ): Unit = tracked {
        var complete = false
        var staged: StagedFile? = null
        var writing: Deferred<Unit>? = null
        try {
            val session = current()
            if (session == null || session.generation != save.generation) throw MediaFileException(FileFailure.SESSION_ENDED)
            val file = stage(session, save.target, current, pin = true, own = true) { staged = it }
            writing = exports.async(io) {
                local {
                    (output() ?: throw MediaFileException(FileFailure.FAILED)).use { out ->
                        file.file.inputStream().use { copy(it, out) }
                    }
                }
            }
            writing.await()
            check(session, save.target, current)
            complete = true
        } finally {
            withContext(NonCancellable + io) {
                if (!complete) {
                    writing?.cancel()
                    val discarding = exports.launch(io) {
                        // Never under a write still going on.
                        writing?.join()
                        try {
                            discard()
                        } catch (_: Exception) {
                            // Best effort: the failure the caller sees is the one that stopped the copy.
                        }
                    }
                    withTimeoutOrNull(PROVIDER_WAIT_MS) { discarding.join() }
                }
                // The saved copy is the reader's now; the staged one is no longer needed.
                staged?.file?.let(::unpinAndDelete)
                save.staged?.let(::deleteUnpinned)
            }
        }
    }

    /** Cancels every transfer in flight, forgets every pending Save As, and waits for the transfers to clean up. */
    suspend fun cancelAll() {
        synchronized(saves) { saves.clear() }
        val jobs = synchronized(running) {
            exporting = null
            stagingFailure = null
            running.toList()
        }
        jobs.forEach { it.cancel() }
        jobs.forEach { it.join() }
    }

    /** Deletes every staged file. False when one stays. A copy the user saved elsewhere is theirs and survives. */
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
