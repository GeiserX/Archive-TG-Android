package io.github.geiserx.tgarchive.ui.navigation

import io.github.geiserx.tgarchive.api.ArchiveRepository
import io.github.geiserx.tgarchive.session.Role
import io.github.geiserx.tgarchive.session.Session
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LoginKeyTest {
    private val repository = Proxy.newProxyInstance(
        ArchiveRepository::class.java.classLoader,
        arrayOf(ArchiveRepository::class.java),
    ) { _, method, _ -> error("not used: ${method.name}") } as ArchiveRepository

    private fun session(generation: Long, user: String = "reader", isDemo: Boolean = false) =
        Session(generation, repository, "archive.example", user, Role.VIEWER, false, isDemo)

    private var counter = 0
    private val newKey = { "key${++counter}" }

    @Test
    fun theFirstLoginGetsANewKey() {
        assertEquals("key1", LoginKey.next(null, session(1), "p1", newKey).key)
    }

    @Test
    fun rotationKeepsTheKey() {
        val first = LoginKey.next(null, session(2), "p1", newKey)
        assertEquals(first.key, LoginKey.next(first, session(2), "p1", newKey).key)
    }

    @Test
    fun verificationFillsInTheUsernameWithoutResettingSavedScreens() {
        val restored = session(2).copy(username = null)
        val first = LoginKey.next(null, restored, "p1", newKey)
        val verified = LoginKey.next(first, session(2), "p1", newKey)
        assertEquals(first.key, verified.key)
        assertNotEquals(first.who, verified.who)
        assertEquals(first.key, LoginKey.next(verified, session(2), "p1", newKey).key)
        assertEquals(first.key, LoginKey.next(verified, session(1), "p2", newKey).key)
    }

    @Test
    fun aSecondLoginOfTheSameUserInTheSameProcessGetsANewKey() {
        val first = LoginKey.next(null, session(1), "p1", newKey)
        assertNotEquals(first.key, LoginKey.next(first, session(2), "p1", newKey).key)
    }

    @Test
    fun aLoginAfterTheDemoKeepsItsKeyThroughProcessDeath() {
        val demo = LoginKey.next(null, session(1, user = "", isDemo = true), "p1", newKey)
        val login = LoginKey.next(demo, session(2), "p1", newKey)
        assertNotEquals(demo.key, login.key)
        // A new process restores the same login, now numbered 1.
        val restored = LoginKey.next(login, session(1), "p2", newKey)
        assertEquals(login.key, restored.key)
        // And the record now belongs to the new process: rotation there keeps it too.
        assertEquals(login.key, LoginKey.next(restored, session(1), "p2", newKey).key)
    }

    @Test
    fun anotherUserAfterProcessDeathGetsANewKey() {
        val login = LoginKey.next(null, session(2), "p1", newKey)
        assertNotEquals(login.key, LoginKey.next(login, session(1, user = "other"), "p2", newKey).key)
    }

    @Test
    fun aTaskFromBeforeTheHostShowedItsPortNeverOpensAnotherServer() {
        fun restored(saved: String, now: String): Boolean {
            val old = LoginKey.next(null, session(2).copy(host = saved), "p1", newKey)
            return LoginKey.next(old, session(1).copy(host = now), "p2", newKey).key == old.key
        }
        // 0.1.4 saved the bare host.
        assertEquals("only the brackets are new", true, restored("2001:db8::1", "[2001:db8::1]"))
        assertEquals("the old record names no port", false, restored("archive.example", "archive.example:8443"))
        assertEquals("the old record names no port", false, restored("2001:db8::1", "[2001:db8::1]:8443"))
        assertEquals(true, restored("[2001:db8::1]:8443", "[2001:db8::1]:8443"))
        assertEquals(false, restored("[2001:db8::1]:8443", "[2001:db8::1]:8444"))
    }

    @Test
    fun theRecordSavesAndRestores() {
        val record = LoginKey("p1", 7L, "who", "key")
        val saved = with(LoginKey.saver) {
            androidx.compose.runtime.saveable.SaverScope { true }.save(record)
        }
        assertEquals(record, LoginKey.saver.restore(saved!!))
    }
}
