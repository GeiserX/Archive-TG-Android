package io.github.geiserx.tgarchive.api

import io.github.geiserx.tgarchive.session.ServerAddress
import java.time.Instant
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okhttp3.Request
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HttpArchiveApiTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer().apply { start() }
    private val base = ServerAddress.parse(server.url("/a%20b").toString())
    private val ended = AtomicInteger()
    private val api by lazy { HttpArchiveApi(base, folder.newFolder()) { ended.incrementAndGet() } }

    @After fun close() {
        api.close()
        server.close()
    }

    private fun answer(body: String = "{}", code: Int = 200, vararg headers: String) {
        server.enqueue(MockResponse(code, headersOf(*headers), body))
    }

    private fun next() = checkNotNull(server.takeRequest(3, TimeUnit.SECONDS))

    private suspend fun failure(expected: ApiError, action: suspend () -> Unit) {
        try {
            action()
            fail("Expected $expected")
        } catch (error: ArchiveException) {
            assertEquals(expected, error.error)
        }
    }

    @Test fun repliesAreParsedOnTheDecodingDispatcherNotTheCallers() = runBlocking {
        // Counts every block it runs: a page parsed on the caller's thread never comes here.
        val parsed = AtomicInteger()
        val decoding = object : CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
                parsed.incrementAndGet()
                Dispatchers.Default.dispatch(context, block)
            }
        }
        val counted = HttpArchiveApi(base, decoding = decoding)
        try {
            answer("""[{"id":1,"date":0}]""")
            assertEquals(1, counted.messages("1").messages.size)
            val afterMessages = parsed.get()
            assertTrue("a page of messages is parsed off the caller", afterMessages > 0)
            answer("""{"chats":[]}""")
            counted.chats()
            assertTrue("every other reply too", parsed.get() > afterMessages)
        } finally {
            counted.close()
        }
    }

    @Test fun endpointsKeepThePrefixAndEncodeOnlyOnce() = runBlocking {
        answer()
        api.health()
        assertEquals("/a%20b/api/health", next().target)
        answer("""{"chats":[]}""")
        api.chats(search = "a+b", folderId = 9)
        val chats = next()
        assertEquals("/a%20b/api/chats?limit=50&offset=0&search=a%2Bb&archived=false&folder_id=9", chats.target)
        assertEquals("application/json", chats.headers["Accept"])
        assertEquals("no-store", chats.headers["Cache-Control"])
        answer("""{"ref":123}""")
        assertEquals("123", api.chat("x/y").ref)
        assertEquals("/a%20b/api/chats/x%2Fy", next().target)
        answer("""{"folders":[]}""")
        assertTrue(api.folders().isEmpty())
        assertEquals("/a%20b/api/folders", next().target)
        answer("""{"count":"4"}""")
        assertEquals(4L, api.archivedCount())
        assertEquals("/a%20b/api/archived/count", next().target)
        answer("""{"topics":[]}""")
        assertTrue(api.topics("a").isEmpty())
        assertEquals("/a%20b/api/chats/a/topics", next().target)
        answer("""{"results":[]}""")
        api.search("+")
        assertEquals("/a%20b/api/search/messages?q=%2B&limit=20&offset=0", next().target)
        answer()
        api.stats()
        assertEquals("/a%20b/api/stats", next().target)
        for (ref in listOf(".", "..", " ")) failure(ApiError.InvalidRequest) { api.chat(ref) }
    }

    @Test fun cursorModesNeverOverlap() = runBlocking {
        val instant = Instant.parse("2026-01-01T00:00:00.123456Z")
        for (cursor in listOf(Cursor.Newest, Cursor.Before(instant, 5), Cursor.BeforeId(6), Cursor.After(7))) {
            answer("""[{}]""")
            assertEquals(1, api.messages("a", cursor = cursor, topicId = 8).dropped)
            val url = next().url
            assertEquals("/a%20b/api/chats/a/messages", url.encodedPath)
            assertEquals("8", url.queryParameter("topic_id"))
            assertEquals((cursor as? Cursor.Before)?.date?.toString(), url.queryParameter("before_date"))
            assertEquals(when (cursor) {
                is Cursor.Before -> "5"
                is Cursor.BeforeId -> "6"
                else -> null
            }, url.queryParameter("before_id"))
            assertEquals((cursor as? Cursor.After)?.id?.toString(), url.queryParameter("after_id"))
        }
    }

    @Test fun cookiesStayInsideTheSelectedArchive() = runBlocking {
        answer("{}", 200, "Set-Cookie", "viewer_auth=fixture; Path=/; HttpOnly", "Set-Cookie", "other=x")
        api.login("reader", " p ")
        val login = next()
        assertEquals("/a%20b/api/login", login.target)
        assertEquals("""{"username":"reader","password":" p "}""", login.body?.utf8())
        assertNull(login.headers["Cookie"])
        assertTrue(api.jar.loadForRequest(server.url("/a%20bad/api")).isEmpty())
        assertTrue(api.jar.loadForRequest(base.url.newBuilder().port(1).build()).isEmpty())
        answer("""{"authenticated":true,"auth_required":true}""")
        api.authCheck()
        assertEquals("viewer_auth=fixture", next().headers["Cookie"])
        answer("""{"success":true}""", 200, "Set-Cookie", "viewer_auth=; Max-Age=0; Path=/")
        api.logout()
        assertEquals("{}", next().body?.utf8())
        assertNull(api.jar.cookie)
        answer("{}", 200, "Set-Cookie", "viewer_auth=fixture; Secure; Path=/")
        api.tokenLogin("A+b%2F")
        val link = next()
        assertEquals("/a%20b/auth/token", link.target)
        assertEquals("""{"token":"A+b%2F"}""", link.body?.utf8())
        assertNull(api.jar.cookie)
        assertTrue(api.jar.requiresHttps)
    }

    @Test fun mapsFailuresAndNeverReplaysLogin() = runBlocking {
        answer(code = 401)
        failure(ApiError.WrongCredentials) { api.login("reader", "p") }
        answer(code = 401)
        failure(ApiError.InvalidLink) { api.tokenLogin("demo") }
        answer("{}", 503, "Retry-After", "0")
        failure(ApiError.DatabaseUnavailable) { api.tokenLogin("demo") }
        assertEquals(3, server.requestCount)
        answer("", 302, "Location", "/another")
        failure(ApiError.Http(302)) { api.health() }
        answer("html")
        failure(ApiError.WrongServer) { api.authCheck() }
        answer(code = 404)
        failure(ApiError.WrongServer) { api.authCheck() }
        answer("""{"detail":"Database not available"}""", 500)
        failure(ApiError.DatabaseUnavailable) { api.tokenLogin("demo") }
        answer("""{"detail":"Login not configured"}""", 503)
        failure(ApiError.SetupRequired) { api.login("reader", "p") }
        api.active = true
        for ((code, error) in mapOf(400 to ApiError.InvalidRequest, 422 to ApiError.InvalidRequest,
            403 to ApiError.AccessDenied, 404 to ApiError.NotFound, 429 to ApiError.RateLimited,
            500 to ApiError.Http(500), 503 to ApiError.DatabaseUnavailable)) {
            answer("html", code)
            failure(error) { api.stats() }
        }
        assertEquals(0, ended.get())
        repeat(2) {
            answer(code = 401)
            failure(ApiError.SessionEnded) { api.stats() }
        }
        assertEquals(1, ended.get())
    }

    private fun read(request: MediaRequest, range: String? = null): Pair<Int, String> {
        val url = (api.source(request) as MediaSource.Remote).url
        val call = api.client.newCall(Request.Builder().url(url).apply {
            if (range != null) header("Range", range)
        }.build())
        return call.execute().use { it.code to it.body.string() }
    }

    @Test fun revalidatesFullBytesAndNeverSubstitutesThemForRangesOrDenials() {
        val request = MediaRequest.Original("a", "7/video")
        answer("abcd", 200, "ETag", "\"one\"", "Cache-Control", "private, no-cache")
        assertEquals(200 to "abcd", read(request))
        assertEquals("/a%20b/media/a/7%2Fvideo", next().target)
        answer("", 304)
        assertEquals(200 to "abcd", read(request))
        assertEquals("\"one\"", next().headers["If-None-Match"])
        answer("cd", 206, "Content-Range", "bytes 2-3/4")
        assertEquals(206 to "cd", read(request, "bytes=2-3"))
        assertNull(next().headers["If-None-Match"])
        answer("", 416)
        assertEquals(416 to "", read(request, "bytes=6-"))
        answer("", 403)
        assertEquals(403 to "", read(request))
        api.clearCache()
        answer("new")
        assertEquals(200 to "new", read(request))
        next()
        next()
        assertNull(next().headers["If-None-Match"])
    }

    @Test fun mediaUsesTheSameJarAndEndsOnlyTheActiveGeneration() = runBlocking {
        answer("{}", 200, "Set-Cookie", "viewer_auth=fixture; Path=/")
        api.tokenLogin("demo")
        next()
        api.active = true
        answer("", 404)
        read(MediaRequest.Thumb("a", "7"))
        assertEquals("/a%20b/media/thumb/400/a/7", next().target)
        api.noDownload = true
        assertEquals(MediaSource.Missing, api.source(MediaRequest.Original("a", "7")))
        assertEquals(MediaSource.Missing, api.source(MediaRequest.Thumb("a", "7")))
        answer("", 401)
        read(MediaRequest.Avatar("a", 42))
        val avatar = next()
        assertEquals("/a%20b/media/avatar/a/42", avatar.target)
        assertEquals("viewer_auth=fixture", avatar.headers["Cookie"])
        assertEquals(1, ended.get())
    }

    @Test fun cancellationStopsTheCallAndOldClientsCannotStartWork() = runBlocking {
        val job = launch(start = CoroutineStart.UNDISPATCHED) { api.stats() }
        next()
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        api.stop()
        try {
            api.stats()
            fail("Old generation was allowed to run")
        } catch (_: CancellationException) {
            assertEquals(1, server.requestCount)
        }
    }
}
