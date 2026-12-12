package io.github.geiserx.tgarchive.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaFileNamesTest {
    @Test fun safeNamesKeepOnlyTheLastSegment() {
        assertEquals("passwd", MediaFileNames.safeName("../../etc/passwd"))
        assertEquals("evil.exe", MediaFileNames.safeName("..\\..\\evil.exe"))
        assertEquals("report.pdf", MediaFileNames.safeName("dir/report.pdf/"))
    }

    @Test fun safeNamesDropLeadingDotsControlsAndBidiOverrides() {
        assertEquals("hidden", MediaFileNames.safeName("...hidden"))
        assertEquals("ab.txt", MediaFileNames.safeName("a\u0000b\n.txt"))
        assertEquals("C_ drive", MediaFileNames.safeName("C: drive"))
        assertEquals("photogpj.exe", MediaFileNames.safeName("photo‮gpj.exe"))
        assertEquals("👨‍👩.png", MediaFileNames.safeName("👨‍👩.png"))
    }

    @Test fun nothingLeftMeansNoName() {
        assertNull(MediaFileNames.safeName(null))
        assertNull(MediaFileNames.safeName(""))
        assertNull(MediaFileNames.safeName("..."))
        assertNull(MediaFileNames.safeName("/"))
        assertNull(MediaFileNames.safeName(" . "))
    }

    @Test fun longNamesStopAtTwoHundredWithoutSplittingAPair() {
        assertEquals(200, MediaFileNames.safeName("a".repeat(500))!!.length)
        val name = MediaFileNames.safeName("a".repeat(199) + "😀😀")!!
        assertEquals(199, name.length)
    }

    @Test fun longMultibyteNamesFitTheByteBudgetAndKeepTheirExtension() {
        val accented = MediaFileNames.safeName("é".repeat(300) + ".pdf")!!
        assertTrue(accented.toByteArray(Charsets.UTF_8).size <= MediaFileNames.MAX_BYTES)
        assertTrue(accented.endsWith(".pdf"))
        assertEquals(98, accented.removeSuffix(".pdf").length)
        val emoji = MediaFileNames.safeName("😀".repeat(100))!!
        assertTrue(emoji.toByteArray(Charsets.UTF_8).size <= MediaFileNames.MAX_BYTES)
        assertEquals(String(emoji.toByteArray(Charsets.UTF_8), Charsets.UTF_8), emoji)
        // A long "extension" is part of the name, not kept whole.
        val dotted = MediaFileNames.safeName("a." + "b".repeat(300))!!
        assertEquals(MediaFileNames.MAX_BYTES, dotted.length)
    }

    @Test fun stagedNamesFallBackToTheKeyThenAGenericName() {
        assertEquals("plan.png", MediaFileNames.stagedName(media(fileName = "1543569123_plan.png")))
        assertEquals("7_voice", MediaFileNames.stagedName(media(fileName = "../")))
        assertEquals("file", MediaFileNames.stagedName(media(id = "..", fileName = null)))
    }

    @Test fun displayNamesDropTheNumericPrefixOnly() {
        assertEquals("plan.png", MediaFileNames.displayName("1543569123_plan.png"))
        assertEquals("v2_plan.png", MediaFileNames.displayName("v2_plan.png"))
        assertEquals("123_", MediaFileNames.displayName("123_"))
        assertEquals("_x", MediaFileNames.displayName("_x"))
        assertNull(MediaFileNames.displayName(" "))
    }

    @Test fun directoriesAreGeneratedNotCopied() {
        val directory = MediaFileNames.directory("../chat")
        assertEquals(24, directory.length)
        assertTrue(directory.all { it in '0'..'9' || it in 'a'..'f' })
        assertEquals(directory, MediaFileNames.directory("../chat"))
    }

    @Test fun mimeTypesPreferTheArchiveThenTheExtension() {
        val table = mapOf("pdf" to "application/pdf", "bad" to "not a type")
        assertEquals("image/png", MediaFileNames.mimeType(media(mimeType = " IMAGE/PNG "), table::get))
        assertEquals("application/pdf", MediaFileNames.mimeType(media(mimeType = "nonsense", fileName = "1_a.PDF"), table::get))
        assertEquals(MediaFileNames.GENERIC_MIME, MediaFileNames.mimeType(media(fileName = "x.bad"), table::get))
        // The extension comes from the cleaned staged name, as the file itself is named.
        assertEquals("application/pdf", MediaFileNames.mimeType(media(fileName = "report.pdf "), table::get))
        assertEquals(MediaFileNames.GENERIC_MIME, MediaFileNames.mimeType(media(fileName = "noext"), table::get))
        assertEquals(MediaFileNames.GENERIC_MIME, MediaFileNames.mimeType(media(), table::get))
    }
}
