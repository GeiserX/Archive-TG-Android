package io.github.geiserx.tgarchive.session

import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import org.junit.Assert.*
import org.junit.Test

class ServerAddressTest {
    @Test fun stripsUserInfoQueryAndFragmentButPreservesPrefixAndRawToken() {
        val input = " Example@archive.example:8383/a%20b///?token=ignored#x=4&token=A+b%2F=c&token= "
        val server = ServerAddress.parse(input)
        assertEquals("https://archive.example:8383/a%20b", server.base)
        assertEquals("A+b%2F=c", ShareLink.token(input, server))
        assertEquals("a+b", ShareLink.token(" a+b ", server))
        assertNull(ShareLink.fragment("example?token=ignored"))
        assertNull(ShareLink.fragment("example#Token=a&token="))
        assertEquals(ApiError.DifferentServer, assertThrows(ArchiveException::class.java) {
            ShareLink.token("https://archive.example:8383/other#token=x", server)
        }.error)
        assertThrows(ArchiveException::class.java) { ShareLink.token("https://archive.example?token=x", server) }
    }

    @Test fun requiresAnExplicitLocalDestinationForHttp() {
        assertTrue(ServerAddress.parse("http://archive.local").isLocal)
        assertTrue(ServerAddress.parse("http://localhost:8080/archive").isLocal)
        assertFalse(ServerAddress.parse("archive.example").isLocal)
        assertEquals(ApiError.HttpsRequired, assertThrows(ArchiveException::class.java) {
            ServerAddress.parse("http://archive.example")
        }.error)
        for (bad in listOf("", "https:///oops", "https://", "a b", "file://example", "example:99999")) {
            assertThrows(ArchiveException::class.java) { ServerAddress.parse(bad) }
        }
    }

    @Test fun theNameShowsAPortOnlyWhenItIsNotTheUsualOne() {
        for ((input, name) in listOf(
            "archive.example" to "archive.example",
            "https://archive.example:443/a" to "archive.example",
            "archive.example:8443/a" to "archive.example:8443",
            "http://nas.local:80" to "nas.local",
            "http://[::1]:8080/a" to "[::1]:8080",
        )) assertEquals(name, ServerAddress.parse(input).name)
    }
}
