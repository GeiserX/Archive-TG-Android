package io.github.geiserx.tgarchive.session

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.Headers
import okhttp3.Headers.Companion.headersOf

/**
 * An archive server with its sessions. [server] can carry more than one of them, each under its own path prefix; what
 * no archive of a server owns answers 404 and is kept in the server's own list of requests.
 */
internal class FakeArchive(private val prefix: String = "/archive", server: FakeServer? = null) : AutoCloseable {
    class FakeServer : AutoCloseable {
        val web = MockWebServer()
        val archives = CopyOnWriteArrayList<FakeArchive>()
        init {
            web.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    archives.firstOrNull { request.url.encodedPath.startsWith("${it.prefix}/") }?.answer(request) ?: MockResponse(404)
            }
            web.start()
        }
        override fun close() = web.close()
    }

    class Request(val path: String, val cookie: String?, val body: String)

    private val own = server == null
    val host = server ?: FakeServer()
    val base: String = host.web.url(prefix).toString()
    val address = ServerAddress.parse(base)

    /** The live sessions: cookie to the name of the account, or "token:label". */
    val sessions = ConcurrentHashMap<String, String>()
    val requests = CopyOnWriteArrayList<Request>()
    /** The name the server gives a login. It can write it in its own way. */
    @Volatile var naming: (String) -> String? = { it }
    @Volatile var open = false
    @Volatile var noDownload = false
    /** The title of its one chat, if it has one. */
    @Volatile var chat: String? = null
    /** Answers instead of the archive when it returns something. */
    @Volatile var instead: (Request) -> MockResponse? = { null }
    private val made = AtomicInteger()

    init { host.archives += this }

    fun paths() = requests.map { it.path }
    fun logouts() = requests.filter { it.path == "/api/logout" }.map { it.cookie }

    private fun cookie(value: String): Headers = headersOf("Set-Cookie", "viewer_auth=$value; HttpOnly; Path=/")

    /** An answer that also gives the login another cookie. */
    fun rotated(from: String, to: String, body: String = "{}"): MockResponse {
        sessions[to] = sessions.remove(from) ?: "reader"
        return MockResponse(200, cookie(to), body)
    }

    private fun answer(sent: RecordedRequest): MockResponse {
        val cookie = sent.headers["Cookie"]?.substringAfter("viewer_auth=", "")?.substringBefore(';')?.ifEmpty { null }
        val request = Request(sent.url.encodedPath.removePrefix(prefix), cookie, sent.body?.utf8().orEmpty())
        requests += request
        instead(request)?.let { return it }
        val who = cookie?.let { sessions[it] }
        val role = if (who?.startsWith("token:") == true) "token" else "viewer"
        val name = who?.let(naming)?.let { ""","username":"$it"""" }.orEmpty()
        return when (request.path) {
            "/api/auth/check" -> json(
                if (open) """{"auth_required":false,"authenticated":false,"no_download":$noDownload}"""
                else """{"auth_required":true,"authenticated":${who != null},"role":"$role","no_download":$noDownload$name}""",
            )
            "/api/login" -> {
                val user = request.body.substringAfter(""""username":"""").substringBefore('"')
                if (""""password":"wrong"""" in request.body) MockResponse(401) else login(user)
            }
            "/auth/token" -> {
                val token = request.body.substringAfter(""""token":"""").substringBefore('"')
                if (token.startsWith("bad")) MockResponse(401) else login("token:Photos")
            }
            "/api/logout" -> {
                cookie?.let(sessions::remove)
                json("""{"success":true}""")
            }
            else -> if (!open && who == null) MockResponse(401) else json(when (request.path) {
                "/api/folders" -> """{"folders":[]}"""
                "/api/archived/count" -> """{"count":0}"""
                "/api/chats" -> """{"chats":[${chat?.let { """{"ref":"1","type":"private","title":"$it"}""" }.orEmpty()}],"total":${if (chat == null) 0 else 1},"has_more":false}"""
                "/api/chats/1" -> """{"ref":"1","type":"private","title":"$chat"}"""
                else -> "{}"
            })
        }
    }

    private fun login(user: String): MockResponse {
        val value = "$user-${made.incrementAndGet()}".filter { it.isLetterOrDigit() || it == '-' }
        sessions[value] = user
        val name = naming(user)?.let { ""","username":"$it"""" }.orEmpty()
        return MockResponse(200, cookie(value), """{"success":true,"role":"${if (user.startsWith("token:")) "token" else "viewer"}"$name}""")
    }

    override fun close() { if (own) host.close() }

    companion object {
        fun json(body: String, code: Int = 200) = MockResponse(code, headersOf(), body)
        /** Never answers. */
        fun silence(): MockResponse = MockResponse.Builder().onResponseStart(SocketEffect.Stall).build()
    }
}
