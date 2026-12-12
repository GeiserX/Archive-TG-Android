package io.github.geiserx.tgarchive.session

import android.content.Context
import io.github.geiserx.tgarchive.api.*
import io.github.geiserx.tgarchive.api.model.AuthCheck
import io.github.geiserx.tgarchive.api.model.LoginResponse
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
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
    class SignIn(
        val server: ServerAddress,
        val prefilledToken: String? = null,
        val reason: EndReason? = null,
    ) : Phase
    data class Ready(val session: Session) : Phase
}

class SessionStore internal constructor(
    private val vault: SessionVault,
    private val scope: CoroutineScope,
    private val demoFactory: suspend () -> ArchiveRepository,
    private val cleanup: suspend (generation: Long, ending: Boolean) -> Unit,
    private val cacheDir: File?,
    private val now: () -> Long = System::currentTimeMillis,
) : SessionActions {
    constructor(
        context: Context,
        scope: CoroutineScope,
        demoFactory: suspend () -> ArchiveRepository,
        cleanup: suspend (generation: Long, ending: Boolean) -> Unit,
    ) : this(AndroidSessionVault(context), scope, demoFactory, cleanup, File(context.cacheDir, "archive-http"))

    private val changes = Mutex()
    private val signingIn = AtomicBoolean()
    private var nextGeneration = 0L
    private var selected: ServerAddress? = null
    private var previous: Phase.SignIn? = null
    private var hints = Hints()
    private val current = MutableStateFlow<Phase>(Phase.Restoring)
    val phase = current.asStateFlow()
    private val warning = MutableStateFlow<ApiError?>(null)
    val connectionProblem = warning.asStateFlow()
    private val limited = MutableStateFlow(false)
    val rateLimited = limited.asStateFlow()
    val lastServer: String? get() = hints.base
    val lastUsername: String? get() = hints.username
    val canCancel: Boolean get() = previous != null

    fun dismissConnectionProblem() { warning.value = null }

    private fun client(server: ServerAddress, generation: Long, cookie: Cookie? = null) =
        HttpArchiveApi(server, cacheDir, ViewerCookieJar(server, cookie, now)) {
            scope.launch { sessionEnded(generation) }
        }

    override suspend fun restore() = changes.withLock {
        if (current.value != Phase.Restoring) return@withLock
        hints = vault.hints()
        // A process death can leave an unfinished generation's temporary files.
        withContext(Dispatchers.IO) { cacheDir?.deleteRecursively() }
        val record = vault.load()
        if (record == null) {
            current.value = Phase.Connect
            return@withLock
        }
        val server: ServerAddress
        val cookie: Cookie?
        val role: Role
        try {
            server = ServerAddress.parse(record.base)
            cookie = record.cookie(server)
            role = Role.valueOf(record.role)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            current.value = Phase.Connect
            vault.clear()
            return@withLock
        }
        selected = server
        if (cookie != null && cookie.expiresAt <= now()) {
            current.value = Phase.SignIn(server, reason = EndReason.EXPIRED)
            vault.clear()
            return@withLock
        }
        val generation = ++nextGeneration
        val api = client(server, generation, cookie)
        if (role == Role.ANONYMOUS) api.jar.disable()
        // Do not unlock downloads until the server confirms its current policy.
        val session = Session(generation, api, server.host, record.username, role, true, false)
        publish(session)
        scope.launch { verifyRestored(session, record, api) }
        Unit
    }

    /** Retry from the connection banner without creating a new server session. */
    suspend fun retryVerification() {
        val (session, record) = changes.withLock {
            val session = ready() ?: return
            if (session.isDemo) return
            session to (vault.load() ?: return)
        }
        verifyRestored(session, record, session.repository as HttpArchiveApi)
    }

    private suspend fun verifyRestored(session: Session, record: StoredSession, api: HttpArchiveApi) {
        try {
            val check = api.authCheck()
            changes.withLock {
                if (ready()?.generation != session.generation) return@withLock
                if (check.authRequired && (!check.authenticated || api.jar.cookie == null)) {
                    leave(logout = false)
                } else {
                    check.available()
                    if (!check.authRequired) api.jar.disable()
                    val refreshed = session.copy(
                        role = check.roleOr(session.role),
                        username = check.username ?: session.username,
                        noDownload = check.noDownload ?: record.noDownload,
                    )
                    save(refreshed, api)
                    publish(refreshed)
                }
            }
        } catch (error: ArchiveException) {
            changes.withLock {
                if (ready()?.generation == session.generation) {
                    if (error.error == ApiError.SessionEnded) leave(logout = false)
                    else warning.value = error.error
                }
            }
        }
    }

    suspend fun changeServer() = changes.withLock {
        previous = current.value as? Phase.SignIn ?: return@withLock
        current.value = Phase.Connect
    }

    suspend fun cancelChange() = changes.withLock {
        previous?.let { current.value = it }
        previous = null
    }

    override suspend fun connect(input: String) = changes.withLock {
        val server = ServerAddress.parse(input)
        if (ready() != null) leave(logout = true)
        val probe = HttpArchiveApi(server)
        val check = try { probe.authCheck() } finally { probe.close() }
        check.available()
        val updated = Hints(server.base, hints.username.takeIf { hints.base == server.base })
        vault.remember(updated)
        hints = updated
        selected = server
        previous = null
        if (check.authRequired) {
            current.value = Phase.SignIn(server, ShareLink.fragment(input))
        } else {
            val generation = ++nextGeneration
            val api = client(server, generation)
            api.jar.disable()
            val session = Session(generation, api, server.host, null, Role.ANONYMOUS, check.noDownload ?: false, false)
            try {
                save(session, api)
                publish(session)
            } finally {
                if (ready()?.generation != generation) dispose(api)
            }
        }
    }

    override suspend fun signIn(username: String, password: String) {
        if (username.isBlank() || password.isEmpty()) throw ArchiveException(ApiError.InvalidRequest)
        submit(username.trim()) { api, _ -> api.login(username.trim(), password) }
    }

    override suspend fun signInWithToken(token: String) {
        submit(null) { api, server -> api.tokenLogin(ShareLink.token(token, server)) }
    }

    private suspend fun submit(
        username: String?,
        login: suspend (HttpArchiveApi, ServerAddress) -> LoginResponse,
    ) {
        if (!signingIn.compareAndSet(false, true)) return
        try {
            changes.withLock {
                if (limited.value) throw ArchiveException(ApiError.RateLimited)
                val server = (current.value as? Phase.SignIn)?.server ?: return@withLock
                val generation = ++nextGeneration
                val api = client(server, generation)
                val rejected = if (username == null) ApiError.InvalidLink else ApiError.WrongCredentials
                try {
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
                    if (!check.authRequired) {
                        if (username == null) throw ArchiveException(rejected)
                        api.jar.disable()
                    }
                    val role = check.roleOr(parseRole(result.role ?: if (username == null) "token" else "viewer"))
                    val name = check.username ?: result.username ?: username
                    val session = Session(generation, api, server.host, name, role,
                        check.noDownload ?: result.noDownload ?: false, false)
                    if (username != null) {
                        val updated = Hints(server.base, username)
                        vault.remember(updated)
                        hints = updated
                    }
                    withContext(NonCancellable) {
                        save(session, api)
                        publish(session)
                    }
                } catch (error: ArchiveException) {
                    if (error.error == ApiError.RateLimited) {
                        limited.value = true
                        scope.launch {
                            delay(60_000)
                            limited.value = false
                        }
                    }
                    throw error
                } finally {
                    if (ready()?.generation != generation) withContext(NonCancellable) {
                        api.stop()
                        if (api.jar.cookie != null) release(api)
                        dispose(api)
                    }
                }
            }
        } finally {
            signingIn.set(false)
        }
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

    private suspend fun save(session: Session, api: HttpArchiveApi) {
        val cookie = api.jar.cookie
        if (session.role != Role.ANONYMOUS && cookie == null) throw ArchiveException(ApiError.SessionEnded)
        vault.save(StoredSession(checkNotNull(selected).base, session.username, session.role.name,
            session.noDownload, cookie?.value, cookie?.expiresAt, cookie?.secure == true, cookie?.path ?: "/"))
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
                                save(latest, api)
                            } catch (error: ArchiveException) {
                                warning.value = error.error
                            }
                        }
                    }
                }
            }
        }
        warning.value = null
        current.value = Phase.Ready(session)
    }

    private fun ready() = (current.value as? Phase.Ready)?.session

    override suspend fun startDemo() = changes.withLock {
        if (ready() != null) leave(logout = true)
        previous = null
        selected = null
        publish(Session(++nextGeneration, demoFactory(), null, null, Role.ANONYMOUS, false, true))
    }

    override suspend fun signOut() = changes.withLock { leave(logout = true) }

    override suspend fun sessionEnded(generation: Long) = changes.withLock {
        if (ready()?.generation == generation) leave(logout = false)
    }

    private suspend fun leave(logout: Boolean) {
        val session = ready() ?: return
        val api = session.repository as? HttpArchiveApi
        val server = selected?.takeIf { session.role != Role.ANONYMOUS && !session.isDemo }
        warning.value = null
        api?.stop()
        current.value = if (server == null) Phase.Connect
            else Phase.SignIn(server, reason = if (logout) null else EndReason.ENDED)
        withContext(NonCancellable) {
            try {
                vault.clear()
            } finally {
                val release = async { !logout || server == null || api == null || release(api) }
                try {
                    cleanup(session.generation, true)
                } finally {
                    if (!release.await() && server != null) {
                        current.value = Phase.SignIn(server, reason = EndReason.LOCAL_ONLY)
                    }
                    if (api != null) dispose(api)
                }
            }
        }
    }

    private suspend fun release(api: HttpArchiveApi): Boolean = try {
        withTimeoutOrNull(5_000) { api.logout(); true } ?: false
    } catch (_: ArchiveException) {
        false
    }

    private suspend fun dispose(api: HttpArchiveApi) = withContext(NonCancellable + Dispatchers.IO) {
        try {
            api.close()
        } catch (_: IOException) {
            cacheDir?.deleteRecursively()
        }
        Unit
    }

    override suspend fun clearCache() = changes.withLock {
        val session = ready() ?: return@withLock
        cleanup(session.generation, false)
        withContext(Dispatchers.IO) {
            try {
                (session.repository as? HttpArchiveApi)?.clearCache()
            } catch (_: IOException) {
                throw ArchiveException(ApiError.Storage)
            }
        }
        Unit
    }
}
