package io.github.geiserx.tgarchive.session

import android.content.Context
import android.os.SystemClock
import io.github.geiserx.tgarchive.api.*
import io.github.geiserx.tgarchive.api.model.AuthCheck
import io.github.geiserx.tgarchive.api.model.LoginResponse
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Cookie

enum class EndReason { EXPIRED, ENDED, LOCAL_ONLY }

sealed interface Phase {
    data object Restoring : Phase
    data object Connect : Phase
    /** None is open, and some are saved: the reader chooses. */
    data object Choose : Phase
    /** Leaving the archive: it is hidden while the saved login is deleted. */
    data object Leaving : Phase
    class SignIn(
        val server: ServerAddress,
        val prefilledToken: String? = null,
        val reason: EndReason? = null,
        /** The form this phase shows. Phases that share it keep what the form holds. */
        val form: Any = Any(),
        /** The saved login that has to sign in again. A sign-in that works takes its place. */
        val entry: SavedArchive? = null,
    ) : Phase {
        /** The same form, once a late [reason] is known: a link or typing in it stays. */
        internal fun because(reason: EndReason) = SignIn(server, prefilledToken, reason, form, entry)
    }
    data class Ready(val session: Session) : Phase

    /**
     * The session ended, but its saved login could not be deleted from this
     * device. Nothing else shows until a retry ([SessionStore.signOut])
     * deletes it, then the app moves on to [next]. Showing Sign In while the
     * login is still on disk would let a relaunch bring it back.
     */
    class ClearFailed(val next: Phase) : Phase
}

/**
 * Add Archive, or the sign-in of a saved login whose session ended: [form] ([Phase.Connect] or [Phase.SignIn]) stands over
 * the current phase, and what is open there goes on. [visit] is one such visit: what its forms hold belongs to it.
 */
class Adding(val form: Phase, val visit: Any = Any())

/** How long the logout waits for the deletion of the pictures, which goes on after that. */
private const val DELETION_FIRST_MS = 2_000L

class SessionStore internal constructor(
    private val vault: SessionVault,
    private val scope: CoroutineScope,
    private val demoFactory: suspend () -> ArchiveRepository,
    private val cleanup: suspend (generation: Long, ending: Boolean) -> Unit,
    private val cacheDir: File?,
    private val now: () -> Long = System::currentTimeMillis,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime,
    /** Deletes a folder with all in it. False when something stayed. */
    private val deleteFolder: (File) -> Boolean = File::deleteRecursively,
) : SessionActions, SavedArchives {
    constructor(
        context: Context,
        scope: CoroutineScope,
        demoFactory: suspend () -> ArchiveRepository,
        cleanup: suspend (generation: Long, ending: Boolean) -> Unit,
    ) : this(AndroidSessionVault(context), scope, demoFactory, cleanup, File(context.cacheDir, "archive-http"))

    private enum class WarningSource { ROTATION, VERIFICATION }

    /** What logs one login out at its server. */
    private class Farewell(val host: String, val server: ServerAddress?, val cookie: Cookie?)

    /** What a record says, once it is known that it can open. */
    private class Login(val server: ServerAddress, val cookie: Cookie?, val role: Role)

    /** A login the server just accepted. */
    private class Fresh(
        val server: ServerAddress, val cookie: Cookie?, val username: String?, val role: Role, val noDownload: Boolean,
        val account: String? = null, val link: String? = null,
    )

    // Never held while a new login waits for its server: the open archive must be able to end meanwhile.
    private val changes = Mutex()
    /** The number of the connect or sign-in that may still change something. Anything newer takes its place, or a cancel. */
    @Volatile private var trying: Long? = null
    private val tries = AtomicLong()
    // Only the newest verification of a generation may commit its permissions.
    private val verification = AtomicLong()
    // The 429 cooldown belongs to the server that sent it.
    private val cooldowns = mutableMapOf<String, Job>()
    private val warningLock = Any()
    private var warningSource: WarningSource? = null
    // A rotated cookie that is not on disk yet, while the verification warning hides that.
    private var unsaved: ApiError? = null
    // The download policy the server last confirmed, while a restored session shows a stricter one.
    private var confirmedNoDownload: Boolean? = null
    /** The last deletion of the picture cache failed, so no session may use its folder. */
    private var cacheKept = false
    /** The reader has not closed the notice about [cacheKept]. Another warning can stand over it. */
    private var keptUnread = false
    /** Stands beside the cache from the start of a deletion until it worked, so a later launch knows too. */
    private val cacheMark = cacheDir?.let { File(it.path + ".delete") }
    /** The same for the files staged for other apps. No session looks into the folders of an earlier one. */
    private var filesKept = false
    private var nextGeneration = 0L
    /** The record of the open archive as it was last read or written. */
    private var opened: StoredSession? = null
    private var previous: Phase.SignIn? = null
    // What the list on the device says, beside the rows. See SavedList.
    private var openId: String? = null
    private var opening: String? = null
    private val ended = mutableSetOf<String>()
    private var imported = false
    /** The list could not be read, so nothing may write over it. */
    private var unread = false
    /** Records that [Phase.ClearFailed] has to deal with. */
    private val undeleted = mutableSetOf<String>()
    private val rows = MutableStateFlow<List<SavedArchive>>(emptyList())
    override val archives = rows.asStateFlow()
    private val over = MutableStateFlow<Adding?>(null)

    /** The forms that stand over [phase], if any. */
    val adding = over.asStateFlow()
    private val silent = MutableStateFlow<List<String>>(emptyList())

    /** Servers that did not confirm a sign-out, until the reader closes that notice. */
    val unconfirmed = silent.asStateFlow()
    private var hints = Hints()
    private val current = MutableStateFlow<Phase>(Phase.Restoring)
    val phase = current.asStateFlow()
    private val warning = MutableStateFlow<ApiError?>(null)
    val connectionProblem = warning.asStateFlow()
    private val unchecked = MutableStateFlow(false)
    // Why the last check failed. It outlives the warning, which the reader can close.
    @Volatile private var checkFailure: ApiError? = null

    /**
     * The restored login's role and download policy are still unconfirmed:
     * the last check failed. [retryPendingVerification] tries again, even
     * after the warning was dismissed.
     */
    val verificationPending = unchecked.asStateFlow()
    private val limited = MutableStateFlow(false)
    val rateLimited = limited.asStateFlow()
    val lastServer: String? get() = hints.base
    val canCancel: Boolean get() = previous != null || over.value != null

    /** The username last used on [server], and never one of another server. */
    fun lastUsername(server: ServerAddress): String? = if (hints.base == server.base) hints.username else hints.others[server.base]

    fun dismissUnconfirmed() { silent.value = emptyList() }

    private fun setWarning(error: ApiError, source: WarningSource? = null) = synchronized(warningLock) {
        if (source == WarningSource.ROTATION) {
            unsaved = error
            // The login is still unverified: its warning and Retry stay until that ends or the reader closes them.
            if (warningSource == WarningSource.VERIFICATION) return@synchronized
        }
        warningSource = source
        warning.value = error
    }

    /** Drops the warning. The notice about pictures that stayed comes back until the reader closes it. */
    private fun clearWarning() = synchronized(warningLock) {
        unsaved = null
        warningSource = null
        warning.value = ApiError.CacheKept.takeIf { keptUnread }
    }

    private fun clearRotationStorageWarning() = synchronized(warningLock) {
        unsaved = null
        if (warningSource == WarningSource.ROTATION && warning.value == ApiError.Storage) clearWarning()
    }

    /** Closes the warning. The one about an unsaved login that it covered shows next, once, unless it says the same. */
    fun dismissConnectionProblem() = synchronized(warningLock) {
        val covered = unsaved.takeIf { warningSource == WarningSource.VERIFICATION && it != warning.value }
        if (warning.value == ApiError.CacheKept) keptUnread = false
        clearWarning()
        if (covered != null) setWarning(covered, WarningSource.ROTATION)
    }

    /** The client of the archive that opens: the only kind with a disk cache. */
    private suspend fun client(server: ServerAddress, generation: Long, cookie: Cookie?): HttpArchiveApi {
        val left = cacheMark != null && (cacheKept || withContext(Dispatchers.IO) { cacheMark.exists() })
        if (left) dropCache()
        return HttpArchiveApi(server, cacheDir.takeUnless { cacheKept }, ViewerCookieJar(server, cookie, now), elapsed = elapsed) {
            scope.launch { sessionEnded(generation) }
        }
    }

    /** A client that only asks the server who somebody is, or logs out. It has its own cookie and touches no file. */
    private fun visitor(server: ServerAddress, cookie: Cookie? = null) =
        HttpArchiveApi(server, jar = ViewerCookieJar(server, cookie, now), elapsed = elapsed)

    // Closing evicts an idle TLS socket, which writes a close_notify record. The callers run on
    // the main thread, and Android refuses network writes there.
    private suspend fun closeVisitor(api: HttpArchiveApi) = withContext(NonCancellable + Dispatchers.IO) { api.close() }

    /** The form the reader sees: one over the phase, or the phase. */
    private fun shown(): Phase = over.value?.form ?: current.value

    private fun show(form: Phase) {
        val visit = over.value?.visit
        if (visit != null) over.value = Adding(form, visit) else current.value = form
        checkLimit()
    }

    /** The cooldown that counts is the one of the server whose form shows. */
    private fun checkLimit() {
        limited.value = (shown() as? Phase.SignIn)?.let { cooldowns[it.server.base]?.isActive } == true
    }

    private fun closeForms() {
        trying = null
        previous = null
        over.value = null
        checkLimit()
    }

    private fun newId() = UUID.randomUUID().toString()

    /** The row for [record], or null when it says nothing usable. */
    private fun row(id: String, record: StoredSession): SavedArchive? = try {
        ServerAddress.parse(record.base)
        SavedArchive(id, record)
    } catch (_: ArchiveException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun setRow(row: SavedArchive) {
        rows.value = if (rows.value.any { it.id == row.id }) rows.value.map { if (it.id == row.id) row else it } else rows.value + row
    }

    private fun removeRow(id: String) { rows.value = rows.value.filter { it.id != id } }

    /** Writes the list. False when the device keeps the one it had. */
    private suspend fun persist(): Boolean = try {
        if (unread) {
            // It can be readable by now. What it names stays.
            vault.list()?.let { known ->
                ended += known.ended
                imported = known.imported
                for (id in known.ids - rows.value.map { it.id }.toSet() - ended) readRow(id)?.let(::setRow)
            }
            unread = false
        }
        vault.keep(SavedList(rows.value.map { it.id }, openId, opening, ended.toSet(), imported))
        true
    } catch (_: ArchiveException) {
        false
    }

    /** What the list said before a change, to put it back when the change cannot be written. */
    private fun snapshot(): () -> Unit {
        val rows = rows.value; val open = openId; val opening = opening; val ended = ended.toSet(); val imported = imported
        return {
            this.rows.value = rows; openId = open; this.opening = opening; this.imported = imported
            this.ended.clear(); this.ended += ended
        }
    }

    /** The row of a listed login. One that cannot be read now keeps an empty one, and one without a record has none. */
    private suspend fun readRow(id: String): SavedArchive? = try {
        read(id)?.let { row(id, it) }
    } catch (_: ArchiveException) {
        SavedArchive(id, "")
    }

    /** The record of a login. While the import waits, the first one can still stand where version 0.2.0 kept it. */
    private suspend fun read(id: String): StoredSession? =
        vault.load(id) ?: if (id == FIRST_LOGIN && !imported) vault.old() else null

    /** What opens with [record]: null when its session is over or it says nothing usable. */
    private fun login(record: StoredSession): Login? {
        if (record.over) return null
        return try {
            val server = ServerAddress.parse(record.base)
            val role = Role.valueOf(record.role)
            val cookie = record.cookie(server)
            Login(server, cookie, role).takeIf { cookie == null || cookie.expiresAt > now() }
        } catch (_: ArchiveException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** Deletes the record of a login that is out of the list. False when it is still on disk. */
    private suspend fun erase(id: String): Boolean = try {
        vault.clear(id)
        if (id == FIRST_LOGIN) vault.clearOld()
        ended -= id
        true
    } catch (_: ArchiveException) {
        false
    }

    /** Takes the dead cookie out of a record, and leaves who it was. False when the cookie is still on disk. */
    private suspend fun retire(id: String, record: StoredSession): Boolean {
        row(id, record.ended())?.let(::setRow)
        return try {
            vault.save(id, record.ended())
            true
        } catch (_: ArchiveException) {
            false
        }
    }

    override suspend fun restore() = changes.withLock {
        if (current.value != Phase.Restoring) return@withLock
        hints = try { vault.hints() } catch (_: ArchiveException) { Hints() }
        val list = try {
            vault.list()
        } catch (error: ArchiveException) {
            // Storage is unavailable, not the list empty: keep it, and the cache, for the next launch.
            unread = true
            setWarning(error.error)
            current.value = Phase.Connect
            return@withLock
        }
        openId = list?.open
        opening = list?.opening
        ended += list?.ended.orEmpty()
        imported = list?.imported == true
        val listed = list?.ids.orEmpty()
        rows.value = listed.mapNotNull { readRow(it) }
        var changed = list == null || rows.value.size != listed.size
        // A sign-in that a kill cut off right after its record: the login is there, so the list gets it.
        for (id in vault.ids() - listed.toSet() - ended) {
            changed = true
            val row = readRow(id)
            if (row != null) setRow(row) else erase(id)
        }
        val waiting = if (imported) false else { changed = true; !takeOver(first = list == null) }
        if (list == null && openId == null) openId = rows.value.singleOrNull()?.id
        for (row in rows.value.filter { it.id != openId && it.readable && it.needsSignIn(now()) }) {
            val record = try { read(row.id) } catch (_: ArchiveException) { null }
            if (record != null && !record.over && !retire(row.id, record)) setWarning(ApiError.Storage)
        }
        val due = ended.toList()
        for (id in due) if (!erase(id)) setWarning(ApiError.LoginKept) else changed = true
        if (opening == null) { opening = newId(); changed = true }
        if (changed) persist()
        if (imported) try { vault.clearOld() } catch (error: ArchiveException) { setWarning(error.error) }
        // A session that opens drops the warnings of the one before. These are about the launch itself.
        val said = warning.value
        resume(keepCache = waiting)
        if (said != null && warning.value == null) setWarning(said)
    }

    /**
     * Takes over the one login of version 0.2.0 or earlier. Its record stays until the new one and the list are on the
     * device. False when storage cannot be read or written now: then the next launch tries again.
     */
    private suspend fun takeOver(first: Boolean): Boolean {
        val old = try {
            vault.old()
        } catch (error: ArchiveException) {
            setWarning(error.error)
            return false
        }
        // Version 0.2.0 would open nothing with a record like this either.
        val row = old?.let { row(FIRST_LOGIN, it) }
        if (old == null || row == null) {
            imported = true
            return true
        }
        if (rows.value.none { it.id == FIRST_LOGIN }) {
            rows.value = listOf(row) + rows.value
            if (first || rows.value.size == 1) openId = FIRST_LOGIN
        }
        try {
            // A record that is there already is newer than the old one.
            if (vault.load(FIRST_LOGIN) == null) {
                vault.save(FIRST_LOGIN, StoredSession(old.base, old.username, old.role, old.noDownload, old.value,
                    old.expiresAt, old.secure, old.path, added = now()))
            }
            setRow(row(FIRST_LOGIN, vault.load(FIRST_LOGIN) ?: return false) ?: return false)
        } catch (_: ArchiveException) {
            return false
        }
        imported = true
        imported = persist()
        return imported
    }

    /** Opens the archive that was open, or shows the list, or Connect when nothing is saved. The one path for a launch and the demo's exit. */
    private suspend fun resume(keepCache: Boolean = false) {
        val id = openId
        val none = if (rows.value.isEmpty()) Phase.Connect else Phase.Choose
        val record = try {
            id?.let { read(it) }
        } catch (error: ArchiveException) {
            // Storage is unavailable, not the record invalid: keep it, and its cache, for the next launch.
            setWarning(error.error)
            current.value = none
            return
        }
        val row = if (id == null || record == null) null else row(id, record)
        if (id == null || record == null || row == null) {
            if (id != null) {
                openId = null
                removeRow(id)
                current.value = if (rows.value.isEmpty()) Phase.Connect else Phase.Choose
                if (record != null && !erase(id)) setWarning(ApiError.Storage)
                persist()
            } else current.value = none
            if (!keepCache) dropCache()
            return
        }
        val login = login(record)
        if (login == null) {
            val reason = if (record.over) EndReason.ENDED else EndReason.EXPIRED
            current.value = Phase.SignIn(ServerAddress.parse(record.base), reason = reason, entry = row)
            if (!record.over && !retire(id, record)) setWarning(ApiError.Storage)
            dropCache()
            return
        }
        openSaved(id, record, login)
    }

    /** Opens a saved login. Its downloads stay locked until the server confirms its present policy. */
    private suspend fun openSaved(id: String, record: StoredSession, login: Login) {
        val session = start(id, record, login, noDownload = true)
        confirmedNoDownload = record.noDownload
        val ticket = verification.incrementAndGet()
        scope.launch { verifyRestored(session, record, session.repository as HttpArchiveApi, ticket) }
    }

    private suspend fun start(id: String, record: StoredSession, login: Login, noDownload: Boolean): Session {
        val generation = ++nextGeneration
        val api = client(login.server, generation, login.cookie)
        if (login.role == Role.ANONYMOUS) api.jar.disable()
        opened = record
        val session = Session(generation, api, login.server.name, record.username, login.role, noDownload, false, id, opening.orEmpty())
        publish(session)
        return session
    }

    override suspend fun open(id: String) = changes.withLock { withContext(NonCancellable) { switch(id) } }

    /** Everything that can fail comes before the open archive closes. */
    private suspend fun switch(id: String) {
        if (current.value is Phase.ClearFailed || rows.value.none { it.id == id }) return
        if (ready()?.login == id) return closeForms()
        val record = try {
            read(id)
        } catch (error: ArchiveException) {
            return setWarning(error.error)
        }
        val row = record?.let { row(id, it) }
        if (record == null || row == null) {
            removeRow(id)
            if (rows.value.isEmpty() && current.value == Phase.Choose) current.value = Phase.Connect
            persist()
            return setWarning(ApiError.Storage)
        }
        setRow(row)
        val login = login(record)
        if (login == null) {
            if (!record.over && !retire(id, record)) setWarning(ApiError.Storage)
            trying = null
            previous = null
            val reason = if (record.over) EndReason.ENDED else EndReason.EXPIRED
            over.value = Adding(Phase.SignIn(ServerAddress.parse(record.base), reason = reason, entry = row))
            return checkLimit()
        }
        val undo = snapshot()
        openId = id
        opening = newId()
        if (!markDue() || !persist()) {
            undo()
            unmark()
            return setWarning(ApiError.Storage)
        }
        ready()?.let { close(it) }
        openSaved(id, record, login)
        closeForms()
    }

    /**
     * Notes on the device that the picture cache has to go before anything uses its folder again. It comes before the
     * list names another archive, so a kill in between cannot give one archive the pictures of another.
     */
    private suspend fun markDue(): Boolean = cacheDir == null || cacheMark == null || withContext(Dispatchers.IO) {
        try {
            // An empty folder holds nothing of anybody, but an archive that is open can still write into it.
            if (cacheKept || ready() != null || !cacheDir.list().isNullOrEmpty()) cacheMark.createNewFile()
            true
        } catch (_: IOException) {
            false
        }
    }

    private suspend fun unmark() {
        if (!cacheKept) withContext(Dispatchers.IO) { cacheMark?.delete() }
    }

    /** Closes the open archive for another one: its server hears nothing, and its login stays saved. */
    private suspend fun close(session: Session, keepsLogin: Boolean = true) {
        val api = session.repository as? HttpArchiveApi
        api?.stop()
        // The server changed the cookie before this moment, and the write still waits for its turn.
        if (keepsLogin && api != null && api.jar.cookie.let { it != null && it.value != opened?.value }) try {
            save(session, api, confirmedNoDownload ?: session.noDownload)
        } catch (_: ArchiveException) {
            // The record keeps the cookie it had.
        }
        clearWarning()
        unchecked.value = false
        current.value = Phase.Leaving
        clean(session.generation)
        if (api != null) {
            dropCache(api)
            dispose(api)
        }
        opened = null
    }

    /** Stops the player and the transfers, and deletes the staged files. */
    private suspend fun clean(generation: Long) {
        val kept = try {
            cleanup(generation, true)
            false
        } catch (_: ArchiveException) {
            true
        }
        noteKept { filesKept = kept }
    }

    /** The reader hears once that something stayed. */
    private fun noteKept(change: () -> Unit) = synchronized(warningLock) {
        val before = cacheKept || filesKept
        change()
        val kept = cacheKept || filesKept
        if (!kept || !before) keptUnread = kept
        if (warning.value == null || warning.value == ApiError.CacheKept) clearWarning()
    }

    /**
     * Deletes the HTTP cache, through [api] while a session has it open. It goes
     * at a sign-out, and when no saved login restores: whatever is in it (a
     * crash skipped the sign-out wipe) belongs to nobody. A login that restores
     * keeps its cache, so its photos do not download again on every launch.
     *
     * When something stays, the reader hears it once, and no session uses the
     * folder until a later try works.
     */
    private suspend fun dropCache(api: HttpArchiveApi? = null) {
        if (cacheDir == null || cacheMark == null) return
        val deleted = withContext(Dispatchers.IO) {
            try {
                cacheMark.createNewFile()
            } catch (_: IOException) {
                // Until it works, no other login opens: markDue() fails too.
            }
            try {
                api?.deleteCache()
            } catch (_: IOException) {
                // The next line tries what is left.
            }
            deleteFolder(cacheDir).also { if (it) cacheMark.delete() }
        }
        noteKept { cacheKept = !deleted }
    }

    /** [retryVerification], only while the last check of the restored login failed, and not in a pause the server asked for. */
    suspend fun retryPendingVerification() {
        if (unchecked.value && !checkFailure.pauses(elapsed)) retryVerification()
    }

    /** Retry from the banner. Under a notice about something that stayed it only deletes: it asks the server nothing. */
    suspend fun retryConnectionProblem() {
        when (warning.value) {
            ApiError.CacheKept -> changes.withLock {
                if (cacheKept) dropCache()
                if (filesKept) clean(ready()?.generation ?: 0)
            }
            ApiError.LoginKept -> changes.withLock {
                if (ended.toList().all { erase(it) }) {
                    persist()
                    if (warning.value == ApiError.LoginKept) clearWarning()
                }
            }
            else -> retryVerification()
        }
    }

    /** Checks the login again, with a deletion that is due too, without creating a new server session. */
    suspend fun retryVerification() {
        val (session, record, ticket) = changes.withLock {
            if (cacheKept) dropCache()
            val session = ready() ?: return
            if (session.isDemo) return
            val record = try {
                read(checkNotNull(session.login))
            } catch (error: ArchiveException) {
                // As in restore(): unreadable storage is a warning, and the check stays pending.
                setWarning(error.error, WarningSource.VERIFICATION)
                return
            }
            val stored = record ?: return
            Triple(session, stored, verification.incrementAndGet())
        }
        verifyRestored(session, record, session.repository as HttpArchiveApi, ticket)
    }

    private suspend fun verifyRestored(
        session: Session,
        record: StoredSession,
        api: HttpArchiveApi,
        ticket: Long,
    ) {
        try {
            val check = api.authCheck()
            changes.withLock {
                if (ready()?.generation != session.generation || ticket != verification.get()) return@withLock
                // An unconfigured or proxy-guarded server says nothing about this login: keep it.
                check.available()
                if (check.authRequired && (!check.authenticated || api.jar.cookie == null)) {
                    leave(logout = false)
                } else {
                    if (!check.authRequired) api.jar.disable()
                    val refreshed = session.copy(
                        role = check.roleOr(session.role),
                        username = check.username ?: session.username,
                        noDownload = check.noDownload ?: record.noDownload,
                    )
                    // A server that is open to all now names nobody. The login stays who it was.
                    save(refreshed, api, account = check.username?.takeIf { check.authRequired && refreshed.role != Role.TOKEN })
                    publish(refreshed)
                }
            }
        } catch (error: ArchiveException) {
            changes.withLock {
                if (ready()?.generation == session.generation && ticket == verification.get()) {
                    if (error.error == ApiError.SessionEnded) {
                        leave(logout = false)
                    } else {
                        setWarning(error.error, WarningSource.VERIFICATION)
                        checkFailure = error.error
                        unchecked.value = true
                    }
                }
            }
        }
    }

    suspend fun changeServer() = changes.withLock {
        val form = shown() as? Phase.SignIn ?: return@withLock
        trying = null
        previous = form
        show(Phase.Connect)
    }

    /** Back to the form before, or out of the forms over the archive. A try that still runs changes nothing any more. */
    suspend fun cancelChange() = changes.withLock {
        trying = null
        val back = previous
        previous = null
        if (back != null) show(back) else closeForms()
    }

    override suspend fun add() = changes.withLock {
        if (over.value == null && (ready() != null || current.value == Phase.Choose)) over.value = Adding(Phase.Connect)
    }

    /** With an archive open or saved ones to choose from, this adds one: nothing of them changes before the new one works. */
    override suspend fun connect(input: String) {
        val server = ServerAddress.parse(input)
        val number = tries.incrementAndGet()
        changes.withLock {
            // The old login is still on disk: nothing new starts until it is deleted.
            if (current.value is Phase.ClearFailed) return
            trying = number
        }
        try {
            val probe = visitor(server)
            val check = try { probe.authCheck() } finally { closeVisitor(probe) }
            check.available()
            changes.withLock {
                stillWanted(number)
                if (check.authRequired) {
                    if (over.value == null && (ready() != null || current.value == Phase.Choose)) over.value = Adding(Phase.Connect)
                    if (over.value == null) {
                        val updated = hints.at(server.base)
                        vault.remember(updated)
                        hints = updated
                    }
                    previous = null
                    show(Phase.SignIn(server, ShareLink.fragment(input)))
                } else {
                    withContext(NonCancellable) {
                        commit(Fresh(server, null, null, Role.ANONYMOUS, check.noDownload ?: false), entry = null, typed = null)
                    }
                }
            }
        } finally {
            if (trying == number) trying = null
        }
    }

    private fun stillWanted(number: Long) {
        if (trying != number) throw CancellationException("Another try or a cancel came first")
    }

    override suspend fun signIn(username: String, password: String) {
        if (username.isBlank() || password.isEmpty()) throw ArchiveException(ApiError.InvalidRequest)
        submit(username.trim(), { null }) { api, _ -> api.login(username.trim(), password) }
    }

    override suspend fun signInWithToken(token: String) {
        submit(null, { ShareLink.fingerprint(ShareLink.token(token, it)) }) { api, server -> api.tokenLogin(ShareLink.token(token, server)) }
    }

    private suspend fun submit(
        username: String?,
        link: (ServerAddress) -> String?,
        login: suspend (HttpArchiveApi, ServerAddress) -> LoginResponse,
    ) {
        val number = tries.incrementAndGet()
        val form = changes.withLock {
            if (trying != null) return
            val form = shown() as? Phase.SignIn ?: return
            if (cooldowns[form.server.base]?.isActive == true) throw ArchiveException(ApiError.RateLimited)
            trying = number
            form
        }
        val server = form.server
        val api = visitor(server)
        val rejected = if (username == null) ApiError.InvalidLink else ApiError.WrongCredentials
        var kept = false
        try {
            val fingerprint = link(server)
            val result = login(api, server)
            if (api.jar.requiresHttps) throw ArchiveException(ApiError.HttpsRequired)
            if (result.success == false || (username == null && api.jar.cookie == null)) {
                throw ArchiveException(rejected)
            }
            val hadCookie = api.jar.cookie != null
            val check = api.authCheck()
            check.available()
            if (check.authRequired && (!hadCookie || !check.authenticated || api.jar.cookie == null)) {
                throw ArchiveException(rejected)
            }
            if (!check.authRequired && username == null) throw ArchiveException(rejected)
            val role = check.roleOr(parseRole(result.role ?: if (username == null) "token" else "viewer"))
            val named = check.username ?: result.username
            val fresh = Fresh(server, api.jar.cookie.takeIf { role != Role.ANONYMOUS }, named ?: username, role,
                check.noDownload ?: result.noDownload ?: false,
                account = named.takeIf { username != null && role != Role.ANONYMOUS }, link = fingerprint)
            changes.withLock {
                stillWanted(number)
                withContext(NonCancellable) {
                    commit(fresh, form.entry, username)
                    // A server that is open to all by now also made a session, and nothing uses that one.
                    kept = fresh.cookie != null
                }
            }
        } catch (error: ArchiveException) {
            // Too many requests during a sign-in counts for the sign-in, whichever one hit the limit.
            val tooMany = error.error == ApiError.RateLimited || error.error is ApiError.TooManyRequests
            if (tooMany) changes.withLock { coolDown(server.base) }
            stillWanted(number)
            throw if (tooMany) ArchiveException(ApiError.RateLimited) else error
        } finally {
            withContext(NonCancellable) {
                api.stop()
                if (!kept && api.jar.cookie != null) release(api)
                closeVisitor(api)
            }
            if (trying == number) trying = null
        }
    }

    private fun coolDown(base: String) {
        cooldowns.remove(base)?.cancel()
        lateinit var job: Job
        job = scope.launch {
            delay(60_000)
            changes.withLock {
                if (cooldowns[base] === job) cooldowns.remove(base)
                checkLimit()
            }
        }
        cooldowns[base] = job
        checkLimit()
    }

    /** The same login as [fresh]: a name the server gave, a link by its token, or the open server. A login that is none of these equals nothing. */
    private fun SavedArchive.isSame(fresh: Fresh): Boolean = base == fresh.server.base && when {
        fresh.link != null -> link == fresh.link
        fresh.account != null -> account == fresh.account
        fresh.role == Role.ANONYMOUS -> role == Role.ANONYMOUS && account == null && link == null
        else -> false
    }

    /**
     * Saves a login the server accepted, and opens it. Its record and the list are on the device before anything of the
     * open archive closes; when they cannot be written, nothing changed. It takes the place of [entry], the row its
     * sign-in started from, or of the row of the same login, and then the server is asked to end that older session.
     */
    private suspend fun commit(fresh: Fresh, entry: SavedArchive?, typed: String?) {
        val same = rows.value.filter { it.isSame(fresh) }
        val row = entry?.let { from -> rows.value.find { it.id == from.id && it.needsSignIn(now()) } } ?: same.firstOrNull()
        val others = same.filter { it.id != row?.id }
        val older = (listOfNotNull(row) + others).mapNotNull { farewell(it) }
            .filter { it.server != null && it.cookie?.value != fresh.cookie?.value }
        val before = try { row?.let { read(it.id) } } catch (_: ArchiveException) { null }
        val id = row?.id ?: newId()
        val record = StoredSession(fresh.server.base, fresh.username, fresh.role.name, fresh.noDownload, fresh.cookie?.value,
            fresh.cookie?.expiresAt, fresh.cookie?.secure == true, fresh.cookie?.path ?: "/", fresh.account, fresh.link,
            added = row?.added?.takeIf { it > 0 } ?: now())
        val updated = hints.at(fresh.server.base, typed)
        vault.remember(updated)
        hints = updated
        // Without the mark a later launch would open the folder that still has other pictures.
        if (!markDue()) throw ArchiveException(ApiError.Storage)
        val undo = snapshot()
        try {
            vault.save(id, record)
            setRow(SavedArchive(id, record))
            for (other in others) {
                removeRow(other.id)
                ended += other.id
            }
            openId = id
            opening = newId()
            if (!persist()) throw ArchiveException(ApiError.Storage)
        } catch (error: ArchiveException) {
            undo()
            unmark()
            try {
                if (before != null) vault.save(id, before) else if (row == null) vault.clear(id)
            } catch (_: ArchiveException) {
                // Its session is released, so it opens nothing.
            }
            throw error
        }
        ready()?.let { close(it, keepsLogin = it.login != id) }
        for (other in others) erase(other.id)
        start(id, record, Login(fresh.server, fresh.cookie, fresh.role), fresh.noDownload)
        closeForms()
        if (older.isNotEmpty()) scope.launch { for (login in older) launch { logOut(login) } }
    }

    /** What ends the session of a saved login at its server, or null when there is none to end. */
    private suspend fun farewell(row: SavedArchive): Farewell? {
        val live = ready()?.takeIf { it.login == row.id }?.repository as? HttpArchiveApi
        if (live != null) return live.jar.cookie?.let { Farewell(row.host, ServerAddress.parse(row.base), it) }
        val record = try {
            read(row.id) ?: return null
        } catch (_: ArchiveException) {
            return Farewell(row.host, null, null)
        }
        val login = login(record) ?: return null
        return login.cookie?.let { Farewell(row.host, login.server, it) }
    }

    /** False when the server did not confirm it. */
    private suspend fun logOut(login: Farewell): Boolean {
        val api = visitor(login.server ?: return false, login.cookie)
        return try { release(api) } finally { closeVisitor(api) }
    }

    private fun AuthCheck.available() {
        if (setupRequired == true) throw ArchiveException(ApiError.SetupRequired)
        if (proxyAuth == true) throw ArchiveException(ApiError.ProxyAuth)
    }

    private fun parseRole(value: String) = when (value) {
        "master" -> Role.MASTER
        "token" -> Role.TOKEN
        else -> Role.VIEWER
    }

    private fun AuthCheck.roleOr(fallback: Role) =
        if (!authRequired) Role.ANONYMOUS else role?.let { parseRole(it) } ?: fallback

    /** Writes the open archive's record. [account] is the name the server gave just now, when it gave one. */
    private suspend fun save(session: Session, api: HttpArchiveApi, noDownload: Boolean = session.noDownload, account: String? = null) {
        val cookie = api.jar.cookie
        if (session.role != Role.ANONYMOUS && cookie == null) throw ArchiveException(ApiError.SessionEnded)
        val id = checkNotNull(session.login)
        val known = checkNotNull(opened)
        val record = StoredSession(known.base, session.username, session.role.name, noDownload, cookie?.value, cookie?.expiresAt,
            cookie?.secure == true, cookie?.path ?: "/", account ?: known.account, known.link, known.added)
        vault.save(id, record)
        opened = record
        setRow(SavedArchive(id, record))
    }

    private fun publish(session: Session) {
        (session.repository as? HttpArchiveApi)?.let { api ->
            api.noDownload = session.noDownload
            api.active = true
            api.jar.onChange = {
                scope.launch {
                    changes.withLock {
                        val latest = ready()
                        if (latest?.generation != session.generation) return@withLock
                        if (api.jar.cookie == null) {
                            leave(logout = false)
                        } else {
                            try {
                                save(latest, api, confirmedNoDownload ?: latest.noDownload)
                                // Persistence recovered: drop only the warning a failed rotation set.
                                clearRotationStorageWarning()
                            } catch (error: ArchiveException) {
                                setWarning(error.error, WarningSource.ROTATION)
                            }
                        }
                    }
                }
            }
        }
        // A session can open right after the one whose pictures stayed: the reader still has to see that.
        clearWarning()
        unchecked.value = false
        confirmedNoDownload = null
        current.value = Phase.Ready(session)
    }

    private fun ready() = (current.value as? Phase.Ready)?.session

    /** Opens the demo where no archive is open. It is never saved, and it signs nobody out. */
    override suspend fun startDemo() {
        // Build the demo first: if it fails, the current form and server stay as they were.
        val demo = demoFactory()
        changes.withLock {
            if (current.value is Phase.ClearFailed || ready() != null || over.value != null) return@withLock
            closeForms()
            // None is open now, and a launch from here on shows the list too.
            openId = null
            opening = null
            if (rows.value.isNotEmpty()) persist()
            publish(Session(++nextGeneration, demo, null, null, Role.ANONYMOUS, false, true, opening = newId()))
        }
    }

    /** Sign Out, Disconnect or Exit Demo; from [Phase.ClearFailed], the retry of the deletion. */
    override suspend fun signOut(generation: Long?) = changes.withLock {
        when (val phase = current.value) {
            // A rotation must not cancel between a deletion that worked and the move on.
            is Phase.ClearFailed -> withContext(NonCancellable) {
                undeleted.removeAll(undeleted.filter { id -> rows.value.find { it.id == id }?.let { retireAgain(id) } ?: erase(id) }.toSet())
                if (undeleted.isEmpty()) current.value = phase.next
            }
            is Phase.Ready -> if (generation == null || phase.session.generation == generation) leave(logout = true)
            else -> Unit
        }
    }

    private suspend fun retireAgain(id: String): Boolean = try {
        read(id)?.let { retire(id, it) } ?: true
    } catch (_: ArchiveException) {
        false
    }

    override suspend fun sessionEnded(generation: Long) = changes.withLock {
        if (ready()?.generation == generation) leave(logout = false)
    }

    /** What shows when nothing is open and [left] was the last one there. */
    private fun without(left: SavedArchive): Phase = when {
        rows.value.isNotEmpty() -> Phase.Choose
        !left.readable || left.role == Role.ANONYMOUS || left.needsSignIn(now()) -> Phase.Connect
        else -> Phase.SignIn(ServerAddress.parse(left.base))
    }

    /**
     * Takes a login out of the list for good, then deletes its record. Once the list on the device says that it ended, it
     * never opens again, also while its record stays. False when neither could be written: then it is still saved.
     */
    private suspend fun forget(row: SavedArchive): Boolean {
        val undo = snapshot()
        removeRow(row.id)
        ended += row.id
        if (row.id == FIRST_LOGIN) imported = true
        if (openId == row.id) { openId = null; opening = null }
        val noted = persist()
        if (erase(row.id)) return true
        if (!noted) undo()
        return noted
    }

    private suspend fun leave(logout: Boolean) {
        val session = ready() ?: return
        val api = session.repository as? HttpArchiveApi
        clearWarning()
        unchecked.value = false
        api?.stop()
        withContext(NonCancellable) {
            // The archive goes at once, but no form shows yet: delete the saved login
            // first. If that fails, the reader sees it and can retry, instead of a
            // Sign In form that a relaunch would skip by restoring the login.
            current.value = Phase.Leaving
            if (api == null) {
                clean(session.generation)
                resume()
                return@withContext
            }
            val id = checkNotNull(session.login)
            val row = checkNotNull(rows.value.find { it.id == id })
            var asks = logout && session.role != Role.ANONYMOUS
            val next: Phase
            if (logout) {
                val gone = forget(row)
                if (!gone && rows.value.size > 1) {
                    // Neither the list nor the record could be written: this one is still saved, and the list shows it.
                    asks = false
                    openId = null
                    next = Phase.Choose
                    setWarning(ApiError.Storage)
                } else {
                    if (!gone) forgetInMemory(id)
                    val stays = !gone || id in ended
                    if (stays && rows.value.isEmpty()) {
                        // Nothing else is saved, so the reader stays here until the deletion works.
                        undeleted += id
                        next = Phase.ClearFailed(without(row))
                    } else {
                        next = without(row)
                        if (stays) setWarning(ApiError.LoginKept)
                    }
                }
            } else {
                val retired = retireAgain(id)
                val form = Phase.SignIn(ServerAddress.parse(row.base), reason = EndReason.ENDED, entry = rows.value.find { it.id == id })
                val blocks = !retired && rows.value.size == 1
                if (blocks) undeleted += id else if (!retired) setWarning(ApiError.Storage)
                next = if (blocks) Phase.ClearFailed(form) else form
            }
            current.value = next
            // Nothing new starts before the deletion works, so no form may stand over its retry.
            if (next is Phase.ClearFailed) closeForms() else checkLimit()
            wipe(session, api) {
                if (!asks || release(api)) return@wipe
                // Said at once: a deletion that still runs has its own notice.
                val shown = (current.value as? Phase.ClearFailed)?.next ?: current.value
                if (shown is Phase.SignIn) {
                    val local = shown.because(EndReason.LOCAL_ONLY)
                    current.value = if (current.value is Phase.ClearFailed) Phase.ClearFailed(local) else local
                } else silent.value += row.host
            }
        }
    }

    private fun forgetInMemory(id: String) {
        removeRow(id)
        ended += id
        openId = null
        opening = null
    }

    /** Clears everything of the open archive. [logouts] go out while that ends, and the next session waits for both. */
    private suspend fun wipe(session: Session, api: HttpArchiveApi, logouts: suspend () -> Unit) = coroutineScope {
        val deletion = launch { dropCache(api) }
        val release = launch {
            // The pictures go first: the server can take the whole five seconds, and the app can be
            // killed meanwhile. The logout goes out also when they could not be deleted, or take too long.
            withTimeoutOrNull(DELETION_FIRST_MS) { deletion.join() }
            logouts()
        }
        try {
            clean(session.generation)
        } finally {
            release.join()
            // No new session starts before the deletion ends: it uses the same folder.
            deletion.join()
            dispose(api)
            opened = null
        }
    }

    override suspend fun signOut(id: String) {
        val login = changes.withLock {
            if (ready()?.login == id) {
                leave(logout = true)
                return
            }
            withContext(NonCancellable) { remove(id) }
        } ?: return
        withContext(NonCancellable) { if (!logOut(login) && login.host.isNotEmpty()) silent.value += login.host }
    }

    /** Takes a login that is not open out of the list. What it returns still has to end at its server. */
    private suspend fun remove(id: String): Farewell? {
        val row = rows.value.find { it.id == id } ?: return null
        val login = farewell(row)
        if (!forget(row)) {
            setWarning(ApiError.Storage)
            return null
        }
        if (id in ended) setWarning(ApiError.LoginKept)
        if ((over.value?.form as? Phase.SignIn ?: previous)?.entry?.id == id) closeForms()
        val phase = current.value
        if (phase is Phase.SignIn && phase.entry?.id == id || phase == Phase.Choose && rows.value.isEmpty()) current.value = without(row)
        checkLimit()
        return login
    }

    override suspend fun signOutAll() = changes.withLock { withContext(NonCancellable) { endAll() } }

    private suspend fun endAll() {
        val all = rows.value
        if (all.isEmpty()) return
        val logins = all.mapNotNull { farewell(it) }
        val undo = snapshot()
        rows.value = emptyList()
        ended += all.map { it.id }
        openId = null
        opening = null
        // Also a login of version 0.2.0 that could not be read yet.
        imported = true
        // One write puts the whole set out of use. Without it nothing is signed out.
        if (!persist()) {
            undo()
            return setWarning(ApiError.Storage)
        }
        val session = ready()?.takeIf { !it.isDemo }
        val api = session?.repository as? HttpArchiveApi
        api?.stop()
        clearWarning()
        unchecked.value = false
        closeForms()
        val demo = ready()?.isDemo == true
        if (!demo) current.value = Phase.Leaving
        val left = (all.map { it.id } + FIRST_LOGIN).filterNot { erase(it) }
        hints = Hints()
        try { vault.remember(hints) } catch (error: ArchiveException) { setWarning(error.error) }
        when {
            demo -> if (left.isNotEmpty()) setWarning(ApiError.LoginKept)
            left.isEmpty() -> current.value = Phase.Connect
            else -> { undeleted += left; current.value = Phase.ClearFailed(Phase.Connect) }
        }
        val logouts: suspend () -> Unit = {
            val dead = coroutineScope { logins.map { async { it.host.takeUnless { _ -> logOut(it) } } }.awaitAll() }
            silent.value += dead.filterNotNull().filter { it.isNotEmpty() }
        }
        if (session != null && api != null) wipe(session, api, logouts) else logouts()
    }

    private suspend fun release(api: HttpArchiveApi): Boolean = try {
        withTimeoutOrNull(5_000) { api.logout(); true } ?: false
    } catch (_: ArchiveException) {
        false
    }

    private suspend fun dispose(api: HttpArchiveApi) = withContext(NonCancellable) {
        val closed = withContext(Dispatchers.IO) {
            try {
                api.close()
                true
            } catch (_: IOException) {
                false
            }
        }
        if (!closed) dropCache()
    }

    override suspend fun clearCache() = changes.withLock {
        val session = ready() ?: return@withLock
        val files = try { cleanup(session.generation, false); null } catch (error: ArchiveException) { error }
        withContext(Dispatchers.IO) {
            try {
                (session.repository as? HttpArchiveApi)?.clearCache()
            } catch (_: IOException) {
                throw ArchiveException(ApiError.Storage)
            }
        }
        // The session runs without the folder while an older deletion is still due.
        if (cacheKept) dropCache()
        if (cacheKept) throw ArchiveException(ApiError.CacheKept)
        if (files != null) throw files
    }
}
