package io.github.geiserx.tgarchive.session

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.KeyStore
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SessionVaultTest {
    @Test fun encryptedRecordSurvivesReopenAndRejectsCorruptionWithoutLosingHints() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(app.noBackupFilesDir, UUID.randomUUID().toString()).apply { mkdirs() }
        val context = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir() = dir
        }
        try {
            val vault = AndroidSessionVault(context)
            val record = StoredSession("https://archive.example", "reader", "VIEWER", true,
                "fixture-only-cookie", null, true, "/")
            vault.remember(Hints(record.base, record.username))
            vault.save(record)
            val reopened = AndroidSessionVault(context)
            assertEquals(record.value, reopened.load()?.value)
            val file = File(dir, "archive-session")
            val bytes = file.readBytes()
            assertFalse(bytes.decodeToString().contains(checkNotNull(record.value)))
            bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
            file.writeBytes(bytes)
            assertNull(reopened.load())
            assertFalse(file.exists())
            assertEquals("reader", reopened.hints().username)
            reopened.save(record)
            reopened.clear()
            assertNull(reopened.load())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun aRecordTheSystemWillNotDeleteIsErasedByItsKey() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(app.noBackupFilesDir, UUID.randomUUID().toString()).apply { mkdirs() }
        val context = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir() = dir
        }
        val alias = "test-${UUID.randomUUID()}"
        try {
            val stuck = AndroidSessionVault(context, alias, deleteRecord = {})
            stuck.save(StoredSession("https://archive.example", "reader", "VIEWER", true,
                "fixture-only-cookie", null, true, "/"))
            stuck.clear()
            assertTrue("the file itself stays", File(dir, "archive-session").exists())
            // A relaunch cannot decrypt it, so no login comes back.
            assertNull(AndroidSessionVault(context, alias).load())
        } finally {
            dir.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)
        }
    }
}
