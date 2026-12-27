package io.github.geiserx.tgarchive.session

import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import java.util.Collections

/** The records of a device, in memory. [steps] has what is on the disk after each write: where a kill can happen. */
internal class MemoryVault(disk: Disk = Disk()) : SessionVault {
    class Disk(
        val records: Map<String, StoredSession> = emptyMap(),
        val list: SavedList? = null,
        val old: StoredSession? = null,
        val hints: Hints = Hints(),
        val marks: Set<String> = emptySet(),
    )

    val records: MutableMap<String, StoredSession> = Collections.synchronizedMap(LinkedHashMap(disk.records))
    @Volatile var list: SavedList? = disk.list
    @Volatile var old: StoredSession? = disk.old
    @Volatile var last: Hints = disk.hints
    val marks: MutableSet<String> = Collections.synchronizedSet(LinkedHashSet(disk.marks))
    /** The list is there, and nothing can read it any more. */
    @Volatile var damaged = false
    val steps: MutableList<Disk> = Collections.synchronizedList(mutableListOf())

    /** Each of these fails everywhere, or for the records in [only]. */
    @Volatile var failLoad = false
    @Volatile var failSave = false
    @Volatile var failClear = false
    @Volatile var only: Set<String>? = null
    @Volatile var failList = false
    @Volatile var failKeep = false
    @Volatile var failOld = false
    @Volatile var failHints = false
    @Volatile var failedSaves = 0
    @Volatile var onClear: () -> Unit = {}
    @Volatile var onStep: () -> Unit = {}
    @Volatile var onLoad: () -> Unit = {}

    /** The one login that still opens. Setting it makes a device of version 0.2.0. */
    var saved: StoredSession?
        get() = old ?: synchronized(records) {
            records.entries.singleOrNull { !it.value.over && it.key !in list?.ended.orEmpty() }?.value
        }
        set(value) {
            records.clear()
            marks.clear()
            list = null
            old = value
        }

    fun disk() = Disk(synchronized(records) { records.toMap() }, list, old, last, synchronized(marks) { marks.toSet() })

    private fun step() {
        steps += disk()
        onStep()
    }

    private fun check(fails: Boolean, id: String? = null) {
        if (fails && (only == null || id == null || id in only.orEmpty())) throw ArchiveException(ApiError.Storage)
    }

    override suspend fun list(): SavedList? {
        check(failLoad && only == null || failList)
        return if (damaged) SavedList.LOST else list
    }

    override suspend fun keep(list: SavedList) {
        if (failKeep) throw ArchiveException(ApiError.Storage)
        this.list = list
        damaged = false
        step()
    }

    override suspend fun ids(): Set<String> = synchronized(records) { records.keys.toSet() }

    override suspend fun load(id: String): StoredSession? {
        onLoad()
        check(failLoad, id)
        return records[id]
    }

    override suspend fun save(id: String, session: StoredSession) {
        if (failSave) failedSaves++
        check(failSave, id)
        records[id] = session
        step()
    }

    override suspend fun clear(id: String) {
        onClear()
        check(failClear, id)
        if (records.remove(id) != null) step()
    }

    /** A device that cannot write the list cannot write a note either. */
    override suspend fun mark(id: String) {
        if (!failKeep && marks.add(id)) step()
    }

    override suspend fun unmark(id: String) { marks -= id }

    override suspend fun marked(): Set<String> = synchronized(marks) { marks.toSet() }

    override suspend fun old(): StoredSession? {
        check(failLoad && only == null || failOld)
        return old
    }

    override suspend fun clearOld() {
        if (old == null) return
        onClear()
        check(failClear && only == null)
        old = null
        step()
    }

    override suspend fun hints() = last

    override suspend fun remember(hints: Hints) {
        check(failHints)
        last = hints
        step()
    }
}
