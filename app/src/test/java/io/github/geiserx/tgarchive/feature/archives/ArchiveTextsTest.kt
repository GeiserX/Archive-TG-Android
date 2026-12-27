package io.github.geiserx.tgarchive.feature.archives

import io.github.geiserx.tgarchive.session.Role
import io.github.geiserx.tgarchive.session.SavedArchive
import org.junit.Assert.assertEquals
import org.junit.Test

/** No two rows read the same, and each says only as much as it needs. */
class ArchiveTextsTest {
    private fun archive(id: String, base: String, name: String? = "reader", role: Role = Role.VIEWER, added: Long = 0) =
        SavedArchive(id, base, name, role, added)

    private fun texts(vararg archives: SavedArchive): List<String> {
        val plain = archives.associate { it.id to ArchiveText(it.host, it.username.orEmpty()) }
        return toldApart(archives.toList(), plain, { "day ${it / 100}" }, { "time ${it % 100}" }).values.map { it.full }
    }

    @Test fun differentRowsStayShort() = assertEquals(
        listOf("one.example, reader", "two.example:8443, reader", "one.example, other"),
        texts(archive("1", "https://one.example/a"), archive("2", "https://two.example:8443"), archive("3", "https://one.example/b", "other")),
    )

    @Test fun r17ThePathTellsTwoArchivesOnOneHostApart() = assertEquals(
        listOf("one.example/a, reader", "one.example/b, reader"),
        texts(archive("1", "https://one.example/a"), archive("2", "https://one.example/b")),
    )

    @Test fun oneAtTheRootAndOneUnderAPath() = assertEquals(
        listOf("one.example, reader", "one.example/b, reader"),
        texts(archive("1", "https://one.example"), archive("2", "https://one.example/b")),
    )

    @Test fun thenTheDayThenTheTimeThenANumber() {
        val base = "https://one.example/a"
        assertEquals(listOf("one.example, Photos · day 1", "one.example, Photos · day 2"),
            texts(archive("1", base, "Photos", added = 101), archive("2", base, "Photos", added = 201)))
        assertEquals(listOf("one.example, Photos · time 1", "one.example, Photos · time 2"),
            texts(archive("1", base, "Photos", added = 101), archive("2", base, "Photos", added = 102)))
        assertEquals(listOf("one.example, Photos · 1", "one.example, Photos · 2"),
            texts(archive("1", base, "Photos", added = 101), archive("2", base, "Photos", added = 101)))
    }

    @Test fun theShortNameIsTheLabelOrTheAccountElseTheHost() {
        fun names(vararg archives: SavedArchive) = shortNames(archives.toList()).values.toList()
        val link = archive("1", "https://one.example", "token:Photos", Role.TOKEN)
        val open = archive("2", "https://two.example", null, Role.ANONYMOUS)
        assertEquals(listOf("Photos", "two.example", "reader"), names(link, open, archive("3", "https://three.example")))
        assertEquals("the host too when two are equal", listOf("reader, one.example", "reader, two.example"),
            names(archive("1", "https://one.example"), archive("2", "https://two.example")))
    }
}
