package io.github.geiserx.tgarchive.feature.connect

import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.session.Phase
import io.github.geiserx.tgarchive.session.SessionActions
import java.net.InetAddress
import java.net.UnknownHostException
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectViewModelTest {
    private val main = StandardTestDispatcher()
    private val actions = RecordingActions()
    private val nonLocal = InetAddress.getByAddress(ByteArray(4))

    @Before fun setup() = Dispatchers.setMain(main)
    @After fun cleanup() = Dispatchers.resetMain()

    @Test fun anyLocalAnswerPromptsBeforeConnectingAndKeepsThePastedLink() = runTest(main) {
        val input = "https://archive.example/path#token=A+b%2F"
        val model = ConnectViewModel { host ->
            assertEquals("archive.example", host)
            listOf(nonLocal, InetAddress.getLoopbackAddress())
        }
        model.paste(input)
        model.submit(actions) { model.denied() }
        advanceUntilIdle()
        assertEquals(ApiError.LocalNetworkDenied, model.error)
        assertTrue(actions.inputs.isEmpty())
        assertFalse(model.busy)

        model.submit(actions)
        advanceUntilIdle()
        assertEquals(listOf(input), actions.inputs)
    }

    @Test fun leavingTheFormForgetsWhatItHoldsAlsoWhileARequestRuns() = runTest(main) {
        val lookup = CompletableDeferred<List<InetAddress>>()
        var lookups = 0
        val model = ConnectViewModel { if (++lookups == 1) lookup.await() else listOf(nonLocal) }
        model.paste("https://archive.example/#token=demo")
        assertTrue(model.hasLink)
        model.submit(actions) { error("unexpected prompt") }
        runCurrent()
        assertTrue(model.busy)
        model.clear()
        assertFalse("the form is free at once", model.busy)
        assertEquals("", model.address)
        assertFalse(model.hasLink)
        assertNull(model.error)
        model.submit(actions)
        assertFalse("nothing is ready to send", model.busy)
        // The old request has not ended yet. When it does, that changes nothing of a new one.
        val answer = CompletableDeferred<Unit>()
        actions.wait = answer
        model.edit("other.example")
        model.submit(actions) { error("unexpected prompt") }
        runCurrent()
        assertTrue(model.busy)
        answer.complete(Unit)
        advanceUntilIdle()
        assertFalse(model.busy)
        assertEquals(listOf("other.example"), actions.inputs)
    }

    @Test fun localNamesPromptBeforeLookup() = runTest(main) {
        for (suffix in listOf("local", "lan", "home.arpa")) {
            val model = ConnectViewModel { error("unexpected lookup") }
            model.edit("archive.$suffix")
            model.submit(actions) { model.denied() }
            advanceUntilIdle()
            assertEquals(ApiError.LocalNetworkDenied, model.error)
        }
        assertTrue(actions.inputs.isEmpty())
    }

    @Test fun nonLocalAnswersConnectWithoutPrompting() = runTest(main) {
        val model = ConnectViewModel { listOf(nonLocal) }
        model.edit("archive.example")
        model.submit(actions) { error("unexpected prompt") }
        advanceUntilIdle()
        assertEquals(listOf("archive.example"), actions.inputs)
    }

    @Test fun pendingLookupBlocksDuplicatesAndAnUnresolvableNameStillConnects() = runTest(main) {
        val pending = CompletableDeferred<List<InetAddress>>()
        var lookups = 0
        val model = ConnectViewModel {
            if (++lookups == 1) pending.await() else listOf(nonLocal)
        }
        model.edit("archive.example")
        model.submit(actions) { error("unexpected prompt") }
        runCurrent()
        assertTrue(model.busy)
        model.submit(actions) { error("duplicate submission") }
        // Not resolvable on the device (offline, or only through a proxy): no local
        // address to ask for, so the connection itself runs and reports.
        pending.completeExceptionally(UnknownHostException())
        advanceUntilIdle()
        assertEquals(1, lookups)
        assertEquals(listOf("archive.example"), actions.inputs)
        assertEquals(null, model.error)
    }

    @Test fun aLocalAddressWithoutASchemeSaysThatHttpMustBeTyped() = runTest(main) {
        val model = ConnectViewModel { listOf(InetAddress.getLoopbackAddress()) }
        suspend fun errorOf(input: String, failure: ApiError): ApiError? {
            actions.failure = failure
            model.edit(input)
            model.submit(actions)
            advanceUntilIdle()
            return model.error
        }
        assertEquals(ApiError.NoHttps, errorOf("nas.local:8080", ApiError.Offline))
        assertEquals(ApiError.NoHttps, errorOf("nas.local:8080", ApiError.Timeout))
        assertEquals("the scheme was typed", ApiError.Offline, errorOf("http://nas.local:8080", ApiError.Offline))
        assertEquals("the scheme was typed", ApiError.Offline, errorOf("https://nas.local:8080", ApiError.Offline))
        assertEquals("not a local address", ApiError.Offline, errorOf("archive.example", ApiError.Offline))
        assertEquals("https did answer", ApiError.Tls, errorOf("nas.local:8080", ApiError.Tls))
        assertEquals("http is never tried by itself", listOf("nas.local:8080"), actions.inputs.filter { "nas" in it && "://" !in it }.distinct())
    }

    private class RecordingActions : SessionActions {
        val inputs = mutableListOf<String>()
        var failure: ApiError? = null
        var wait: Deferred<Unit>? = null
        override suspend fun connect(input: String) {
            inputs += input
            wait?.await()
            failure?.let { throw ArchiveException(it) }
        }
        override suspend fun signIn(form: Phase.SignIn, username: String, password: String) = error("unused")
        override suspend fun signInWithToken(form: Phase.SignIn, token: String) = error("unused")
        override suspend fun startDemo() = error("unused")
        override suspend fun restore() = error("unused")
        override suspend fun signOut(generation: Long?) = error("unused")
        override suspend fun sessionEnded(generation: Long) = error("unused")
        override suspend fun clearCache() = error("unused")
    }
}
