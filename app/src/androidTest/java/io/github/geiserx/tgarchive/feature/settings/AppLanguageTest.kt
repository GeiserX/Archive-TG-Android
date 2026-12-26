package io.github.geiserx.tgarchive.feature.settings

import android.app.Instrumentation
import android.app.LocaleManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import io.github.geiserx.tgarchive.MainActivity
import io.github.geiserx.tgarchive.TGArchiveApp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The app's language where Android keeps it, on the real activity. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 33)
class AppLanguageTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app: Context = instrumentation.targetContext.applicationContext
    private val languages = app.getSystemService(LocaleManager::class.java)
    private val mark = ComponentName(app, "androidx.appcompat.app.AppLocalesMetadataHolderService")

    /** AppCompat copies its own choice to the system once per process; this says whether it did. */
    private val copied = AppCompatDelegate::class.java.getDeclaredField("sIsFrameworkSyncChecked").apply { isAccessible = true }

    @Before @After fun followTheDevice() {
        languages.applicationLocales = LocaleList.getEmptyLocaleList()
    }

    @Test fun aLanguageChosenInAndroidBeforeTheFirstStartStays() {
        // As a first start finds it: AppCompat has copied nothing yet, and the system has a choice.
        app.packageManager.setComponentEnabledSetting(mark, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP)
        copied.setBoolean(null, false)
        languages.applicationLocales = LocaleList.forLanguageTags("es")
        val started = Instrumentation.newApplication(TGArchiveApp::class.java, app)
        instrumentation.runOnMainSync { instrumentation.callApplicationOnCreate(started) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            for (i in 1..50) if (copied.getBoolean(null)) break else Thread.sleep(100)
            assertTrue("AppCompat has looked", copied.getBoolean(null))
            instrumentation.waitForIdleSync()
            assertEquals("es", languages.applicationLocales.toLanguageTags())
            scenario.onActivity { assertEquals("es", it.resources.configuration.locales[0].language) }
        }
    }
}
