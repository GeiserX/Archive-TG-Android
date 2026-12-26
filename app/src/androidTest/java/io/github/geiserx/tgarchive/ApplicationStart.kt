package io.github.geiserx.tgarchive

import android.app.Instrumentation
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking

/**
 * Runs what the application does when a process starts, on a second application object. Its work ends before this
 * returns: it would otherwise watch the session for ever, and empty the folder of shared files under a later test.
 */
internal fun startAsANewProcess() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val started = Instrumentation.newApplication(TGArchiveApp::class.java, instrumentation.targetContext.applicationContext) as TGArchiveApp
    instrumentation.runOnMainSync { instrumentation.callApplicationOnCreate(started) }
    runBlocking { started.container.appScope.coroutineContext.job.cancelAndJoin() }
}
