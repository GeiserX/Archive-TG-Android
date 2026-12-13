package io.github.geiserx.tgarchive.session

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.api.TestTrust
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The whole session against a real HTTPS server, on Android's main thread,
 * where the platform refuses network writes (issue #55: closing a TLS socket
 * writes close_notify, and that crashed Continue on every https server).
 *
 * The server's certificate is made here, at run time; only debug builds can
 * trust it ([TestTrust]). No key is stored in the repository.
 */
@RunWith(AndroidJUnit4::class)
class HttpsSessionTest {
    private val server = MockWebServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val vault = Vault()
    private val signedOut = """{"auth_required":true,"authenticated":false}"""
    private val signedIn = """{"auth_required":true,"authenticated":true,"role":"viewer","no_download":false}"""

    @Before fun startHttps() {
        val root = HeldCertificate.Builder().certificateAuthority(0).build()
        val leaf = HeldCertificate.Builder().signedBy(root)
            // The server is not started yet, so name every way a local URL can reach it.
            .addSubjectAlternativeName("localhost").addSubjectAlternativeName("127.0.0.1")
            .addSubjectAlternativeName("::1").build()
        val serving = HandshakeCertificates.Builder().heldCertificate(leaf, root.certificate).build()
        val trusting = HandshakeCertificates.Builder().addTrustedCertificate(root.certificate).build()
        server.useHttps(serving.sslSocketFactory())
        server.start()
        TestTrust.configure = { it.sslSocketFactory(trusting.sslSocketFactory(), trusting.trustManager) }
    }

    @After fun stop() {
        TestTrust.configure = null
        scope.cancel()
        server.close()
    }

    private fun reply(body: String, cookie: Boolean = false, delaySeconds: Long = 0) {
        val headers = if (cookie) headersOf("Set-Cookie", "viewer_auth=fixture; HttpOnly; Secure; Path=/") else headersOf()
        server.enqueue(MockResponse.Builder().code(200).headers(headers).body(body)
            .headersDelay(delaySeconds, TimeUnit.SECONDS).build())
    }

    private fun next() = checkNotNull(server.takeRequest(10, TimeUnit.SECONDS)) { "no request reached the server" }

    /** Runs [block] on the main thread, as the screens do. */
    private fun <T> onMain(block: suspend () -> T): T = runBlocking { withContext(Dispatchers.Main) { block() } }

    private fun store() = SessionStore(vault, scope, { error("no demo") }, { _, _ -> }, cacheDir = null)

    @Test fun connectSignInCancelAndSignOutOverHttpsOnTheMainThread() {
        val base = server.url("/archive").toString()
        assertTrue(base.startsWith("https://"))
        val store = store()
        onMain { store.restore() }

        // Connect: the probe's TLS socket is closed afterwards (the #55 crash).
        reply(signedOut)
        onMain { store.connect(base) }
        assertTrue(store.phase.value is Phase.SignIn)
        assertEquals("/archive/api/auth/check", next().url.encodedPath)

        // A sign-in the reader abandons after the login set a cookie: cancelled on the main
        // thread, it logs out over TLS and disposes a client whose pool holds a TLS socket.
        reply("""{"success":true}""", cookie = true)
        reply(signedIn, delaySeconds = 5)
        reply("""{"success":true}""")
        val attempt = scope.launch {
            try { store.signIn("reader", "p") } catch (_: ArchiveException) { /* the cancel below ends it */ }
        }
        // Waits here, off the main thread, so the attempt can run there and reach the server.
        assertEquals("/archive/api/login", next().url.encodedPath)
        assertEquals("/archive/api/auth/check", next().url.encodedPath)
        onMain { attempt.cancelAndJoin() }
        assertEquals("/archive/api/logout", next().url.encodedPath)
        assertTrue(store.phase.value is Phase.SignIn)
        assertNull(vault.saved)

        // A real sign-in, then sign-out with its logout and client disposal.
        reply("""{"success":true}""", cookie = true)
        reply(signedIn)
        onMain { store.signIn("reader", "p") }
        assertTrue(store.phase.value is Phase.Ready)
        assertEquals("/archive/api/login", next().url.encodedPath)
        assertEquals("/archive/api/auth/check", next().url.encodedPath)
        reply("""{"success":true}""")
        onMain { store.signOut() }
        assertTrue(store.phase.value is Phase.SignIn)
        assertEquals("/archive/api/logout", next().url.encodedPath)
        assertNull(vault.saved)
    }

    @Test fun anUntrustedCertificateIsStillRefused() {
        TestTrust.configure = null
        val store = store()
        onMain { store.restore() }
        reply(signedOut)
        val error = try {
            onMain { store.connect(server.url("/archive").toString()) }
            null
        } catch (e: ArchiveException) {
            e.error
        }
        // The platform's own checks still apply: a certificate nobody trusts fails, the app stays up.
        assertEquals(ApiError.Tls, error)
        assertEquals(Phase.Connect, store.phase.value)
    }

    private class Vault : SessionVault {
        @Volatile var saved: StoredSession? = null
        private var hints = Hints()
        override suspend fun load() = saved
        override suspend fun save(session: StoredSession) { saved = session }
        override suspend fun clear() { saved = null }
        override suspend fun hints() = hints
        override suspend fun remember(hints: Hints) { this.hints = hints }
    }
}
