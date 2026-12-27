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
        val link = archive("1", "https://one.example", "token:Photos", Role.TOKEN)
        val open = archive("2", "https://two.example", null, Role.ANONYMOUS)
        assertEquals(listOf("Photos", "two.example", "reader"), names(link, open, archive("3", "https://three.example")))
        assertEquals("the host too when two are equal", listOf("reader, one.example", "reader, two.example"),
            names(archive("1", "https://one.example"), archive("2", "https://two.example")))
    }

    private fun shorts(vararg archives: SavedArchive) =
        shortNames(archives.toList(), { "day ${it / 100}" }, { "time ${it % 100}" }).values.toList()
    private fun names(vararg archives: SavedArchive) = shorts(*archives).map { it.name + it.apart }

    @Test fun r17TheShortNameSaysThePathOnOneHost() {
        assertEquals(listOf(ShortName("family", ", /amber"), ShortName("family", ", /blue")),
            shorts(archive("1", "http://one.example:8920/amber", "family"), archive("2", "http://one.example:8920/blue", "family")))
        assertEquals("at the root", listOf("family, /", "family, /blue"),
            names(archive("1", "https://one.example", "family"), archive("2", "https://one.example/blue", "family")))
        assertEquals("without an account", listOf(ShortName("one.example", "/amber"), ShortName("one.example", "/blue")),
            shorts(archive("1", "https://one.example/amber", null, Role.ANONYMOUS), archive("2", "https://one.example/blue", null, Role.ANONYMOUS)))
    }

    @Test fun r17TheShortNameSaysThePortOnOneHost() {
        assertEquals(listOf(ShortName("family", ", :443"), ShortName("family", ", :8443")),
            shorts(archive("1", "https://one.example", "family"), archive("2", "https://one.example:8443", "family")))
        assertEquals("without an account", listOf(ShortName("one.example", ":8920"), ShortName("one.example", ":8921")),
            shorts(archive("1", "http://one.example:8920", null, Role.ANONYMOUS), archive("2", "http://one.example:8921", null, Role.ANONYMOUS)))
    }

    @Test fun noTwoShortNamesAreEqualWhateverTheArchivesShare() {
        val bases = listOf("one.example:81/a", "one.example:81/b", "one.example:82/a", "one.example:82/b", "two.example:81/a", "two.example:81/b", "[::1]:81")
        for (name in listOf("family", null)) {
            val rows = (bases + bases).mapIndexed { index, base ->
                archive("$index", "http://$base", name, if (name == null) Role.ANONYMOUS else Role.VIEWER, added = if (index < 3) 0 else index * 50L)
            }
            for (size in 1..rows.size) {
                val names = names(*rows.take(size).toTypedArray())
                assertEquals("$names", size, names.toSet().size)
            }
        }
        assertEquals("one address twice", listOf("Photos, day 1", "Photos, day 2"),
            names(archive("1", "https://one.example/a", "token:Photos", Role.TOKEN, 101), archive("2", "https://one.example/a", "token:Photos", Role.TOKEN, 201)))
    }
}
