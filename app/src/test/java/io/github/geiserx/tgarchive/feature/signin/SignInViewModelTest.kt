package io.github.geiserx.tgarchive.feature.signin

import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.feature.settings.RecordingActions
import io.github.geiserx.tgarchive.session.Phase
import io.github.geiserx.tgarchive.session.ServerAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SignInViewModelTest {
    private val main = StandardTestDispatcher()

    @Before fun setup() = Dispatchers.setMain(main)
    @After fun cleanup() = Dispatchers.resetMain()

    private var answer: ApiError = ApiError.InvalidLink
    private var sentWith: Phase.SignIn? = null
    private val actions = object : RecordingActions() {
        override suspend fun signInWithToken(form: Phase.SignIn, token: String) {
            sentWith = form
            throw ArchiveException(answer)
        }
    }

    private fun failed() = SignInViewModel().apply {
        bind(Phase.SignIn(ServerAddress.parse("archive.example")), null)
        open("https://archive.example/#token=x")
        submit(actions, limited = false)
    }

    @Test fun switchingBetweenAccountAndLinkClearsTheError() = runTest(main) {
        val model = failed()
        advanceUntilIdle()
        assertEquals(ApiError.InvalidLink, model.error)
        assertEquals("it goes with the form it was typed for", "https://archive.example", sentWith?.server?.base)
        model.choose(link = true)
        assertEquals("the same way keeps its error", ApiError.InvalidLink, model.error)
        model.choose(link = false)
        assertNull(model.error)
    }

    @Test fun tooManyAttemptsStayWhenSwitching() = runTest(main) {
        answer = ApiError.RateLimited
        val model = failed()
        advanceUntilIdle()
        model.choose(link = false)
        assertEquals(ApiError.RateLimited, model.error)
    }

    @Test fun aReceivedLinkOpensItsOwnTab() = runTest(main) {
        val model = SignInViewModel()
        model.bind(Phase.SignIn(ServerAddress.parse("archive.example")), "reader")
        assertFalse(model.share)
        model.open("https://archive.example/#token=x")
        assertTrue(model.share)
        assertEquals("https://archive.example/#token=x", model.token.text)
        assertEquals("reader", model.username)
    }
}
