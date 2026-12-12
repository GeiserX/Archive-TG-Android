package io.github.geiserx.tgarchive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppVersionTest {
    @Test
    fun codeFollowsTheMajorMinorPatchScheme() {
        assertEquals(100, AppVersion.codeFor("0.1.0"))
        assertEquals(10203, AppVersion.codeFor("1.2.3"))
        assertEquals(129999, AppVersion.codeFor("12.99.99"))
    }

    @Test
    fun malformedNamesHaveNoCode() {
        listOf("1.2", "1.2.3.4", "1.2.x", "01.2.3", "1.100.0", "1.2.100", "", "1..3", "-1.2.3", "429497.0.0")
            .forEach { assertNull(it, AppVersion.codeFor(it)) }
    }

    /** gradle.properties holds both values; this fails when someone bumps one and not the other. */
    @Test
    fun buildConfigVersionCodeMatchesVersionName() {
        assertEquals(AppVersion.codeFor(BuildConfig.VERSION_NAME), BuildConfig.VERSION_CODE)
    }
}
