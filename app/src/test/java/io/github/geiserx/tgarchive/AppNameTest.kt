package io.github.geiserx.tgarchive

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The name a reader sees, in every language. The server keeps its own name, Telegram-Archive. */
class AppNameTest {
    @Test fun everyLanguageSaysArchiveTg() {
        val name = Regex("<string name=\"app_name\"[^>]*>([^<]*)</string>")
        for (folder in listOf("values", "values-es")) {
            val text = File("src/main/res/$folder/strings.xml").readText()
            name.find(text)?.let { assertEquals(folder, "Archive TG", it.groupValues[1]) }
            assertFalse("$folder still uses the old name", "TG Archive" in text)
        }
        assertEquals("Archive TG", name.find(File("src/main/res/values/strings.xml").readText())?.groupValues?.get(1))
    }
}
