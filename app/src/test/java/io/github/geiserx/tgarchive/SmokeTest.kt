package io.github.geiserx.tgarchive

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SmokeTest {
    @Test
    fun appNameIsTGArchive() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertEquals("TG Archive", context.getString(R.string.app_name))
    }
}
