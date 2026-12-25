package io.github.geiserx.tgarchive.api

import java.io.IOException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import okhttp3.Headers.Companion.headersOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ApiErrorTest {
    @Test fun onlyAnErrorThatCanPassOffersARetry() {
        for (error in listOf(ApiError.Offline, ApiError.Timeout, ApiError.NoHttps, ApiError.DatabaseUnavailable, ApiError.Http(502),
            ApiError.Http(408), ApiError.TooManyRequests())) {
            assertTrue("$error", error.canRetry)
        }
        for (error in listOf(
            ApiError.WrongCredentials, ApiError.InvalidLink, ApiError.DifferentServer, ApiError.Tls,
            ApiError.RateLimited, ApiError.HttpsRequired, ApiError.SessionEnded, ApiError.Http(418),
        )) assertFalse("$error", error.canRetry)
    }

    @Test fun aServerCanSayWhenTheNextRequestMayCome() {
        val now = 784_111_770_000 // 7 s before the date below.
        fun at(value: String) = retryAt(headersOf("Retry-After", value), now)
        assertEquals(now + 120_000, at("120"))
        assertEquals(784_111_777_000, at("Sun, 06 Nov 1994 08:49:37 GMT"))
        for (nothing in listOf("0", "-5", "soon", "Sun, 06 Nov 1994 08:49:20 GMT")) assertNull(nothing, at(nothing))
        assertNull(retryAt(headersOf(), now))
        assertTrue("no overflow", checkNotNull(at("${Long.MAX_VALUE}")) > now)
    }

    @Test fun eachCauseHasItsOwnSentence() {
        assertNotEquals("a busy server says nothing about signing in",
            ApiError.RateLimited.messageId(), ApiError.TooManyRequests().messageId())
        assertNotEquals("this device's storage is not the server's answer",
            ApiError.Decoding.messageId(), ApiError.Storage.messageId())
    }

    @Test fun onlyARefusedCertificateIsOne() {
        val refused = SSLHandshakeException("no").apply { initCause(CertificateException("no trust anchor")) }
        assertEquals(ApiError.Tls, refused.failure())
        assertEquals(ApiError.Tls, SSLPeerUnverifiedException("other name").failure())
        // What a plain http server gives to an https request.
        assertEquals(ApiError.Offline, SSLException("Unsupported or unrecognized SSL message").failure())
        assertEquals(ApiError.Offline, IOException("reset").failure())
    }

    @Test fun aRetryThatFailsAtOnceStillShows() = runTest {
        suspend fun time(retry: Boolean, work: suspend () -> Unit): Long {
            val start = currentTime
            try {
                showingRetry(retry) { work() }
            } catch (_: ArchiveException) {
            }
            return currentTime - start
        }
        assertEquals(RETRY_SHOWS_MS, time(retry = true) { throw ArchiveException(ApiError.Offline) })
        assertEquals("a first try does not wait", 0L, time(retry = false) { throw ArchiveException(ApiError.Offline) })
        assertEquals("a success does not wait", 0L, time(retry = true) { })
        try {
            showingRetry(retry = true) { throw ArchiveException(ApiError.Timeout) }
            fail("the error is lost")
        } catch (failure: ArchiveException) {
            assertEquals(ApiError.Timeout, failure.error)
        }
    }
}
