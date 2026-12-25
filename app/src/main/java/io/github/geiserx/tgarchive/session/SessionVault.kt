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
) {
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

internal interface SessionVault {
    suspend fun load(): StoredSession?
    suspend fun save(session: StoredSession)
    suspend fun clear()
    suspend fun hints(): Hints
    suspend fun remember(hints: Hints)
}

// Keep metadata and cookie in a single authenticated record. Hints have a separate
// record so that clearing the login never requires copying its secret forward.
internal class AndroidSessionVault(
    context: Context,
    private val alias: String = "archive-viewer-v1",
    // Tests replace it to model a file the system refuses to delete.
    private val deleteRecord: (AtomicFile) -> Unit = AtomicFile::delete,
) : SessionVault {
    private val session = AtomicFile(File(context.noBackupFilesDir, "archive-session"))
    private val hints = AtomicFile(File(context.noBackupFilesDir, "archive-hints"))

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec) }.generateKey()
    }

    private suspend inline fun <reified T> read(file: AtomicFile): T? = withContext(Dispatchers.IO) {
        try {
            val bytes = file.readFully()
            require(bytes.size >= 28)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
            cipher.updateAAD(file.baseFile.name.encodeToByteArray())
            Json.decodeFromString<T>(cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString())
        } catch (_: java.io.FileNotFoundException) {
            null
        } catch (error: Exception) {
            when (error) {
                // The record itself is unreadable (tampered, written under a lost key, or
                // malformed): it can never be recovered, so delete it.
                is javax.crypto.AEADBadTagException, is java.security.InvalidKeyException,
                is IllegalArgumentException -> {
                    file.delete()
                    null
                }
                // Keystore or IO trouble can pass: keep the record and report storage.
                else -> throw ArchiveException(ApiError.Storage)
            }
        }
    }

    private suspend inline fun <reified T> write(file: AtomicFile, value: T) = withContext(Dispatchers.IO) {
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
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

    override suspend fun load() = read<StoredSession>(session)
    override suspend fun save(session: StoredSession) = write(this.session, session)
    override suspend fun clear() = withContext(Dispatchers.IO) {
        deleteRecord(session)
        // AtomicFile on older Android keeps a .bak during a write and restores it on read.
        val backup = File("${session.baseFile.path}.bak")
        if (!session.baseFile.exists() && !backup.exists()) return@withContext
        // The file stays: erase it by deleting its key instead, so no launch can
        // decrypt it again. The hints share that key and are lost with it.
        try {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)
        } catch (_: Exception) {
            throw ArchiveException(ApiError.Storage)
        }
    }
    override suspend fun hints() = read<Hints>(hints) ?: Hints()
    override suspend fun remember(hints: Hints) = write(this.hints, hints)
}
