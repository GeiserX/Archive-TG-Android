package io.github.geiserx.tgarchive.session

import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.api.HttpArchiveApi
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.media.FakeEngine
import io.github.geiserx.tgarchive.media.MediaCleanup
import io.github.geiserx.tgarchive.media.MediaFiles
import io.github.geiserx.tgarchive.media.MediaRepository
import io.github.geiserx.tgarchive.media.PagePlayers
import io.github.geiserx.tgarchive.media.SharedPlayback
import io.github.geiserx.tgarchive.media.target
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import mockwebserver3.MockResponse
import okhttp3.Cookie
import okhttp3.Headers.Companion.headersOf
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Several saved logins, one open. Each test names the rule of the shared design (R1 to R17) that it holds. */
class SavedArchivesTest {
    @get:Rule val folder = TemporaryFolder()

    private val a = FakeArchive()
    private val b = FakeArchive()
    private val device = MemoryVault()
    private val cleaned = CopyOnWriteArrayList<Pair<Long, Boolean>>()
    private var demo: () -> io.github.geiserx.tgarchive.api.ArchiveRepository = { error("no demo") }

    @After fun close() { a.close(); b.close() }

    private fun CoroutineScope.store(
        vault: MemoryVault = device, cache: File? = null, now: () -> Long = System::currentTimeMillis,
        deleteFolder: (File) -> Boolean = File::deleteRecursively,
        cleanup: suspend (Long, Boolean) -> Unit = { generation, ending -> cleaned += generation to ending },
    ) = SessionStore(vault, this, { demo() }, cleanup, cache, now = now, elapsed = { 5_000 }, deleteFolder = deleteFolder)

    private val SessionStore.open get() = (phase.value as Phase.Ready).session
    private val SessionStore.api get() = open.repository as HttpArchiveApi
    private val SessionStore.form get() = adding.value?.form as Phase.SignIn

    /** Adds an archive the way the screens do, and returns its id. */
    private suspend fun SessionStore.sign(archive: FakeArchive, user: String = "reader"): String {
        add()
        connect(archive.base)
        signIn(user, "p")
        return checkNotNull(open.login)
    }

    private suspend fun SessionStore.link(archive: FakeArchive, token: String): String {
        add()
        connect("${archive.base}/#token=$token")
        signInWithToken(token)
        return checkNotNull(open.login)
    }

    /** Waits for the check that follows an opening. */
    private suspend fun SessionStore.checked() = withTimeout(5_000) { phase.first { it is Phase.Ready && !it.session.noDownload } }

    private suspend fun fails(expected: ApiError, action: suspend () -> Unit) {
        try {
            action()
            fail("Expected $expected")
        } catch (e: ArchiveException) {
            assertEquals(expected, e.error)
        }
    }

    private suspend fun eventually(what: String, done: () -> Boolean) {
        assertNotNull(what, withTimeoutOrNull(5_000) { while (!done()) delay(5); true })
    }

    private fun old(archive: FakeArchive, cookie: String = "old", expiry: Long? = Long.MAX_VALUE): StoredSession {
        archive.sessions[cookie] = "reader"
        return StoredSession(archive.base, "reader", "VIEWER", false, cookie, expiry, false, "/")
    }

    // R1

    @Test fun r1OneRecordThatCannotBeReadCostsNoOther() = runBlocking {
        val first = store()
        first.restore()
        val broken = first.sign(a)
        val fine = first.sign(b)
        device.failLoad = true
        device.only = setOf(broken)
        val store = store(MemoryVault(device.disk()).also { it.failLoad = true; it.only = setOf(broken) })
        store.restore()
        assertEquals(fine, store.checked().let { store.open.login })
        assertEquals(listOf(broken, fine), store.archives.value.map { it.id })
        assertFalse("its row says nothing it cannot know", store.archives.value.first().readable)
        store.open(broken)
        assertEquals("the open one stays", fine, store.open.login)
        assertEquals(ApiError.Storage, store.connectionProblem.value)
        assertTrue(a.logouts().isEmpty() && b.logouts().isEmpty())
    }

    @Test fun r1AListThatCannotBeReadIsNotAnEmptyOne() = runBlocking {
        store().run { restore(); sign(a) }
        val vault = MemoryVault(device.disk()).also { it.failList = true }
        val store = store(vault)
        store.restore()
        assertEquals(Phase.Connect, store.phase.value)
        assertEquals(ApiError.Storage, store.connectionProblem.value)
        assertEquals("nothing is written over it", device.list?.ids, vault.list?.ids)
        // Storage reads again before the reader adds another one.
        vault.failList = false
        store.connect(b.base)
        store.signIn("reader", "p")
        assertEquals(2, vault.list?.ids?.size)
        assertEquals(setOf(a.address.name, b.address.name), store.archives.value.map { it.host }.toSet())
    }

    @Test fun r1OnlyIdsStandOutsideTheRecordsAndNoSecretOutsideTheCookie() = runBlocking {
        store().run { restore(); sign(a, "somebody"); link(b, "topsecret") }
        val list = kotlinx.serialization.json.Json.encodeToString(checkNotNull(device.list))
        for (word in listOf("somebody", "Photos", a.address.host, "topsecret")) assertFalse(word, word in list)
        for (record in device.records.values) {
            val text = kotlinx.serialization.json.Json.encodeToString(record)
            assertFalse("topsecret" in text || """"p"""" in text)
        }
    }

    // R2

    @Test fun r2TheOldLoginStaysOpenAndAsksNothingNewOfItsServer() = runBlocking {
        device.old = old(a)
        val store = store()
        store.restore()
        store.checked()
        assertEquals(FIRST_LOGIN, store.open.login)
        assertEquals("reader", store.open.username)
        assertEquals("only today's check", listOf("/api/auth/check"), a.paths())
        assertNull(device.old)
        assertEquals(listOf(FIRST_LOGIN), device.list?.ids)
        assertTrue(device.list?.imported == true)
        assertEquals("old", device.records[FIRST_LOGIN]?.value)
    }

    @Test fun r2AKillAtAnyPointOfTheImportLosesNothing() = runBlocking {
        device.old = old(a)
        store().run { restore(); checked() }
        assertTrue("the steps are there to kill", device.steps.size >= 3)
        val seen = device.steps.toList()
        for ((index, disk) in seen.withIndex()) {
            assertTrue("step $index: the old record or the new one with its list", disk.old != null || disk.records.isNotEmpty() && disk.list != null)
            val vault = MemoryVault(disk)
            val store = store(vault)
            store.restore()
            store.checked()
            assertEquals("step $index", FIRST_LOGIN, store.open.login)
            assertEquals("step $index", 1, store.archives.value.size)
            assertNull("step $index", vault.old)
        }
        assertTrue(a.paths().all { it == "/api/auth/check" })
    }

    @Test fun r2AnImportThatCannotBeWrittenWaitsAndTheArchiveOpensAllTheSame() = runBlocking {
        device.old = old(a)
        device.failSave = true
        store().run { restore(); assertEquals(a.address.name, open.host) }
        assertNotNull("the old record stays", device.old)
        assertFalse(device.list?.imported == true)
        val later = MemoryVault(device.disk())
        store(later).run { restore(); checked() }
        assertNull(later.old)
        assertEquals(1, later.records.size)
    }

    @Test fun r2AnArchiveAddedWhileTheImportWaitsDoesNotOverwriteTheOldRecord() = runBlocking {
        device.old = old(a)
        device.failOld = true
        val store = store()
        store.restore()
        assertEquals(ApiError.Storage, store.connectionProblem.value)
        store.connect(b.base)
        store.signIn("reader", "p")
        val added = store.open.login
        assertEquals("old", device.old?.value)
        val later = MemoryVault(device.disk())
        val next = store(later)
        next.restore()
        next.checked()
        assertEquals("the one that was open opens", added, next.open.login)
        assertEquals(listOf(FIRST_LOGIN, added), next.archives.value.map { it.id })
        next.open(FIRST_LOGIN)
        assertEquals(a.address.name, next.open.host)
    }

    @Test fun r2AnOldLoginThatIsOverStaysOver() = runBlocking {
        device.old = old(a, expiry = 1)
        val store = store()
        store.restore()
        assertEquals(EndReason.EXPIRED, (store.phase.value as Phase.SignIn).reason)
        assertTrue("its dead cookie is gone", device.records.values.all { it.value == null } && device.old == null)
        assertTrue(a.requests.isEmpty())
    }

    // R3

    @Test fun r3ASwitchLogsNobodyOutAndOpensTheOtherWithAFreshGeneration() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        val before = store.open
        val second = store.sign(b)
        store.open(first)
        store.checked()
        val back = store.open
        assertEquals(first, back.login)
        assertEquals("reader", back.username)
        assertTrue(a.logouts().isEmpty() && b.logouts().isEmpty())
        assertNotEquals(before.generation, back.generation)
        assertNotEquals("A, B, A starts fresh", before.opening, back.opening)
        assertEquals("a check that works is no new opening", back.opening, store.open.opening)
        assertEquals(setOf(first, second), device.records.keys)
        assertEquals("each opening was closed by the store", listOf(1L to true, 2L to true), cleaned.toList())
    }

    @Test fun r3TheClearingEndsBeforeTheOtherArchiveSendsItsFirstRequest() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val entered = CompletableDeferred<Unit>()
        val phases = CopyOnWriteArrayList<Phase>()
        val store = store(cleanup = { generation, _ -> if (generation == 2L) { entered.complete(Unit); gate.await() } })
        store.restore()
        val first = store.sign(a)
        store.sign(b)
        a.requests.clear()
        val watch = launch(Dispatchers.Unconfined) { store.phase.collect { phases += it } }
        val switching = launch { store.open(first) }
        entered.await()
        delay(100)
        assertEquals("nothing of an archive shows", Phase.Leaving, store.phase.value)
        assertTrue(a.requests.isEmpty())
        gate.complete(Unit)
        switching.join()
        store.checked()
        assertEquals(listOf("/api/auth/check"), a.paths())
        watch.cancel()
        val open = phases.filterIsInstance<Phase.Ready>().map { it.session.login }.distinct()
        assertEquals("one after the other", 2, open.size)
    }

    @Test fun r3NoArchiveCanGetThePicturesOfAnotherAfterAKill() = runBlocking {
        val cache = folder.newFolder("archive-http")
        val mark = File(cache.path + ".delete")
        val picture = File(cache, "previous/entry")
        val store = store(cache = cache)
        store.restore()
        val first = store.sign(a)
        store.sign(b)
        store.open(first)
        // A picture of the first one is in the folder while the reader changes to the second one.
        picture.apply { parentFile!!.mkdirs(); writeText("photo") }
        val owner = first
        val seen = mutableListOf<String>()
        device.onStep = {
            if (device.list?.open != owner && picture.exists()) seen += if (mark.exists()) "due" else "LOST"
        }
        store.open(store.archives.value.last().id)
        assertTrue("the write of the list came while the picture was there", seen.isNotEmpty())
        assertFalse("LOST" in seen)
        assertFalse(picture.exists() || mark.exists())
    }

    @Test fun r3ASwitchThatCannotBeWrittenChangesNothing() = runBlocking {
        val cache = folder.newFolder("archive-http")
        val store = store(cache = cache)
        store.restore()
        val first = store.sign(a)
        store.sign(b)
        val open = store.open
        val list = device.list
        device.failKeep = true
        store.open(first)
        assertSame(open, store.open)
        assertEquals(ApiError.Storage, store.connectionProblem.value)
        assertSame(list, device.list)
        assertFalse(File(cache.path + ".delete").exists())
        assertFalse(cleaned.any { it.first == open.generation })
    }

    @Test fun r3WhatComesLateFromAnOlderOpeningIsDropped() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        val late = store.api
        val generation = store.open.generation
        val hook = checkNotNull(late.jar.onChange)
        store.sign(b)
        val records = device.records.toMap()
        // A cookie, a 401 and a sign-out that belong to the opening that is over.
        late.jar.saveFromResponse(a.address.url, listOf(Cookie.Builder().name("viewer_auth").value("late").domain(a.address.host).build()))
        hook()
        store.sessionEnded(generation)
        store.signOut(generation)
        delay(100)
        assertEquals(b.address.name, store.open.host)
        assertEquals(records, device.records.toMap())
        store.open(first)
        store.checked()
        assertEquals("reader-1", store.api.jar.cookie?.value)
    }

    @Test fun r3ACheckThatAnswersAfterTheSwitchWritesNothing() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        val second = store.sign(b)
        val answer = CountDownLatch(1)
        a.instead = { if (it.path == "/api/auth/check") { answer.await(5, TimeUnit.SECONDS); a.rotated("reader-1", "late", """{"auth_required":true,"authenticated":true,"role":"viewer","username":"someone else"}""") } else null }
        store.open(first)
        eventually("the check is on its way") { a.paths().count { it == "/api/auth/check" } >= 3 }
        store.open(second)
        answer.countDown()
        delay(200)
        assertEquals("reader", device.records[first]?.username)
        assertEquals("reader-1", device.records[first]?.value)
        assertEquals(second, store.open.login)
    }

    @Test fun r3ACookieThatCameBeforeTheSwitchIsKept() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        store.sign(b)
        store.open(first)
        store.checked()
        device.failSave = true
        a.instead = { if (it.path == "/api/stats") a.rotated("reader-1", "next") else null }
        store.open.repository.stats()
        eventually("the save failed") { device.failedSaves > 0 }
        device.failSave = false
        store.open(store.archives.value.last().id)
        assertEquals("next", device.records[first]?.value)
    }

    // R4

    @Test fun r4ALaunchOpensTheOneThatWasOpenAndAsksNobodyElse() = runBlocking {
        val first = store().run { restore(); sign(a).also { sign(b); open(it); checked() } }
        a.requests.clear(); b.requests.clear()
        val store = store(MemoryVault(device.disk()))
        store.restore()
        assertTrue("downloads wait for the server", store.open.noDownload)
        store.checked()
        assertEquals(first, store.open.login)
        assertEquals("the same opening finds its place again", device.list?.opening, store.open.opening)
        assertEquals(listOf("/api/auth/check"), a.paths())
        assertTrue(b.requests.isEmpty())
    }

    @Test fun r4WithNoneOpenALaunchShowsTheListAndOpensNone() = runBlocking {
        store().run { restore(); sign(a); sign(b); signOut() }
        a.requests.clear(); b.requests.clear()
        val store = store(MemoryVault(device.disk()))
        store.restore()
        assertEquals(Phase.Choose, store.phase.value)
        assertEquals(1, store.archives.value.size)
        delay(50)
        assertTrue(a.requests.isEmpty() && b.requests.isEmpty())
    }

    @Test fun r4ARecordThatTheListDoesNotNameIsDeletedAndNeverOpens() = runBlocking {
        store().run { restore(); sign(a) }
        a.requests.clear()
        for (unreadable in listOf(false, true)) {
            val vault = MemoryVault(MemoryVault.Disk(device.records.toMap(), SavedList(imported = true)))
            vault.failLoad = unreadable
            vault.only = device.records.keys.toSet()
            val store = store(vault)
            store.restore()
            assertEquals(Phase.Connect, store.phase.value)
            assertTrue(store.archives.value.isEmpty() && vault.records.isEmpty())
        }
        assertTrue(a.requests.isEmpty())
    }

    // R5

    @Test fun r5OnlyTheEndedOneNeedsASignInAndItsRowStays() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        val second = store.sign(b)
        b.sessions.clear()
        try { store.open.repository.stats() } catch (_: Exception) { /* the 401 */ }
        withTimeout(5_000) { store.phase.first { it is Phase.SignIn } }
        val form = store.phase.value as Phase.SignIn
        assertEquals(EndReason.ENDED, form.reason)
        assertEquals(second, form.entry?.id)
        assertEquals(listOf(false, true), store.archives.value.map { it.needsSignIn(System.currentTimeMillis()) })
        assertNull("its dead cookie is deleted", device.records[second]?.value)
        assertEquals("reader-1", device.records[first]?.value)
        store.open(first)
        store.checked()
        assertEquals(first, store.open.login)
        assertNull(store.adding.value)
    }

    @Test fun r5ASignInFromARowTakesItsPlaceWhateverTheNameIs() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        store.sign(b)
        store.open(first)
        store.sessionEnded(store.open.generation)
        a.naming = { "Another Name" }
        store.signIn("reader", "p")
        assertEquals("in its place", listOf(a.address.name, b.address.name), store.archives.value.map { it.host })
        assertEquals(store.archives.value.first().id, store.open.login)
        assertFalse("its old record is gone", first in device.records)
        assertEquals("Another Name", store.open.username)
        assertFalse(store.archives.value.first().needsSignIn(System.currentTimeMillis()))
    }

    @Test fun r5ASavedOnePastItsDateOpensItsSignInAndLosesItsCookie() = runBlocking {
        var time = 1_000L
        val store = store(now = { time })
        a.instead = { if (it.path == "/auth/token") {
            a.sessions["dated"] = "token:Photos"
            MockResponse(200, headersOf("Set-Cookie", "viewer_auth=dated; Path=/; Max-Age=60"), """{"success":true,"role":"token"}""")
        } else null }
        store.restore()
        val link = store.link(a, "demo")
        val expiry = checkNotNull(device.records[link]?.expiresAt)
        store.sign(b)
        time = expiry + 1
        a.requests.clear()
        store.open(link)
        assertEquals("the other one goes on", b.address.name, store.open.host)
        assertEquals(EndReason.EXPIRED, store.form.reason)
        assertEquals("the form is the one for a share link", Role.TOKEN, store.form.entry?.role)
        assertNull(device.records[link]?.value)
        assertTrue(a.requests.isEmpty())
        // A launch marks it too, without being asked.
        val later = store(MemoryVault(device.disk()), now = { time })
        later.restore()
        assertTrue(later.archives.value.first().needsSignIn(time))
    }

    @Test fun r5AServerWithoutSetupSaysNothingAboutTheLogin() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        store.sign(b)
        a.instead = { FakeArchive.json("""{"auth_required":true,"authenticated":false,"proxy_auth":true}""") }
        store.open(first)
        withTimeout(5_000) { store.connectionProblem.first { it == ApiError.ProxyAuth } }
        assertEquals(first, store.open.login)
        assertEquals("reader-1", device.records[first]?.value)
    }

    @Test fun r5ANamedLoginKeepsItsIdentityWhenItsServerOpensToAll() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        store.sign(b)
        a.open = true
        store.open(first)
        store.checked()
        eventually("the check ended") { store.open.role == Role.ANONYMOUS }
        assertEquals("reader", store.archives.value.first { it.id == first }.account)
        store.add()
        store.connect(a.base)
        assertEquals("the open server is a row of its own", 3, store.archives.value.size)
    }

    // R6

    @Test fun r6AnAddThatFailsOrIsCancelledLeavesTheOpenOneAsItWas() = runBlocking {
        val cache = folder.newFolder("archive-http")
        val store = store(cache = cache)
        store.restore()
        store.sign(a)
        val open = store.open
        File(cache, "mine").apply { parentFile!!.mkdirs() }.writeText("photo")
        val records = device.records.toMap()
        val list = device.list
        store.add()
        store.cancelChange()
        assertNull(store.adding.value)
        store.add()
        try { store.connect("bad address"); fail() } catch (_: ArchiveException) { /* no such address */ }
        b.instead = { MockResponse(503) }
        try { store.connect(b.base); fail() } catch (_: ArchiveException) { /* the server is down */ }
        b.instead = { null }
        store.connect(b.base)
        fails(ApiError.WrongCredentials) { store.signIn("reader", "wrong") }
        fails(ApiError.InvalidLink) { store.signInWithToken("bad") }
        store.cancelChange()
        assertSame(open, store.open)
        assertEquals(records, device.records.toMap())
        assertSame(list, device.list)
        assertTrue(File(cache, "mine").exists())
        assertTrue(cleaned.isEmpty())
        assertTrue("the client still works", (store.open.repository as HttpArchiveApi).chats(1, 0, null, null, null).chats.isEmpty())
    }

    @Test fun r6ALoginThatCannotBeWrittenIsReleased() = runBlocking {
        val store = store()
        store.restore()
        store.sign(a)
        val open = store.open
        for (broken in listOf<(Boolean) -> Unit>({ device.failSave = it }, { device.failKeep = it })) {
            store.add()
            store.connect(b.base)
            broken(true)
            fails(ApiError.Storage) { store.signIn("reader", "p") }
            broken(false)
            assertSame(open, store.open)
            assertEquals(1, device.records.size)
            assertEquals(1, store.archives.value.size)
            store.cancelChange()
        }
        assertEquals(2, b.logouts().size)
        assertTrue("no session stays on the server", b.sessions.isEmpty())
        assertTrue(a.logouts().isEmpty())
    }

    @Test fun r6ACancelMakesALateAnswerHarmless() = runBlocking {
        val store = store()
        store.restore()
        store.sign(a)
        val open = store.open
        store.add()
        store.connect(b.base)
        val answer = CountDownLatch(1)
        b.instead = { if (it.path == "/api/auth/check") answer.await(5, TimeUnit.SECONDS); null }
        val trying = launch { try { store.signIn("reader", "p") } catch (_: ArchiveException) { fail("nobody waits for this") } }
        eventually("the login is on its way") { b.sessions.isNotEmpty() }
        store.cancelChange()
        answer.countDown()
        trying.join()
        assertSame(open, store.open)
        assertNull(store.adding.value)
        assertEquals(1, device.records.size)
        assertTrue("its session is released", b.sessions.isEmpty())
    }

    @Test fun r6ANewerTryWinsOverAnOlderOne() = runBlocking {
        val store = store()
        store.restore()
        store.sign(a)
        store.add()
        val answer = CountDownLatch(1)
        b.instead = { answer.await(5, TimeUnit.SECONDS); null }
        val older = launch { store.connect(b.base) }
        eventually("the older one asked") { b.requests.isNotEmpty() }
        store.connect(a.base)
        answer.countDown()
        older.join()
        assertEquals(a.address.base, store.form.server.base)
    }

    @Test fun r6TheOpenOneCanEndDuringAnAddAndTheAddGoesOn() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        store.add()
        store.connect(b.base)
        store.sessionEnded(store.open.generation)
        assertEquals(first, (store.phase.value as Phase.SignIn).entry?.id)
        assertEquals(b.address.base, store.form.server.base)
        store.signIn("reader", "p")
        assertEquals(b.address.name, store.open.host)
        assertEquals(listOf(true, false), store.archives.value.map { it.needsSignIn(System.currentTimeMillis()) })
    }

    @Test fun r6NoFormHidesADeletionThatHasToWorkFirst() = runBlocking {
        val store = store()
        store.restore()
        store.sign(a)
        store.add()
        store.connect(b.base)
        device.failSave = true
        store.sessionEnded(store.open.generation)
        assertTrue(store.phase.value is Phase.ClearFailed)
        assertNull(store.adding.value)
        device.failSave = false
        store.signOut()
        assertEquals(EndReason.ENDED, (store.phase.value as Phase.SignIn).reason)
    }

    @Test fun r16ASessionThatAnOpenServerMadeIsReleased() = runBlocking {
        val store = store()
        store.restore()
        store.sign(a)
        store.add()
        store.connect(b.base)
        b.instead = { if (it.path == "/api/auth/check") FakeArchive.json("""{"auth_required":false,"authenticated":false}""") else null }
        store.signIn("reader", "p")
        assertEquals(Role.ANONYMOUS, store.open.role)
        assertEquals(listOf("reader-1"), b.logouts())
        assertTrue(b.sessions.isEmpty())
    }

    @Test fun r6AKillAtAnyPointOfAnAddOpensOneOfTheTwo() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        device.steps.clear()
        store.sign(b)
        val seen = device.steps.toList()
        assertTrue(seen.size >= 2)
        for ((index, disk) in seen.withIndex()) {
            val next = store(MemoryVault(disk))
            next.restore()
            assertTrue("step $index", next.phase.value is Phase.Ready)
            assertEquals("step $index", "reader-1", disk.records[first]?.value)
            next.checked()
        }
        assertTrue(a.logouts().isEmpty() && b.logouts().isEmpty())
    }

    // R7

    @Test fun r7TheSameLoginAgainTakesItsPlaceAndTheOlderSessionEnds() = runBlocking {
        a.naming = { it.lowercase() }
        val store = store()
        store.restore()
        val first = store.sign(a, "reader")
        val added = store.archives.value.single().added
        store.sign(b)
        var written: String? = null
        a.instead = { if (it.path == "/api/logout") written = device.records[device.list?.ids?.first()]?.value; null }
        // The reader types the name in another way. The server gives the same one.
        val again = store.sign(a, "READER")
        eventually("the older session ends") { a.logouts() == listOf("reader-1") }
        assertEquals("the new one was on the device by then", "READER-2", written)
        assertEquals("in its place", listOf(again, b.address.name), store.archives.value.map { if (it.host == a.address.name) it.id else it.host })
        assertFalse(first in device.records)
        assertEquals(added, store.archives.value.first().added)
        assertTrue(b.logouts().isEmpty())
    }

    @Test fun r7ALinkIsTheSameByItsTokenAndNeverByItsLabel() = runBlocking {
        val store = store()
        store.restore()
        val first = store.link(a, "one")
        val second = store.link(a, "two")
        assertNotEquals("the same label is not the same link", first, second)
        assertEquals(listOf("token:Photos", "token:Photos"), store.archives.value.map { it.username })
        assertEquals(listOf(store.link(a, "one"), second), store.archives.value.map { it.id })
    }

    @Test fun r7ALoginWithoutANameFromItsServerEqualsNothing() = runBlocking {
        a.naming = { null }
        val store = store()
        store.restore()
        store.sign(a)
        store.sign(a)
        assertEquals(2, store.archives.value.size)
        assertTrue(a.logouts().isEmpty())
    }

    // R8

    @Test fun r8SigningOutTheOpenOneShowsTheListAlsoAfterARelaunch() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        store.sign(b)
        store.signOut()
        assertEquals(Phase.Choose, store.phase.value)
        assertEquals(listOf(first), store.archives.value.map { it.id })
        assertEquals(listOf("reader-1"), b.logouts())
        assertTrue(a.logouts().isEmpty())
        assertEquals(setOf(first), device.records.keys)
        assertNull(device.list?.open)
        store.open(first)
        store.signOut()
        assertTrue("the last one shows today's screen", store.phase.value is Phase.SignIn)
    }

    @Test fun r8ARowIsSignedOutWithoutOpeningItAndOnlyItsServerIsAsked() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        store.sign(b)
        val open = store.open
        a.requests.clear(); b.requests.clear()
        store.signOut(first)
        assertSame(open, store.open)
        assertEquals(listOf("/api/logout"), a.paths())
        assertEquals(listOf("reader-1"), a.logouts())
        assertTrue(b.requests.isEmpty())
        assertFalse(first in device.records)
        assertEquals(1, store.archives.value.size)
    }

    @Test fun r8ARowWithoutASessionNeedsNoServer() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        store.sessionEnded(store.open.generation)
        b.open = true
        store.add()
        store.connect(b.base)
        val second = checkNotNull(store.open.login)
        store.signOut(first)
        a.sessions.clear()
        store.sign(a)
        a.requests.clear(); b.requests.clear()
        store.signOut(second)
        assertTrue(a.requests.isEmpty() && b.requests.isEmpty())
        assertTrue(store.unconfirmed.value.isEmpty())
        assertEquals(1, device.records.size)
    }

    @Test fun r8TheAnswerToAQuestionEndsOnlyTheArchiveItNamed() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        val asked = store.open.generation
        val second = store.sign(b)
        store.signOut(asked)
        assertEquals("another one is open by now", second, store.open.login)
        store.signOut(first)
        assertEquals(second, store.open.login)
        assertFalse(first in device.records)
    }

    // R9

    @Test fun r9SignOutOfAllEndsEachSessionAndForgetsTheNames() = runBlocking {
        val store = store()
        store.restore()
        store.sign(a)
        store.sign(b)
        store.signOutAll()
        assertEquals(Phase.Connect, store.phase.value)
        assertEquals(listOf("reader-1"), a.logouts())
        assertEquals(listOf("reader-1"), b.logouts())
        assertTrue(device.records.isEmpty() && store.archives.value.isEmpty())
        assertNull(store.lastServer)
        assertNull(device.last.base)
        assertTrue(device.last.others.isEmpty())
        assertTrue(store.unconfirmed.value.isEmpty())
    }

    @Test fun r9TwoDeadServersCostTheTimeOfOneAndAreBothNamed() = runBlocking {
        val store = store()
        store.restore()
        store.sign(a)
        store.sign(b)
        for (archive in listOf(a, b)) archive.instead = { if (it.path == "/api/logout") FakeArchive.silence() else null }
        val started = System.nanoTime()
        store.signOutAll()
        val seconds = (System.nanoTime() - started) / 1e9
        assertTrue("$seconds s", seconds in 4.5..8.5)
        assertEquals(setOf(a.address.name, b.address.name), store.unconfirmed.value.map { it.archive.host }.toSet())
        assertEquals(Phase.Connect, store.phase.value)
        store.dismissUnconfirmed()
        assertTrue(store.unconfirmed.value.isEmpty())
    }

    @Test fun r9AKillAfterTheFirstWriteBringsNoneBack() = runBlocking {
        val store = store()
        store.restore()
        store.sign(a)
        store.sign(b)
        device.steps.clear()
        store.signOutAll()
        val first = device.steps.first()
        assertEquals("the records are still there", 2, first.records.size)
        val vault = MemoryVault(first)
        val next = store(vault)
        next.restore()
        assertEquals(Phase.Connect, next.phase.value)
        assertTrue(next.archives.value.isEmpty() && vault.records.isEmpty())
        assertNull("nor the address", next.lastServer)
        assertTrue(vault.last.base == null && vault.last.others.isEmpty())
        assertFalse("it is done", vault.list?.forget == true)
    }

    @Test fun r9NamesThatCannotBeForgottenNowGoAtTheNextLaunch() = runBlocking {
        val store = store()
        store.restore()
        store.sign(a)
        store.sign(b)
        device.failHints = true
        store.signOutAll()
        assertEquals(ApiError.Storage, store.connectionProblem.value)
        assertNull(store.lastServer)
        assertNotNull(device.last.base)
        val vault = MemoryVault(device.disk())
        store(vault).run { restore(); assertNull(lastServer) }
        assertNull(vault.last.base)
        // What a sign-in after that remembers stays.
        val later = store(vault)
        later.restore()
        later.sign(b)
        assertEquals(b.address.base, store(MemoryVault(vault.disk())).run { restore(); lastServer })
    }

    @Test fun r9WithoutTheFirstWriteNothingIsSignedOut() = runBlocking {
        val store = store()
        store.restore()
        store.sign(a)
        store.sign(b)
        val open = store.open
        device.failKeep = true
        store.signOutAll()
        assertSame(open, store.open)
        assertEquals(ApiError.Storage, store.connectionProblem.value)
        assertEquals(2, device.records.size)
        assertEquals(2, store.archives.value.size)
        assertTrue(a.logouts().isEmpty() && b.logouts().isEmpty())
    }

    // R10

    @Test fun r10ALoginThatCannotBeDeletedNeverOpensAgainAndBlocksNoOther() = runBlocking {
        val store = store()
        store.restore()
        val stuck = store.sign(a)
        val other = store.sign(b)
        store.open(stuck)
        device.failClear = true
        device.only = setOf(stuck)
        store.signOut()
        assertEquals(Phase.Choose, store.phase.value)
        assertEquals(ApiError.LoginKept, store.connectionProblem.value)
        assertTrue("it is still on the device", stuck in device.records)
        store.open(other)
        assertEquals(other, store.open.login)

        val again = MemoryVault(device.disk()).also { it.failClear = true; it.only = setOf(stuck) }
        val next = store(again)
        next.restore()
        assertEquals(listOf(other), next.archives.value.map { it.id })
        assertEquals(other, next.open.login)
        assertTrue(stuck in again.records)
        assertEquals(ApiError.LoginKept, next.connectionProblem.value)

        val works = MemoryVault(again.disk())
        store(works).run { restore(); checked() }
        assertEquals("the next launch deletes it", setOf(other), works.records.keys)
    }

    // R13

    @Test fun r13TheDemoIsNeverSavedAndSignsNobodyOut() = runBlocking {
        demo = { java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader,
            arrayOf(io.github.geiserx.tgarchive.api.ArchiveRepository::class.java)) { _, _, _ -> null } as io.github.geiserx.tgarchive.api.ArchiveRepository }
        val store = store()
        store.restore()
        val first = store.sign(a)
        store.sign(b)
        store.startDemo()
        assertFalse("not while an archive is open", store.open.isDemo)
        store.signOut()
        store.startDemo()
        assertTrue(store.open.isDemo)
        assertNull(store.open.login)
        val relaunched = store(MemoryVault(device.disk()))
        relaunched.restore()
        assertEquals(Phase.Choose, relaunched.phase.value)
        store.signOut(store.open.generation)
        assertEquals(Phase.Choose, store.phase.value)
        assertEquals(setOf(first), device.records.keys)
        assertTrue(a.logouts().isEmpty())
    }

    // R14

    @Test fun r14AnOpenServerIsOneRowAndDisconnectRemovesIt() = runBlocking {
        b.open = true
        val store = store()
        store.restore()
        store.sign(a)
        repeat(2) { store.add(); store.connect(b.base) }
        assertEquals(2, store.archives.value.size)
        assertEquals(Role.ANONYMOUS, store.open.role)
        store.signOut()
        assertEquals(Phase.Choose, store.phase.value)
        assertEquals(1, device.records.size)
        assertTrue(b.logouts().isEmpty())
    }

    // R15

    @Test fun r15TheDownloadPolicyStaysWithItsLoginAndAwaitsTheServer() = runBlocking {
        b.noDownload = true
        val store = store()
        store.restore()
        val free = store.sign(a)
        val strict = store.sign(b)
        val seen = CopyOnWriteArrayList<Pair<String?, Boolean>>()
        val watch = launch(Dispatchers.Unconfined) {
            store.phase.collect { if (it is Phase.Ready) seen += it.session.login to it.session.noDownload }
        }
        a.instead = { null }
        store.open(free)
        assertEquals("a queued download meets the closed door", MediaSource.Missing, store.api.source(MediaRequest.Original("a", "7")))
        store.checked()
        assertTrue(store.api.source(MediaRequest.Original("a", "7")) is MediaSource.Remote)
        store.open(strict)
        eventually("the check ended") { b.paths().count { it == "/api/auth/check" } == 3 }
        delay(50)
        watch.cancel()
        assertEquals(listOf(strict to true, free to true, free to false, strict to true), seen.distinctUntilChanged())
        // Each check updates the record of its own login.
        a.noDownload = true
        store.open(free)
        eventually("the record has the new policy") { device.records[free]?.noDownload == true }
        assertTrue(device.records[strict]?.noDownload == true)
    }

    private fun <T> List<T>.distinctUntilChanged() = filterIndexed { index, item -> index == 0 || this[index - 1] != item }

    // R17

    @Test fun r17TwoArchivesOnOneHostNeverSeeEachOthersCookie() = runBlocking {
        val host = FakeArchive.FakeServer()
        val one = FakeArchive("/one", host)
        val two = FakeArchive("/two", host)
        try {
            val store = store()
            store.restore()
            val first = store.sign(one, "alma")
            store.sign(two, "bruno")
            assertNotEquals("the path is part of who it is", first, store.open.login)
            store.open.repository.chats(1, 0, null, null, null)
            store.open(first)
            store.checked()
            store.open.repository.chats(1, 0, null, null, null)
            assertTrue("the jar keeps to its prefix", store.api.jar.loadForRequest("${two.base}/media/x".toHttpUrl()).isEmpty())
            assertEquals("and to its own archive it gives the cookie", 1, store.api.jar.loadForRequest("${one.base}/media/x".toHttpUrl()).size)
            assertSame("images, files and the player use this very client", store.api.client, io.github.geiserx.tgarchive.media.MediaPolicy.client(store.open))
            // The client that the images and the player use, sent to the other archive, straight and by a redirect.
            val client = store.api.client
            one.instead = { if (it.path == "/api/moved") MockResponse(302, headersOf("Location", two.address.url.newBuilder().addPathSegments("api/stats").build().toString()), "") else null }
            for (url in listOf(two.address.url.newBuilder().addPathSegments("media/x").build(), one.address.url.newBuilder().addPathSegments("api/moved").build())) {
                try {
                    withContext(Dispatchers.IO) { client.newCall(Request.Builder().url(url).build()).execute().close() }
                } catch (_: java.io.IOException) {
                    // The client can refuse to go there at all.
                }
            }
            assertTrue(one.requests.mapNotNull { it.cookie }.all { it.startsWith("alma") })
            assertTrue(two.requests.mapNotNull { it.cookie }.all { it.startsWith("bruno") })
            assertFalse("the client does not even go there", two.paths().any { it == "/media/x" || it == "/api/stats" })
            assertTrue(one.requests.any { it.cookie != null } && two.requests.any { it.cookie != null })
        } finally {
            host.close()
        }
    }

    @Test fun r17AnotherSchemeOrPortOnTheSameHostIsAnotherArchive() = runBlocking {
        val store = store()
        store.restore()
        store.sign(a)
        val own = "${a.base}/media/x".toHttpUrl()
        assertEquals(1, store.api.jar.loadForRequest(own).size)
        val seen = a.requests.size
        for (url in listOf(own.newBuilder().scheme("https").port(own.port).build(), own.newBuilder().port(b.address.url.port).build())) {
            assertEquals(own.host, url.host)
            assertTrue("$url", store.api.jar.loadForRequest(url).isEmpty())
            try {
                withContext(Dispatchers.IO) { store.api.client.newCall(Request.Builder().url(url).build()).execute().close() }
                fail("$url")
            } catch (e: java.io.IOException) {
                assertEquals("Outside archive", e.message)
            }
        }
        assertEquals(seen, a.requests.size)
        assertTrue(b.requests.isEmpty())
    }

    // Kills and failures of storage

    @Test fun r3AFailedChangeKeepsTheNoteOfASwitchThatAKillCutOff() = runBlocking {
        val cache = folder.newFolder("archive-http")
        val mark = File(cache.path + ".delete")
        val picture = File(cache, "previous/entry")
        val store = store(cache = cache)
        store.restore()
        val first = store.sign(a)
        val second = store.sign(b)
        store.open(first)
        fun photo() = picture.apply { parentFile!!.mkdirs() }.writeText("photo of the first")
        photo()
        var killed: MemoryVault.Disk? = null
        device.onStep = { if (killed == null && device.list?.open == second && picture.exists() && mark.exists()) killed = device.disk() }
        store.open(second)
        // The device as the kill left it: the list names the second one, and the pictures are still those of the first.
        val left = MemoryVault(checkNotNull(killed))
        photo()
        assertTrue(mark.createNewFile())
        left.failLoad = true
        left.only = setOf(second)
        val next = store(left, cache)
        next.restore()
        assertEquals(Phase.Choose, next.phase.value)
        left.failKeep = true
        next.open(first)
        assertEquals(ApiError.Storage, next.connectionProblem.value)
        assertTrue("a switch that failed", mark.exists() && picture.exists())
        next.add()
        next.connect(b.base)
        fails(ApiError.Storage) { next.signIn("somebody", "p") }
        assertTrue("an add that failed", mark.exists() && picture.exists())
        val last = store(MemoryVault(left.disk()), cache)
        last.restore()
        last.checked()
        assertEquals(second, last.open.login)
        assertFalse("it never gets the pictures of the first", picture.exists() || mark.exists())
    }

    @Test fun r3TheRealCleanupEndsBeforeTheNextArchiveIsAsked() = runBlocking {
        val main = CoroutineScope(Dispatchers.Unconfined)
        val engine = FakeEngine()
        val playback = SharedPlayback(main, { engine })
        val root = File(folder.root, "media-files")
        val files = MediaFiles(root, { error("no assets") }, { null }, Dispatchers.IO)
        val pages = PagePlayers()
        var images = 0
        var page = 0
        val cleanup = MediaCleanup(playback, files, { images++ }, Dispatchers.Unconfined, pages)
        val store = store(cleanup = cleanup::invoke)
        store.restore()
        val second = store.sign(b)
        store.sign(a)
        images = 0
        val session = store.open
        playback.bind(session)
        playback.toggle(target())
        pages.add(Any(), session.generation) { page++ }
        pages.add(Any(), session.generation + 1) { fail("it belongs to another opening") }
        files.stage(session, target()) { session }
        assertTrue("there is something to clean", root.exists() && "play" in engine.calls)
        store.clearCache()
        assertEquals("Clear Cache leaves what shows", 0, page)
        playback.toggle(target())
        files.stage(session, target()) { session }
        engine.released = false
        cleanup(0, false)
        assertFalse("the Retry of files that stayed deletes them", root.exists())
        assertTrue("and what is open plays on", !engine.released && page == 0)
        files.stage(session, target()) { session }
        images = 1
        val seen = CopyOnWriteArrayList<List<Any>>()
        b.instead = { seen += listOf(engine.released, page, root.exists(), images); null }
        store.open(second)
        store.checked()
        assertEquals(listOf(true, 1, false, 2), seen.first())
        assertTrue(a.logouts().isEmpty())
        main.cancel()
    }

    @Test fun r5ASignInFromARowWithTheIdentityOfTheOpenOneLeavesOneRow() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a, "other")
        store.sessionEnded(store.open.generation)
        val open = store.sign(a, "reader")
        store.open(first)
        // The open one has a new cookie that is not on the device yet.
        device.failSave = true
        a.instead = { if (it.path == "/api/stats") a.rotated("reader-2", "next") else null }
        store.open.repository.stats()
        eventually("the save failed") { device.failedSaves > 0 }
        device.failSave = false
        store.signIn("reader", "p")
        val id = store.open.login
        assertEquals(listOf(id), store.archives.value.map { it.id })
        assertEquals(listOf(id), device.list?.ids)
        assertEquals(setOf(id), device.records.keys.toSet<String?>())
        assertFalse(open == id)
        eventually("its session ends") { a.logouts() == listOf("next") }
    }

    @Test fun r7TheOldLoginIsWholeUntilTheNewOneIsSaved() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        val second = store.sign(b)
        store.add()
        store.connect(a.base)
        // It cannot be read, the list cannot be written, and what was written cannot be deleted again.
        device.only = setOf(first)
        device.failLoad = true
        device.failKeep = true
        fails(ApiError.Storage) { store.signIn("reader", "p") }
        device.only = null
        device.failLoad = false
        device.failClear = true
        fails(ApiError.Storage) { store.signIn("reader", "p") }
        assertEquals(listOf(first, second), store.archives.value.map { it.id })
        assertEquals("the older session", "reader-1", device.records[first]?.value)
        assertEquals("the second try is still on the device", 3, device.records.size)
        val vault = MemoryVault(device.disk())
        val next = store(vault)
        next.restore()
        assertEquals("a launch knows that it was never finished", listOf(first, second), next.archives.value.map { it.id })
        assertEquals(setOf(first, second), vault.records.keys.toSet())
        next.open(first)
        next.checked()
        assertEquals(first, next.open.login)
    }

    @Test fun r7AKillAtAnyPointOfAReplacementLeavesOneRowInItsPlace() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        store.sign(b)
        device.steps.clear()
        store.sign(a)
        val seen = device.steps.toList()
        assertTrue(seen.size >= 3)
        val cookies = seen.map { disk ->
            val vault = MemoryVault(disk)
            val next = store(vault)
            next.restore()
            assertEquals(listOf(a.address.name, b.address.name), next.archives.value.map { it.host })
            assertEquals(2, vault.records.size)
            val older = first in checkNotNull(disk.list).ids
            assertEquals("the list says which of the two it is", older, next.archives.value.first().id == first)
            checkNotNull(vault.records[next.archives.value.first().id]?.value).also { assertEquals(if (older) "reader-1" else "reader-2", it) }
        }
        assertEquals("the older one, and then the newer one", listOf("reader-1", "reader-2"), cookies.distinct())
    }

    /** What a launch makes of [disk] when its list is damaged: rows at most, and each of them needs a sign-in. */
    private suspend fun CoroutineScope.nothingOpensAfterDamage(what: String, disk: MemoryVault.Disk) {
        for (cookiesStay in listOf(false, true)) {
            a.requests.clear(); b.requests.clear()
            val vault = MemoryVault(disk).also { it.damaged = true; it.failSave = cookiesStay }
            val store = store(vault)
            store.restore()
            assertEquals(what, if (disk.records.isEmpty()) Phase.Connect else Phase.Choose, store.phase.value)
            assertEquals(what, disk.records.keys.toSet(), store.archives.value.map { it.id }.toSet())
            assertNull("$what: nor does a form name a server", store.lastServer)
            if (!cookiesStay) assertTrue("$what: no cookie stays", vault.records.values.all { it.value == null })
            for (launch in listOf(store, store(MemoryVault(vault.disk()).also { it.failSave = cookiesStay }).also { it.restore() })) {
                for (row in launch.archives.value) {
                    assertTrue(what, row.needsSignIn(System.currentTimeMillis()))
                    launch.open(row.id)
                    assertFalse(what, launch.phase.value is Phase.Ready)
                    assertEquals(what, EndReason.ENDED, launch.form.reason)
                    launch.cancelChange()
                }
            }
            assertTrue("$what: no server is asked", a.requests.isEmpty() && b.requests.isEmpty())
        }
    }

    @Test fun r1ADamagedListOpensNothingWhateverCameBeforeIt() = runBlocking {
        for (what in listOf("sign-out of the open one", "sign-out of a row", "sign out of all", "failed add")) for (deletes in listOf(true, false)) {
            val vault = MemoryVault()
            val store = store(vault)
            store.restore()
            val first = store.sign(a)
            store.sign(b)
            vault.steps.clear()
            vault.failClear = !deletes
            when (what) {
                "sign-out of the open one" -> store.signOut()
                "sign-out of a row" -> store.signOut(first)
                "sign out of all" -> store.signOutAll()
                else -> {
                    store.add()
                    store.connect(b.base)
                    vault.failKeep = true
                    fails(ApiError.Storage) { store.signIn("another", "p") }
                }
            }
            assertTrue(what, vault.steps.isNotEmpty())
            val seen = vault.steps.toList() + vault.disk()
            for ((step, disk) in seen.withIndex()) nothingOpensAfterDamage("$what, deletes $deletes, step $step", disk)
        }
    }

    @Test fun r1AnArchiveOfADamagedListWorksAgainAfterItsSignIn() = runBlocking {
        store().run { restore(); sign(a) }
        val vault = MemoryVault(device.disk()).also { it.damaged = true }
        val store = store(vault)
        store.restore()
        store.open(store.archives.value.single().id)
        store.signIn("reader", "p")
        assertEquals(a.address.name, store.open.host)
        assertEquals(1, store.archives.value.size)
        val next = store(MemoryVault(vault.disk()))
        next.restore()
        next.checked()
        assertEquals(store.open.login, next.open.login)
    }

    @Test fun r8ASignOutThatCannotBeStoredSaysSoAndKeepsTheLogin() = runBlocking {
        for (open in listOf(false, true)) {
            val vault = MemoryVault()
            val store = store(vault)
            store.restore()
            val first = store.sign(a)
            val second = store.sign(b)
            vault.failKeep = true
            vault.failClear = true
            a.requests.clear(); b.requests.clear()
            if (open) store.signOut() else store.signOut(first)
            assertEquals(ApiError.Storage, store.connectionProblem.value)
            assertEquals(listOf(first, second), store.archives.value.map { it.id })
            assertTrue(a.logouts().isEmpty() && b.logouts().isEmpty())
            // With the record gone it counts, although the list still cannot be written.
            vault.failClear = false
            store.signOut(first)
            assertEquals(listOf(second), store.archives.value.map { it.id })
            val next = store(MemoryVault(vault.disk()))
            next.restore()
            assertEquals(listOf(second), next.archives.value.map { it.id })
        }
    }

    @Test fun r6AFailedAddWhoseRecordStaysNeverComesBack() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        store.add()
        store.connect(b.base)
        device.failKeep = true
        device.failClear = true
        fails(ApiError.Storage) { store.signIn("reader", "p") }
        val left = device.records.keys - first
        assertEquals("it is still on the device", 1, left.size)
        for (unreadable in listOf(false, true)) {
            val vault = MemoryVault(device.disk()).also { it.only = left; it.failLoad = unreadable }
            val next = store(vault)
            next.restore()
            next.checked()
            assertEquals(first, next.open.login)
            assertEquals(listOf(first), next.archives.value.map { it.id })
            assertEquals(setOf(first), vault.records.keys.toSet())
        }
    }

    /** The write of the list fails in [vault], and nobody can see whether it [arrived]. */
    private fun hideTheList(vault: MemoryVault, arrived: Boolean) {
        if (arrived) vault.failKeepLate = true else vault.failKeep = true
        vault.failList = true
    }

    private fun showTheList(vault: MemoryVault) {
        vault.failKeepLate = false
        vault.failKeep = false
        vault.failList = false
    }

    @Test fun r8ASignOutThatNobodyCanCheckLeavesAllAsItWas() = runBlocking {
        for (which in listOf("a row", "the open one", "the last one")) for (arrived in listOf(true, false)) {
            val what = "$which, arrived $arrived"
            a.requests.clear()
            val vault = MemoryVault()
            val store = store(vault)
            store.restore()
            if (which == "the open one") store.sign(b)
            val first = store.sign(a)
            if (which == "a row") store.sign(b)
            val rows = store.archives.value.map { it.id }
            val cookie = checkNotNull(vault.records[first]?.value)
            hideTheList(vault, arrived)
            if (which == "a row") store.signOut(first) else store.signOut()
            assertEquals(what, ApiError.Storage, store.connectionProblem.value)
            assertEquals(what, rows, store.archives.value.map { it.id })
            assertEquals(what, cookie, vault.records[first]?.value)
            if (which != "a row") assertEquals(what, Phase.Choose, store.phase.value)
            // While the list cannot be read, nothing is written over it.
            vault.failKeepLate = false
            vault.failKeep = false
            val list = vault.list
            store.add()
            store.connect(b.base)
            fails(ApiError.Storage) { store.signIn("later", "p") }
            assertSame(what, list, vault.list)
            store.cancelChange()
            // Then it is read again, and what it says counts.
            showTheList(vault)
            store.sign(b, "later")
            assertEquals(what, !arrived, first in checkNotNull(vault.list).ids)
            assertEquals(what, !arrived, first in vault.records)
            assertEquals(what, vault.list?.ids, store.archives.value.map { it.id })
            assertTrue("$what: its server hears nothing", a.logouts().isEmpty())
        }
    }

    @Test fun r8TheLastLoginStaysWhenNothingCanBeStored() = runBlocking {
        val store = store()
        store.restore()
        val only = store.sign(a)
        device.failKeep = true
        device.failClear = true
        store.signOut()
        assertEquals(Phase.Choose, store.phase.value)
        assertEquals(ApiError.Storage, store.connectionProblem.value)
        assertEquals(listOf(only), store.archives.value.map { it.id })
        assertTrue(a.logouts().isEmpty())
        val next = store(MemoryVault(device.disk()))
        next.restore()
        next.checked()
        assertEquals("its session lives", only, next.open.login)
    }

    @Test fun r7AnAddThatNobodyCouldCheckIsFoundWhenTheListReadsAgain() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        store.add()
        store.connect(a.base)
        hideTheList(device, arrived = true)
        fails(ApiError.Storage) { store.signIn("reader", "p") }
        val cookies = device.records.values.map { it.value }.toSet()
        assertEquals(2, cookies.size)
        assertEquals(first, store.open.login)
        showTheList(device)
        store.cancelChange()
        // The open one is not in that list, so it closes, and the new login takes the place of the other.
        store.sign(a)
        assertEquals(1, store.archives.value.size)
        assertEquals(setOf(store.open.login), device.records.keys.toSet<String?>())
        eventually("both older sessions end") { a.logouts().toSet() == cookies }
    }

    @Test fun r9ASignOutOfAllThatNobodyCouldCheckBringsNothingBack() = runBlocking {
        for (next in listOf("a switch", "a sign-out", "sign out of all", "an add")) {
            a.requests.clear(); b.requests.clear()
            val cache = folder.newFolder("ended-${next.replace(' ', '-')}")
            val picture = File(cache, "previous/entry")
            val vault = MemoryVault()
            val store = store(vault, cache)
            store.restore()
            val first = store.sign(a)
            val second = store.sign(b)
            val cookie = checkNotNull(vault.records[second]?.value)
            picture.apply { parentFile!!.mkdirs() }.writeText("photo of the second")
            hideTheList(vault, arrived = true)
            store.signOutAll()
            assertEquals(next, ApiError.Storage, store.connectionProblem.value)
            assertEquals("$next: the open one goes on while nobody knows", second, store.open.login)
            showTheList(vault)
            when (next) {
                "a switch" -> store.open(first)
                "a sign-out" -> store.signOut()
                "sign out of all" -> store.signOutAll()
                else -> store.sign(a, "later")
            }
            val left = if (next == "an add") listOf(checkNotNull(store.open.login)) else emptyList()
            assertTrue(next, first !in left && second !in left)
            if (left.isEmpty()) assertEquals(next, Phase.Connect, store.phase.value)
            assertEquals(next, left, store.archives.value.map { it.id })
            assertEquals(next, left, vault.list?.ids)
            assertEquals(next, left.toSet(), vault.records.keys.toSet())
            assertFalse(next, picture.exists())
            assertEquals("$next: the one that was open is logged out", listOf<String?>(cookie), b.logouts())
            val later = store(MemoryVault(vault.disk()))
            later.restore()
            assertEquals(next, left, later.archives.value.map { it.id })
            if (left.isEmpty()) assertEquals(next, Phase.Connect, later.phase.value)
            else {
                later.checked()
                assertEquals(next, left.single(), later.open.login)
            }
        }
    }

    @Test fun r5AnEndThatCouldNotBeStoredCountsAfterTheListIsReadAgain() = runBlocking {
        val store = store()
        store.restore()
        store.sign(a)
        val second = store.sign(b)
        device.failSave = true
        hideTheList(device, arrived = false)
        store.sessionEnded(store.open.generation)
        assertNotNull("the dead cookie is still there", device.records[second]?.value)
        assertTrue("and the list does not say so", device.list?.over.orEmpty().isEmpty())
        showTheList(device)
        b.requests.clear()
        store.open(second)
        assertFalse("it does not open", store.phase.value is Phase.Ready)
        assertEquals(EndReason.ENDED, store.form.reason)
        assertEquals("now the list says it", setOf(second), device.list?.over)
        assertTrue("its server is not asked", b.requests.isEmpty())
        val vault = MemoryVault(device.disk())
        store(vault).restore()
        assertNull("the next launch deletes the cookie", vault.records[second]?.value)
        assertTrue(vault.list?.over.orEmpty().isEmpty())
        // A new sign-in takes its place, and nothing of the old end stays with it.
        device.failSave = false
        store.signIn("reader", "p")
        assertEquals(2, store.archives.value.size)
        assertTrue(second !in device.records && device.list?.over.orEmpty().isEmpty())
        assertTrue(store.archives.value.none { it.needsSignIn(System.currentTimeMillis()) })
    }

    @Test fun r1TheOpenOneGoesOnWhenItsListIsDamagedOrWasNeverWritten() = runBlocking {
        val store = store()
        store.restore()
        store.sign(a)
        val second = store.sign(b)
        hideTheList(device, arrived = true)
        store.signOutAll()
        showTheList(device)
        device.damaged = true
        // Any change reads the list first.
        store.signOut("nobody")
        assertEquals("damaged", second, store.open.login)
        assertTrue(b.logouts().isEmpty())

        val vault = MemoryVault(MemoryVault.Disk(old = old(a))).also { it.failKeep = true }
        val waits = store(vault)
        waits.restore()
        waits.checked()
        waits.add()
        waits.connect(b.base)
        hideTheList(vault, arrived = false)
        fails(ApiError.Storage) { waits.signIn("reader", "p") }
        showTheList(vault)
        assertNull(vault.list)
        waits.signOut("nobody")
        assertEquals("the import waits", FIRST_LOGIN, waits.open.login)
        assertEquals(listOf(FIRST_LOGIN), vault.list?.ids)
        assertTrue(a.logouts().isEmpty())
    }

    @Test fun r2AnArchiveAddedBeforeAnyListWasWrittenCostsNoneOfThem() = runBlocking {
        device.old = old(a)
        device.failKeep = true
        val store = store()
        store.restore()
        store.checked()
        assertTrue("the import has its record and no list", FIRST_LOGIN in device.records && device.list == null)
        store.add()
        store.connect(b.base)
        fails(ApiError.Storage) { store.signIn("reader", "p") }
        assertEquals("no record without a list", setOf(FIRST_LOGIN), device.records.keys.toSet())
        assertTrue(b.sessions.isEmpty())
        device.failKeep = false
        device.steps.clear()
        store.signIn("reader", "p")
        val seen = device.steps.toList()
        assertTrue(seen.any { it.records.size == 2 })
        for ((step, disk) in seen.withIndex()) {
            val next = store(MemoryVault(disk))
            next.restore()
            assertTrue("step $step", next.phase.value is Phase.Ready)
            assertTrue("step $step", next.archives.value.none { it.needsSignIn(System.currentTimeMillis()) })
            assertTrue("step $step", FIRST_LOGIN in next.archives.value.map { it.id })
        }
    }

    @Test fun r2ARecordOfTheImportWithoutListAndOldRecordIsNoImport() = runBlocking {
        device.old = old(a)
        store().run { restore(); checked(); signOut() }
        // The list says that it was signed out, a kill came before the deletion, and then the list went missing.
        val record = device.steps.last { FIRST_LOGIN in it.records }.records
        a.requests.clear()
        val store = store(MemoryVault(MemoryVault.Disk(record)))
        store.restore()
        assertEquals(Phase.Choose, store.phase.value)
        assertTrue(store.archives.value.single().needsSignIn(System.currentTimeMillis()))
        assertTrue(a.requests.isEmpty())
    }

    @Test fun r2ADamagedListKeepsTheOldRecordUntilAListCanBeRead() = runBlocking {
        val vault = MemoryVault(MemoryVault.Disk(old = old(a))).also { it.damaged = true }
        val store = store(vault)
        store.restore()
        assertEquals(Phase.Choose, store.phase.value)
        assertNotNull(vault.old)
        assertEquals(listOf(FIRST_LOGIN), vault.list?.ids)
        val later = MemoryVault(vault.disk())
        val next = store(later)
        next.restore()
        assertTrue(next.archives.value.single().needsSignIn(System.currentTimeMillis()))
        assertNull(later.old)
        assertTrue(a.requests.isEmpty())
    }

    @Test fun r4AnOpenIdThatTheListDoesNotNameOpensNothing() = runBlocking {
        store().run { restore(); sign(a); sign(b) }
        val (first, second) = device.records.keys.toList()
        a.requests.clear(); b.requests.clear()
        for (open in listOf(second, "gone")) {
            val vault = MemoryVault(MemoryVault.Disk(device.records.toMap(), SavedList(listOf(first), open, "opening", imported = true)))
            val store = store(vault)
            store.restore()
            assertEquals(Phase.Choose, store.phase.value)
            assertEquals(listOf(first), store.archives.value.map { it.id })
            assertNull(vault.list?.open)
            assertEquals(setOf(first), vault.records.keys.toSet())
        }
        assertTrue(a.requests.isEmpty() && b.requests.isEmpty())
    }

    @Test fun r1WhatThisVersionWritesStaysReadableAndANewFieldCostsNothing() {
        val list = """{"ids":["two","one"],"open":"one","opening":"o","imported":true,"over":["two"],"forget":true}"""
        val saved = SavedList(listOf("two", "one"), "one", "o", imported = true, over = setOf("two"), forget = true)
        assertEquals(list, StoredJson.encodeToString(saved))
        assertEquals(saved, StoredJson.decodeFromString<SavedList>(list))
        assertEquals(saved, StoredJson.decodeFromString<SavedList>(list.dropLast(1) + ""","later":{"a":[1]}}"""))
        val record = """{"base":"https://archive.example/a","username":"token:Photos","role":"TOKEN","noDownload":true,"value":"cookie",""" +
            """"expiresAt":253402300799999,"secure":true,"path":"/","account":"reader","link":"0a1b","added":1700000000000}"""
        assertEquals(record, StoredJson.encodeToString(StoredJson.decodeFromString<StoredSession>(record)))
        val newer = StoredJson.decodeFromString<StoredSession>(record.dropLast(1) + ""","later":null}""")
        assertEquals(record, StoredJson.encodeToString(newer))
    }

    @Test fun r7AListThatNobodyCanCheckCostsNeitherLogin() = runBlocking {
        for (arrived in listOf(true, false)) {
            val cache = folder.newFolder("replaced-$arrived")
            val mark = File(cache.path + ".delete")
            val vault = MemoryVault()
            val store = store(vault, cache)
            store.restore()
            val first = store.sign(a)
            store.add()
            store.connect(a.base)
            hideTheList(vault, arrived)
            fails(ApiError.Storage) { store.signIn("reader", "p") }
            assertEquals("the one that was open goes on", first, store.open.login)
            assertEquals("both are on the device", 2, vault.records.size)
            assertTrue("and both live on the server", a.logouts().isEmpty() && vault.records.values.all { it.value in a.sessions.keys })
            assertTrue("pictures of the one may not reach the other", mark.exists())
            val later = MemoryVault(vault.disk())
            val next = store(later, cache)
            next.restore()
            next.checked()
            assertEquals("the list decides", arrived, next.open.login != first)
            assertEquals(1, next.archives.value.size)
            assertEquals(setOf(next.open.login), later.records.keys.toSet<String?>())
            assertFalse(mark.exists())
        }
    }

    @Test fun r3ASwitchThatNobodyCanCheckLeavesNoPicturesToTheOther() = runBlocking {
        val cache = folder.newFolder("archive-http")
        val picture = File(cache, "previous/entry")
        val store = store(cache = cache)
        store.restore()
        val first = store.sign(a)
        val second = store.sign(b)
        picture.apply { parentFile!!.mkdirs() }.writeText("photo of the second")
        hideTheList(device, arrived = true)
        store.open(first)
        assertEquals(second, store.open.login)
        assertEquals(ApiError.Storage, store.connectionProblem.value)
        assertTrue(picture.exists())
        val next = store(MemoryVault(device.disk()), cache)
        next.restore()
        next.checked()
        assertEquals("the switch was on the device", first, next.open.login)
        assertFalse(picture.exists())
    }

    @Test fun r6AListThatIsThereAfterAllCounts() = runBlocking {
        val store = store()
        store.restore()
        store.sign(a)
        device.failKeepLate = true
        val second = store.sign(b)
        assertEquals(second, device.list?.open)
        assertEquals(setOf(second) + store.archives.value.map { it.id }, device.records.keys.toSet())
        assertTrue(b.logouts().isEmpty())
    }

    @Test fun r9NoFormNamesAServerBeforeTheListIsRead() = runBlocking {
        val store = store()
        store.restore()
        store.sign(a)
        store.sign(b)
        device.steps.clear()
        store.signOutAll()
        val vault = MemoryVault(device.steps.first()).also { it.failList = true }
        assertNotNull("the names are still there", vault.last.base)
        val next = store(vault)
        next.restore()
        assertEquals(ApiError.Storage, next.connectionProblem.value)
        assertNull(next.lastServer)
        assertNull(next.lastUsername(a.address))
        assertNull(next.lastUsername(b.address))
        vault.failList = false
        next.connect(b.base)
        next.signIn("somebody", "p")
        assertEquals("somebody", next.lastUsername(b.address))
        assertNull(next.lastUsername(a.address))
        assertTrue(vault.last.others.isEmpty())
        assertEquals("nothing of before came back", 1, vault.records.size)
    }

    @Test fun r2AnImportThatWaitsKeepsTheLoginOpen() = runBlocking {
        device.old = old(a)
        val before = device.disk()
        store().run { restore(); checked() }
        val cut = device.steps.first()
        assertTrue("a kill after its record", cut.records.isNotEmpty() && cut.list == null && cut.old != null)
        for ((what, disk) in mapOf("no record yet" to before, "a record and no list" to cut)) {
            val vault = MemoryVault(disk).also { it.failOld = true }
            store(vault).restore()
            assertTrue("$what: it still waits", vault.old != null && vault.list?.imported == false && vault.list?.open == FIRST_LOGIN)
            val later = store(MemoryVault(vault.disk()))
            later.restore()
            later.checked()
            assertEquals(what, FIRST_LOGIN, later.open.login)
            assertEquals(what, 1, later.archives.value.size)
        }
    }

    @Test fun r13ADemoThatFailsLateSaysNothingOverAnotherArchive() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val store = SessionStore(device, this, { gate.await(); throw ArchiveException(ApiError.Storage) }, { _, _ -> }, null, elapsed = { 5_000 })
        store.restore()
        val first = store.sign(a)
        store.sign(b)
        store.signOut()
        assertEquals(Phase.Choose, store.phase.value)
        // As the list does: nothing catches what it throws.
        val demo = launch(start = CoroutineStart.UNDISPATCHED) { store.startDemo() }
        store.open(first)
        store.checked()
        gate.complete(Unit)
        demo.join()
        assertEquals(first, store.open.login)
        assertNull(store.connectionProblem.value)
    }

    @Test fun r3EachVisitOfTheFormsIsItsOwnAlsoWhenNoScreenSawItEnd() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        store.sign(b)
        store.sessionEnded(store.open.generation)
        val visit = store.visit.value
        store.changeServer()
        assertEquals("Connect and Sign In share it", visit, store.visit.value)
        store.cancelChange()
        assertEquals(visit, store.visit.value)
        store.open(first)
        store.sessionEnded(store.open.generation)
        assertTrue(store.phase.value is Phase.SignIn)
        val next = store.visit.value
        assertNotEquals(visit, next)
        // Removing the login that a form is for ends the visit, also where another form shows after it.
        store.changeServer()
        store.signOut(first)
        assertEquals(Phase.Connect, store.phase.value)
        assertNotEquals(next, store.visit.value)
    }

    @Test fun r5RemovingTheLastArchiveFromItsSignInEndsTheVisit() = runBlocking {
        val store = store()
        store.restore()
        val only = store.sign(a)
        store.sessionEnded(store.open.generation)
        val visit = store.visit.value
        store.signOut(only)
        assertEquals(Phase.Connect, store.phase.value)
        assertNotEquals("what was typed for it goes", visit, store.visit.value)
    }

    @Test fun r3FilesThatStayedGoWithoutStoppingWhatIsOpen() = runBlocking {
        var stuck = true
        val store = store(cleanup = { generation, ending ->
            cleaned += generation to ending
            if (stuck) throw ArchiveException(ApiError.CacheKept)
        })
        store.restore()
        store.sign(a)
        store.sign(b)
        assertEquals(ApiError.CacheKept, store.connectionProblem.value)
        cleaned.clear()
        store.retryConnectionProblem()
        assertEquals("for no session, and none ends", listOf(0L to false), cleaned.toList())
        assertEquals(ApiError.CacheKept, store.connectionProblem.value)
        stuck = false
        store.clearCache()
        assertNull("Clear Cache deleted them too", store.connectionProblem.value)
        cleaned.clear()
        store.retryConnectionProblem()
        assertTrue("nothing is due any more", cleaned.isEmpty())
    }

    @Test fun r1AListThatReadsAgainIsTakenInWholeAlsoAfterAFailedWrite() = runBlocking {
        val first = store().run { restore(); sign(a) }
        val vault = MemoryVault(device.disk()).also { it.failList = true }
        val store = store(vault)
        store.restore()
        store.connect(b.base)
        vault.failList = false
        vault.failKeep = true
        fails(ApiError.Storage) { store.signIn("reader", "p") }
        assertEquals(listOf(first), vault.list?.ids)
        vault.failKeep = false
        store.signIn("reader", "p")
        assertEquals(listOf(first, store.open.login), vault.list?.ids)
        assertEquals(listOf(a.address.name, b.address.name), store.archives.value.map { it.host })
    }

    @Test fun r1TheSameLoginIsFoundInAListThatReadsAgain() = runBlocking {
        store().run { restore(); sign(a) }
        val vault = MemoryVault(device.disk()).also { it.failList = true }
        val store = store(vault)
        store.restore()
        store.connect(a.base)
        vault.failList = false
        store.signIn("reader", "p")
        assertEquals("one row", 1, store.archives.value.size)
        assertEquals(1, vault.records.size)
        eventually("the older session ends") { a.logouts() == listOf("reader-1") }
    }

    @Test fun r5AnEndedLoginWhoseCookieStaysNeverOpensAgain() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        val dead = store.sign(b)
        device.only = setOf(dead)
        device.failSave = true
        store.sessionEnded(store.open.generation)
        assertEquals(ApiError.Storage, store.connectionProblem.value)
        assertNotNull("the cookie is still there", device.records[dead]?.value)
        b.requests.clear()
        store.open(first)
        store.open(dead)
        assertEquals("a choice opens its sign-in", EndReason.ENDED, store.form.reason)
        // Nor does a launch open it, also when the cookie stays for another one.
        val still = MemoryVault(device.disk()).also { it.only = setOf(dead); it.failSave = true }
        store(still).run {
            restore()
            assertTrue(archives.value.first { it.id == dead }.needsSignIn(System.currentTimeMillis()))
            open(dead)
            assertEquals(EndReason.ENDED, form.reason)
        }
        val works = MemoryVault(still.disk())
        store(works).restore()
        assertNull("a launch deletes it", works.records[dead]?.value)
        assertTrue(works.list?.over?.isEmpty() == true)
        assertTrue(b.requests.isEmpty())
    }

    @Test fun r5TheOneThatWasOpenDoesNotComeBackWithItsDeadCookie() = runBlocking {
        val store = store()
        store.restore()
        store.sign(a)
        val dead = store.sign(b)
        device.failSave = true
        store.sessionEnded(store.open.generation)
        val vault = MemoryVault(device.disk()).also { it.failSave = true }
        store(vault).run {
            restore()
            assertEquals(dead, (phase.value as Phase.SignIn).entry?.id)
        }
    }

    @Test fun r1ARowThatReadsLateIsCompleteOnceItsArchiveOpens() = runBlocking {
        val first = store().run { restore(); sign(a) }
        for (leave in listOf<suspend (SessionStore) -> Unit>({ it.sessionEnded(it.open.generation) }, { it.signOutAll() }, { it.signOut() })) {
            var reads = 0
            val vault = MemoryVault(device.disk()).also { made ->
                made.only = setOf(first)
                made.failLoad = true
                made.onLoad = { if (++reads == 2) made.failLoad = false }
            }
            val store = store(vault)
            store.restore()
            assertEquals(first, store.open.login)
            assertEquals(a.address.name, store.archives.value.single().host)
            leave(store)
            assertFalse(store.phase.value is Phase.Ready)
        }
    }

    // Two things at once

    @Test fun r6AQueuedSignInNeverReachesTheServerOfAnotherForm() = runBlocking {
        val store = store()
        store.restore()
        val first = store.sign(a)
        val second = store.sign(b)
        store.sessionEnded(store.open.generation)
        store.open(first)
        store.sessionEnded(store.open.generation)
        val form = store.shownForm()
        assertEquals(a.address.base, form.server.base)
        a.requests.clear(); b.requests.clear()
        var queued: Job? = null
        // The switch has its turn, and the sign-in of the form the reader still sees waits for its own.
        device.onLoad = { if (queued == null) queued = launch(start = CoroutineStart.UNDISPATCHED) { store.signIn(form, "reader", "secret") } }
        store.open(second)
        checkNotNull(queued).join()
        assertEquals(b.address.base, store.form.server.base)
        assertTrue("the password went nowhere", a.requests.isEmpty() && b.requests.isEmpty())
        assertTrue(store.phase.value is Phase.SignIn)
        // The form of the first one still works once it shows again.
        store.cancelChange()
        store.signIn(form, "reader", "p")
        assertEquals(a.address.name, store.open.host)
    }

    @Test fun r6ASignInWhoseFormWentMeanwhileSavesNothing() = runBlocking {
        val store = store()
        store.restore()
        store.sign(b)
        val first = store.sign(a)
        store.sessionEnded(store.open.generation)
        val answer = CountDownLatch(1)
        a.instead = { if (it.path == "/api/auth/check") answer.await(5, TimeUnit.SECONDS); null }
        val live = a.sessions.size
        val trying = launch { store.signIn("reader", "p") }
        eventually("the login is on its way") { a.sessions.size > live }
        store.signOut(first)
        assertEquals(Phase.Choose, store.phase.value)
        answer.countDown()
        trying.join()
        assertEquals("the reader removed it", Phase.Choose, store.phase.value)
        assertEquals(listOf(b.address.name), store.archives.value.map { it.host })
        assertEquals(1, device.records.size)
        assertEquals("its session is released", live, a.sessions.size)
    }

    @Test fun r6ACancelAfterTheAddBeganToSaveLeavesAllOfItInAgreement() = runBlocking {
        // With a picture cache there is work on another thread after the first write, where a cancel could cut in.
        val store = store(cache = folder.newFolder("archive-http"))
        store.restore()
        val first = store.sign(a)
        store.add()
        store.connect(b.base)
        var trying: Job? = null
        var cancel: Job? = null
        device.onStep = {
            if (cancel == null) {
                // As Cancel does: it ends the request, and then the forms.
                trying?.cancel()
                cancel = launch(start = CoroutineStart.UNDISPATCHED) { store.cancelChange() }
            }
        }
        trying = launch { store.signIn("reader", "p") }
        trying.join()
        checkNotNull(cancel).join()
        assertNull(store.adding.value)
        val open = store.open.login
        assertEquals(open, device.list?.open)
        assertEquals(store.archives.value.map { it.id }, device.list?.ids)
        assertEquals(device.list?.ids?.toSet(), device.records.keys.toSet())
        if (open == first) assertTrue(b.sessions.isEmpty())
        else assertTrue("the session that is open lives", device.records[open]?.value in b.sessions.keys && b.logouts().isEmpty())
        assertTrue(a.logouts().isEmpty())
        assertTrue(store.open.repository.chats(1, 0, null, null, null).chats.isEmpty())
    }

    @Test fun r3ASecondSwitchFromAScreenThatGoesAwayWaitsOrIsDropped() = runBlocking {
        for (screenGoes in listOf(true, false)) {
            val vault = MemoryVault()
            val entered = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            var hold = false
            val store = store(vault, cleanup = { _, _ -> if (hold) { hold = false; entered.complete(Unit); gate.await() } })
            store.restore()
            val first = store.sign(a, "one")
            val second = store.sign(b, "two")
            store.sign(a, "three")
            a.requests.clear(); b.requests.clear()
            hold = true
            val screen = CoroutineScope(coroutineContext + Job())
            screen.launch { store.open(first) }
            withTimeout(5_000) { entered.await() }
            val late = screen.launch(start = CoroutineStart.UNDISPATCHED) { store.open(second) }
            if (screenGoes) screen.cancel()
            gate.complete(Unit)
            withTimeout(5_000) { late.join() }
            eventually("one of them opened") { store.phase.value is Phase.Ready }
            assertEquals(if (screenGoes) first else second, store.open.login)
            store.checked()
            assertEquals(store.open.login, vault.list?.open)
            assertEquals("no request to the one that was dropped", screenGoes, b.requests.isEmpty())
            assertTrue(a.logouts().isEmpty() && b.logouts().isEmpty())
            screen.cancel()
        }
    }

    // What the app remembers, and what it asks

    @Test fun r6OnlyASavedLoginChangesWhatAFormFillsIn() = runBlocking {
        val store = store()
        store.restore()
        store.sign(a, "alma")
        store.add()
        store.connect(b.base)
        device.failKeep = true
        fails(ApiError.Storage) { store.signIn("bruno", "p") }
        device.failKeep = false
        assertEquals(a.address.base, store.lastServer)
        assertNull(store.lastUsername(b.address))
        assertEquals(a.address.base, device.last.base)
        // It is the login that counts: it stays when only the names cannot be written.
        device.failHints = true
        store.signIn("bruno", "p")
        assertEquals(b.address.name, store.open.host)
        assertEquals("bruno", store.lastUsername(b.address))
        assertEquals(2, device.list?.ids?.size)
    }

    @Test fun r8ALoginPastItsDateIsRemovedWithoutAskingItsServer() = runBlocking {
        var time = 1_000L
        val store = store(now = { time })
        a.instead = { if (it.path == "/auth/token") {
            a.sessions["dated"] = "token:Photos"
            MockResponse(200, headersOf("Set-Cookie", "viewer_auth=dated; Path=/; Max-Age=60"), """{"success":true,"role":"token"}""")
        } else null }
        store.restore()
        store.sign(b)
        for (open in listOf(true, false)) {
            time = 1_000L
            val link = store.link(a, "demo")
            if (!open) store.open(store.archives.value.first { it.host == b.address.name }.id)
            time = checkNotNull(device.records[link]?.expiresAt) + 1
            a.requests.clear()
            store.signOut(link)
            assertTrue("open $open", a.requests.isEmpty())
            assertTrue(store.unconfirmed.value.isEmpty())
            assertFalse(link in device.records)
        }
    }

    @Test fun r9TheNoticeKnowsTheRowsItStoodAmong() = runBlocking {
        val host = FakeArchive.FakeServer()
        val one = FakeArchive("/one", host)
        val two = FakeArchive("/two", host)
        try {
            val store = store()
            store.restore()
            val first = store.sign(one)
            val second = store.sign(two)
            for (archive in listOf(one, two)) archive.instead = { if (it.path == "/api/logout") MockResponse(503) else null }
            store.signOut(first)
            store.signOut()
            val said = store.unconfirmed.value
            assertEquals(listOf(first), said.map { it.archive.id })
            assertEquals(listOf(first, second), said.single().among.map { it.id })
        } finally {
            host.close()
        }
    }

    @Test fun r13ADemoThatCannotBeReadOrChosenSaysSoOnTheList() = runBlocking {
        demo = { throw ArchiveException(ApiError.Storage) }
        val store = store()
        store.restore()
        fails(ApiError.Storage) { store.startDemo() }
        assertEquals("the form shows its own error", Phase.Connect, store.phase.value)
        store.sign(a)
        store.sign(b)
        store.signOut()
        store.startDemo()
        assertEquals(Phase.Choose, store.phase.value)
        assertEquals(ApiError.Storage, store.connectionProblem.value)
        store.dismissConnectionProblem()
        demo = { MediaRepository() }
        // The write fails, and nothing can say what the device has now.
        device.failKeep = true
        device.failList = true
        store.startDemo()
        assertEquals("not before the choice is on the device", Phase.Choose, store.phase.value)
        assertEquals(ApiError.Storage, store.connectionProblem.value)
        device.failKeep = false
        device.failList = false
        store.startDemo()
        assertTrue(store.open.isDemo)
    }

    // Records as version 0.2.0 wrote them

    private fun written(text: String) = kotlinx.serialization.json.Json.decodeFromString<StoredSession>(text)

    @Test fun r2AShareLinkOfTheVersionBeforeOpensAndEqualsNoOtherLink() = runBlocking {
        a.sessions["linked"] = "token:Photos"
        device.old = written("""{"base":"${a.address.base}","username":"token:Photos","role":"TOKEN","noDownload":true,""" +
            """"value":"linked","expiresAt":253402300799999,"secure":false,"path":"/"}""")
        val store = store()
        store.restore()
        eventually("the check ended") { !store.open.noDownload }
        assertEquals(Role.TOKEN, store.open.role)
        assertEquals("token:Photos", store.open.username)
        assertEquals("linked", store.api.jar.cookie?.value)
        store.link(a, "one")
        assertEquals("which link it was is not known", 2, store.archives.value.size)
        assertTrue(a.logouts().isEmpty())
    }

    @Test fun r2ARecordTheVersionBeforeCouldNotOpenIsNotImported() = runBlocking {
        for (value in listOf("null", "\"\"")) {
            val vault = MemoryVault()
            vault.old = written("""{"base":"${a.address.base}","username":"reader","role":"VIEWER","noDownload":false,""" +
                """"value":$value,"expiresAt":null,"secure":false,"path":"/"}""")
            val store = store(vault)
            store.restore()
            assertEquals("cookie $value", Phase.Connect, store.phase.value)
            assertTrue(store.archives.value.isEmpty() && vault.records.isEmpty())
            assertNull(vault.old)
            assertTrue(vault.list?.imported == true)
        }
        assertTrue(a.requests.isEmpty())
    }
}
