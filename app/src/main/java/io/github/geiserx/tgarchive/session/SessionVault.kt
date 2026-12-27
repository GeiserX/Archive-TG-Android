package io.github.geiserx.tgarchive.session

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Cookie

@Serializable
internal class StoredSession(
    val base: String,
    val username: String?,
    val role: String,
    val noDownload: Boolean,
    val value: String?,
    val expiresAt: Long?,
    val secure: Boolean,
    val path: String,
    /** The name the server gave this login. A typed name never stands here. */
    val account: String? = null,
    /** SHA-256 of a share link's token: which link this is. Its label says only what the owner called it. */
    val link: String? = null,
    /** When it was added, for two rows that would read the same. */
    val added: Long = 0,
    /** Its session ended. The row stays, and opens a sign-in. */
    val over: Boolean = false,
    /** The login whose place this one took. While that one is still saved, this one was never finished. */
    val replaces: String? = null,
) {
    /** The same login after its session ended: who it is, without the dead cookie. */
    fun ended() = StoredSession(base, username, role, noDownload, null, null, false, path, account, link, added, over = true)

    fun cookie(server: ServerAddress): Cookie? {
        if (role == Role.ANONYMOUS.name) return null
        require(!value.isNullOrEmpty() && (!secure || server.url.isHttps))
        return Cookie.Builder().name("viewer_auth").value(value).hostOnlyDomain(server.host)
            .path(path).httpOnly().apply {
                if (this@StoredSession.secure) secure()
                this@StoredSession.expiresAt?.let { expiresAt(it) }
            }.build()
    }
}

/** The last server and username, and the usernames of a few servers before it, by address. */
@Serializable
internal class Hints(
    val base: String? = null,
    val username: String? = null,
    val others: Map<String, String> = emptyMap(),
) {
    /** The hints once [base] is the last server. Each server keeps its own username. */
    fun at(base: String, username: String? = null): Hints {
        val known = if (this.base == null || this.username == null) others else others + (this.base to this.username)
        // The one added last is the most recent: a map keeps that order, but not for a key it had.
        val recent = known.filterKeys { it != base && it != this.base } + known.filterKeys { it != base && it == this.base }
        return Hints(base, username ?: known[base], recent.entries.toList().takeLast(KEPT).associate { it.key to it.value })
    }
}

/** How many servers before the last one keep their username. */
private const val KEPT = 4

/** One saved login as the lists show it, read from its record. It holds no cookie. */
data class SavedArchive(
    /** Made on the device. */
    val id: String,
    /** The server's address, or nothing while the record cannot be read. */
    val base: String,
    val username: String? = null,
    val role: Role = Role.VIEWER,
    val added: Long = 0,
    /** The name the server gave, and nothing when it gave none. */
    val account: String? = null,
    /** Which share link this is ([StoredSession.link]). */
    internal val link: String? = null,
    private val over: Boolean = false,
    internal val expiresAt: Long? = null,
    internal val replaces: String? = null,
) {
    internal constructor(id: String, record: StoredSession) : this(
        id, record.base, record.username, Role.valueOf(record.role), record.added, record.account, record.link,
        record.over, record.expiresAt, record.replaces,
    )

    val readable: Boolean get() = base.isNotEmpty()

    /** The host as [ServerAddress.name] writes it. */
    val host: String get() = base.substringAfter("://").substringBefore('/')

    /** The path the archive stands under, or nothing. */
    val prefix: String get() = base.substringAfter("://").substringAfter('/', "")

    fun needsSignIn(now: Long): Boolean = over || expiresAt != null && expiresAt <= now
}

/** Which logins there are, in their order, and which one is open. It holds only ids made on the device. */
@Serializable
internal class SavedList(
    val ids: List<String> = emptyList(),
    /** Null: none is open, and the next launch opens none. */
    val open: String? = null,
    /** Which opening of [open] this is: saved navigation belongs to one opening only. */
    val opening: String? = null,
    /** Logins the reader signed out. They never open again, also while their record could not be deleted. */
    val ended: Set<String> = emptySet(),
    /** The login of the versions with one login (0.2.0 and before) was taken over, or there was none. */
    val imported: Boolean = false,
    /** Logins whose session ended while their record still has the cookie. They open a sign-in, and a launch deletes the cookie. */
    val over: Set<String> = emptySet(),
    /** Sign Out of All was written, and the remembered addresses and usernames are not deleted yet. */
    val forget: Boolean = false,
) {
    companion object {
        /** There is a list, and nothing can ever read it again. Its records have to say which logins there are. */
        val LOST = SavedList()
    }
}

/** The id of the login that comes from a version with one login. Fixed, so an import that starts again makes no second one. */
internal const val FIRST_LOGIN = "first"

/**
 * One record per login. Reading or losing one never touches another. Null means that there is none, or none that can
 * ever be read; storage that cannot be read now throws [ApiError.Storage].
 */
internal interface SessionVault {
    /** Null when none was ever written, and [SavedList.LOST] when it is damaged. */
    suspend fun list(): SavedList?
    suspend fun keep(list: SavedList)
    /** Every login that has a record, also one the list does not name. */
    suspend fun ids(): Set<String>
    suspend fun load(id: String): StoredSession?
    suspend fun save(id: String, session: StoredSession)
    suspend fun clear(id: String)
    /** Notes beside the record of [id] that it has to go, for a launch that finds no list. It says only the id, and never fails. */
    suspend fun mark(id: String)
    suspend fun unmark(id: String)
    /** The ids that [mark] noted. */
    suspend fun marked(): Set<String>
    /** The record of a version with one login. */
    suspend fun old(): StoredSession?
    suspend fun clearOld()
    suspend fun hints(): Hints
    suspend fun remember(hints: Hints)
}

// Each record keeps metadata and cookie together, authenticated, under a key of its own: when a file cannot be deleted,
// deleting its key erases it, and that must cost no other login. The hints and the list have records of their own, so
// clearing a login never requires copying its secret forward.
internal class AndroidSessionVault(
    context: Context,
    private val alias: String = "archive-viewer-v1",
    // Tests replace it to model a file the system refuses to delete.
    private val deleteRecord: (AtomicFile) -> Unit = AtomicFile::delete,
) : SessionVault {
    /** A file and the name of the key that seals it. */
    private class Sealed(val file: AtomicFile, val alias: String)

    private val directory = context.noBackupFilesDir
    // The first versions sealed their one login and the hints with the same key.
    private val old = sealed("archive-session", alias)
    private val hints = sealed("archive-hints", alias)
    private val list = sealed("archive-list", "$alias-list")

    private fun sealed(name: String, alias: String) = Sealed(AtomicFile(File(directory, name)), alias)
    private fun record(id: String) = sealed(RECORD + id, "$alias-$id")

    private fun keys() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(alias: String): SecretKey {
        (keys().getKey(alias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec) }.generateKey()
    }

    /** A record that nothing can ever read again is deleted, unless there is something to say [instead] of it. */
    private suspend inline fun <reified T> read(from: Sealed, instead: T? = null): T? = withContext(Dispatchers.IO) {
        val file = from.file
        try {
            val bytes = file.readFully()
            require(bytes.size >= 28)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(from.alias), GCMParameterSpec(128, bytes, 0, 12))
            cipher.updateAAD(file.baseFile.name.encodeToByteArray())
            Json.decodeFromString<T>(cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString())
        } catch (_: java.io.FileNotFoundException) {
            // Also what a file that is there but cannot be opened throws: that one is not gone.
            if (stands(file)) throw ArchiveException(ApiError.Storage)
            null
        } catch (error: Exception) {
            when (error) {
                // The record itself is unreadable (tampered, written under a lost key, or
                // malformed): it can never be recovered.
                is javax.crypto.AEADBadTagException, is java.security.InvalidKeyException,
                is IllegalArgumentException -> {
                    if (instead == null) file.delete()
                    instead
                }
                // Keystore or IO trouble can pass: keep the record and report storage.
                else -> throw ArchiveException(ApiError.Storage)
            }
        }
    }

    private suspend inline fun <reified T> write(to: Sealed, value: T) = withContext(Dispatchers.IO) {
        val file = to.file
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(to.alias))
            cipher.updateAAD(file.baseFile.name.encodeToByteArray())
            val sealed = cipher.doFinal(Json.encodeToString(value).encodeToByteArray())
            val bytes = cipher.iv + sealed
            val output = file.startWrite()
            try {
                output.write(bytes)
                output.flush()
                output.fd.sync()
                file.finishWrite(output)
            } catch (failure: Exception) {
                file.failWrite(output)
                throw failure
            }
            // finishWrite can log a failed rename and return normally: only the bytes
            // on disk prove the commit.
            if (!file.baseFile.readBytes().contentEquals(bytes)) throw java.io.IOException("Record not committed")
        } catch (_: Exception) {
            throw ArchiveException(ApiError.Storage)
        }
    }

    // AtomicFile on older Android keeps a .bak during a write and restores it on read.
    private fun stands(file: AtomicFile) = file.baseFile.exists() || File("${file.baseFile.path}.bak").exists()

    private fun deleteKey(alias: String) = try {
        keys().deleteEntry(alias)
    } catch (_: Exception) {
        throw ArchiveException(ApiError.Storage)
    }

    override suspend fun list() = read(list, instead = SavedList.LOST)
    override suspend fun keep(list: SavedList) = write(this.list, list)

    override suspend fun ids(): Set<String> = withContext(Dispatchers.IO) {
        directory.list().orEmpty().filter { it.startsWith(RECORD) }
            .mapTo(LinkedHashSet()) { it.removePrefix(RECORD).substringBefore('.') }
    }

    override suspend fun load(id: String) = read<StoredSession>(record(id))
    override suspend fun save(id: String, session: StoredSession) = write(record(id), session)

    override suspend fun clear(id: String) = withContext(Dispatchers.IO) {
        val record = record(id)
        deleteRecord(record.file)
        val stays = stands(record.file)
        try {
            // With the file gone the key opens nothing. While the file stays, this erases it.
            deleteKey(record.alias)
        } catch (failure: ArchiveException) {
            if (stays) throw failure
        }
    }

    private fun note(id: String) = File(directory, NOTE + id)

    override suspend fun mark(id: String) = withContext(Dispatchers.IO) {
        try {
            note(id).createNewFile()
        } catch (_: java.io.IOException) {
            // The list says it too.
        }
        Unit
    }

    override suspend fun unmark(id: String) = withContext(Dispatchers.IO) {
        note(id).delete()
        Unit
    }

    override suspend fun marked(): Set<String> = withContext(Dispatchers.IO) {
        directory.list().orEmpty().filter { it.startsWith(NOTE) }.mapTo(LinkedHashSet()) { it.removePrefix(NOTE) }
    }

    override suspend fun old() = read<StoredSession>(old)

    override suspend fun clearOld() = withContext(Dispatchers.IO) {
        if (!stands(old.file)) return@withContext
        deleteRecord(old.file)
        if (!stands(old.file)) return@withContext
        // Erased by its key, as in clear(). The hints share that key, so they are sealed again under the next one.
        val kept = try { hints() } catch (_: ArchiveException) { Hints() }
        deleteKey(alias)
        remember(kept)
    }

    override suspend fun hints() = read<Hints>(hints) ?: Hints()
    override suspend fun remember(hints: Hints) = write(this.hints, hints)

    private companion object {
        const val RECORD = "archive-login-"
        const val NOTE = "archive-ended-"
    }
}
