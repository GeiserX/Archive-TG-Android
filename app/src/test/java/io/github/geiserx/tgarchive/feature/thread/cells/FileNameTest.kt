package io.github.geiserx.tgarchive.feature.thread.cells

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FileNameTest {
    @Test fun onlyAShortEndingAfterANameIsOne() {
        assertEquals(".pdf", fileEnding("cabin-trip-budget.pdf"))
        assertEquals(".gz", fileEnding("backup.tar.gz"))
        for (name in listOf("README", ".gitignore", "ends with a dot.", "Mr. Smith and the others", "a.verylongword")) {
            assertNull(name, fileEnding(name))
        }
    }
}
