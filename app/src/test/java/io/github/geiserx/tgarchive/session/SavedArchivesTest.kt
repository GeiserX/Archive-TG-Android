package io.github.geiserx.tgarchive.session

import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.api.HttpArchiveApi
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.api.MediaSource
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

    @Test fun r4ASignInCutOffRightAfterItsRecordIsNotLost() = runBlocking {
        store().run { restore(); sign(a) }
        val without = MemoryVault(MemoryVault.Disk(device.records.toMap(), SavedList(imported = true)))
        val store = store(without)
        store.restore()
        assertEquals(1, store.archives.value.size)
        assertEquals(device.records.keys, without.list?.ids?.toSet())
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
        assertEquals(first, store.open.login)
        assertEquals("Another Name", store.open.username)
        assertEquals(2, store.archives.value.size)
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
        a.instead = { if (it.path == "/api/logout") written = device.records[first]?.value; null }
        // The reader types the name in another way. The server gives the same one.
        assertEquals(first, store.sign(a, "READER"))
        eventually("the older session ends") { a.logouts() == listOf("reader-1") }
        assertEquals("the new one was on the device by then", "READER-2", written)
        assertEquals(listOf(first), store.archives.value.filter { it.host == a.address.name }.map { it.id })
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
        assertEquals(first, store.link(a, "one"))
        assertEquals(2, store.archives.value.size)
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
        assertEquals(setOf(a.address.name, b.address.name), store.unconfirmed.value.toSet())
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
        assertTrue(works.list?.ended?.isEmpty() == true)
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
}
