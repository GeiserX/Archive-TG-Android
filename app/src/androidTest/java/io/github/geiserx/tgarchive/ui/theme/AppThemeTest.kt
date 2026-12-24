package io.github.geiserx.tgarchive.ui.theme

import android.app.Instrumentation
import android.content.Context
import android.content.res.Configuration
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.geiserx.tgarchive.MainActivity
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.TGArchiveApp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The app's own light or dark setting, on the real activity. */
@RunWith(AndroidJUnit4::class)
class AppThemeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app: Context = instrumentation.targetContext.applicationContext

    private fun select(mode: ThemeMode) = instrumentation.runOnMainSync { AppTheme.select(app, mode) }

    @Before @After fun followTheSystem() = select(ThemeMode.SYSTEM)

    private data class Look(val night: Boolean, val darkIcons: Boolean, val darkButtons: Boolean, val window: Int)

    /** Waits for the look, because the system recreates the activity in its own time. */
    private fun ActivityScenario<MainActivity>.waitFor(night: Boolean): Look {
        var look: Look? = null
        for (i in 1..50) {
            instrumentation.waitForIdleSync()
            onActivity { activity ->
                val mode = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                look = Look(
                    night = mode == Configuration.UI_MODE_NIGHT_YES,
                    darkIcons = bars.isAppearanceLightStatusBars,
                    darkButtons = bars.isAppearanceLightNavigationBars,
                    window = activity.getColor(R.color.window_background),
                )
            }
            if (look?.night == night) break
            Thread.sleep(100)
        }
        return checkNotNull(look)
    }

    @Test fun aChoiceAppliesAtOnceToTheWindowAndTheSystemBars() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            select(ThemeMode.DARK)
            val dark = scenario.waitFor(night = true)
            assertTrue("dark", dark.night)
            assertEquals("light icons on dark", false, dark.darkIcons)
            assertEquals("light navigation buttons on dark", false, dark.darkButtons)
            select(ThemeMode.LIGHT)
            val light = scenario.waitFor(night = false)
            assertEquals("light", false, light.night)
            assertEquals("dark icons on light", true, light.darkIcons)
            assertEquals("dark navigation buttons on light", true, light.darkButtons)
            assertTrue("the window behind Compose changes too", light.window != dark.window)
        }
    }

    @Test fun theStoredChoiceIsThereBeforeAnActivityStarts() {
        for ((mode, night) in listOf(ThemeMode.DARK to true, ThemeMode.LIGHT to false)) {
            // As a new process finds it: the choice is on the device and nothing has applied it.
            select(ThemeMode.SYSTEM)
            app.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit(commit = true) { putString("theme", mode.name) }
            assertEquals(mode, AppTheme.current(app))
            // Only the application's own start may do it, before any activity.
            val started = Instrumentation.newApplication(TGArchiveApp::class.java, app)
            instrumentation.runOnMainSync { instrumentation.callApplicationOnCreate(started) }
            ActivityScenario.launch(MainActivity::class.java).use { assertEquals("$mode", night, it.waitFor(night).night) }
        }
    }
}
