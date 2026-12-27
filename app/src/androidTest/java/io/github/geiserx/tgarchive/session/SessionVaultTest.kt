package io.github.geiserx.tgarchive.session

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

/** The records on a real disk under real keys. */
class SessionVaultTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(app.noBackupFilesDir, UUID.randomUUID().toString()).apply { mkdirs() }
    private val alias = "test-${UUID.randomUUID()}"
    private val context = object : ContextWrapper(app) {
        override fun getNoBackupFilesDir() = dir
    }
    private val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    @After fun clean() {
        dir.deleteRecursively()
        for (name in keys.aliases().toList().filter { it.startsWith(alias) }) keys.deleteEntry(name)
    }

    private fun vault() = AndroidSessionVault(context, alias)
    private fun file(id: String) = File(dir, "archive-login-$id")
    private fun record(cookie: String = "fixture-only-cookie") =
        StoredSession("https://archive.example", "reader", "VIEWER", true, cookie, null, true, "/")

    @Test fun r1ACorruptRecordIsRejectedAndCostsNoOther() = runBlocking {
        val vault = vault()
        vault.remember(Hints("https://archive.example", "reader"))
        vault.save("one", record())
        vault.save("two", record("another-cookie"))
        val reopened = vault()
        assertEquals("fixture-only-cookie", reopened.load("one")?.value)
        assertEquals(setOf("one", "two"), reopened.ids())
        val file = file("one")
        val bytes = file.readBytes()
        assertFalse("fixture-only-cookie" in bytes.decodeToString() || "archive.example" in bytes.decodeToString())
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        file.writeBytes(bytes)
        assertNull(reopened.load("one"))
        assertFalse(file.exists())
        assertEquals("another-cookie", reopened.load("two")?.value)
        assertEquals("reader", reopened.hints().username)
        assertTrue("$alias-two" in keys.aliases().toList())
        reopened.clear("two")
        assertFalse("its key goes with it", "$alias-two" in keys.aliases().toList())
        assertNull(reopened.load("two"))
        assertTrue(reopened.ids().isEmpty())
    }

    @Test fun r1ARecordUnderAnotherNameIsNotThatLogin() = runBlocking {
        val vault = vault()
        vault.save("one", record())
        vault.save("two", record("another-cookie"))
        file("one").copyTo(file("two"), overwrite = true)
        assertNull("each has its own key and its own name in the seal", vault.load("two"))
    }

    @Test fun r10ARecordTheSystemWillNotDeleteIsErasedByItsKeyAndTheOthersStay() = runBlocking {
        val stuck = AndroidSessionVault(context, alias, deleteRecord = {})
        stuck.save("one", record())
        stuck.save("two", record("another-cookie"))
        stuck.remember(Hints("https://archive.example", "reader"))
        stuck.clear("one")
        assertTrue("the file itself stays", file("one").exists())
        // A relaunch cannot decrypt it, so no login comes back.
        val later = vault()
        assertNull(later.load("one"))
        assertEquals("another-cookie", later.load("two")?.value)
        assertEquals("reader", later.hints().username)
    }

    /** Writes a record the way version 0.2.0 did: one key for the login and the hints, and the file name in the seal. */
    private fun writeOld(name: String, json: String) {
        val key = keys.getKey(alias, null) as SecretKey
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
        cipher.updateAAD(name.encodeToByteArray())
        val sealed = cipher.doFinal(json.encodeToByteArray())
        File(dir, name).writeBytes(cipher.iv + sealed)
    }

    private val written = """{"base":"https://archive.example","username":"reader","role":"VIEWER","noDownload":false,""" +
        """"value":"old-cookie","expiresAt":null,"secure":true,"path":"/"}"""

    @Test fun r2TheRecordOfTheVersionBeforeIsReadAndThenDeleted() = runBlocking {
        val vault = vault()
        vault.remember(Hints("https://archive.example", "reader"))
        writeOld("archive-session", written)
        assertEquals("old-cookie", vault.old()?.value)
        vault.save(FIRST_LOGIN, checkNotNull(vault.old()))
        vault.clearOld()
        val later = vault()
        assertNull(later.old())
        assertEquals("old-cookie", later.load(FIRST_LOGIN)?.value)
        assertEquals("reader", later.hints().username)
    }

    @Test fun r2AnOldRecordThatCannotBeDeletedIsErasedAndTheHintsStay() = runBlocking {
        val stuck = AndroidSessionVault(context, alias, deleteRecord = {})
        stuck.remember(Hints("https://archive.example", "reader"))
        writeOld("archive-session", written)
        stuck.save(FIRST_LOGIN, checkNotNull(stuck.old()))
        stuck.clearOld()
        val later = vault()
        assertNull("no launch can read it", later.old())
        assertEquals("old-cookie", later.load(FIRST_LOGIN)?.value)
        assertEquals("reader", later.hints().username)
    }

    @Test fun r1TheListKeepsItsOrderAndAListThatCannotBeOpenedIsNotAnEmptyOne() = runBlocking {
        val vault = vault()
        assertNull("nothing was written yet", vault.list())
        vault.keep(SavedList(listOf("two", "one"), "one", "opening", setOf("gone"), imported = true))
        val list = checkNotNull(vault().list())
        assertEquals(listOf("two", "one"), list.ids)
        assertEquals("one", list.open)
        assertEquals("opening", list.opening)
        assertEquals(setOf("gone"), list.ended)
        assertTrue(list.imported)
        // A folder in its place cannot be opened as a file, as with storage that is not there now.
        val file = File(dir, "archive-list")
        assertTrue(file.delete() && file.mkdirs())
        try {
            vault().list()
            fail("it must not look like a device without archives")
        } catch (e: ArchiveException) {
            assertEquals(ApiError.Storage, e.error)
        }
    }

    /** A list that nothing can read any more, while the login "gone" is signed out and its record is still there. */
    private fun aLaunchAfter(damage: () -> Unit) = runBlocking {
        val before = vault()
        before.save("kept", record())
        before.save("gone", record("another-cookie"))
        before.keep(SavedList(listOf("kept"), "kept", "opening", setOf("gone"), imported = true))
        before.mark("gone")
        damage()
        repeat(2) { assertSame("it is not taken for one that never was", SavedList.LOST, vault().list()) }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val store = SessionStore(vault(), scope, { error("no demo") }, { _, _ -> }, null)
            store.restore()
            assertEquals("nothing opens by itself", Phase.Choose, store.phase.value)
            assertEquals(listOf("kept"), store.archives.value.map { it.id })
        } finally {
            scope.cancel()
        }
        val after = vault()
        assertEquals(setOf("kept"), after.ids())
        assertTrue(after.marked().isEmpty())
        assertEquals(listOf("kept"), after.list()?.ids)
        assertEquals("fixture-only-cookie", after.load("kept")?.value)
    }

    @Test fun r1AListWithBadBytesBringsNoSignedOutLoginBack() = aLaunchAfter {
        val file = File(dir, "archive-list")
        val bytes = file.readBytes()
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        file.writeBytes(bytes)
    }

    @Test fun r1AListWhoseKeyIsLostBringsNoSignedOutLoginBack() = aLaunchAfter { keys.deleteEntry("$alias-list") }
}
