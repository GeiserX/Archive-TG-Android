package io.github.geiserx.tgarchive.api

import java.io.IOException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ApiErrorTest {
    @Test fun onlyAnErrorThatCanPassOffersARetry() {
        for (error in listOf(ApiError.Offline, ApiError.Timeout, ApiError.NoHttps, ApiError.DatabaseUnavailable, ApiError.Http(502))) {
            assertTrue("$error", error.canRetry)
        }
        for (error in listOf(
            ApiError.WrongCredentials, ApiError.InvalidLink, ApiError.DifferentServer, ApiError.Tls,
            ApiError.RateLimited, ApiError.HttpsRequired, ApiError.SessionEnded, ApiError.Http(418),
        )) assertFalse("$error", error.canRetry)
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
