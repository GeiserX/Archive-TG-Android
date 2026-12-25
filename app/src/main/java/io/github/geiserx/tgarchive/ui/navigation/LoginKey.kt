package io.github.geiserx.tgarchive.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.geiserx.tgarchive.session.Session
import java.util.UUID

/**
 * An opaque ID for one login, kept in the activity's saved state. The shell
 * keys its saved navigation and screen state by it.
 *
 * The session generation cannot do this job: it counts from 1 again in a new
 * process, so after process death the restored login can get another number
 * than the one its state was saved under (a demo, then a sign-in, saved as 2,
 * restored as 1). The key survives that, and a new login in the same process
 * still gets a new key, even for the same server and user.
 */
internal data class LoginKey(
    /** The process that issued [generation]. */
    val process: String,
    val generation: Long,
    /** Who the login is, without secrets: server, user, role, demo. */
    val who: String,
    val key: String,
) {
    companion object {
        /** One value per process, so a saved record from a dead process is told apart. */
        val thisProcess: String = UUID.randomUUID().toString()

        /**
         * The record for [session], given the [saved] one.
         *
         * - Same process and same generation: the same login (rotation), same key.
         * - Another process and the same server, user, role and demo flag: the
         *   login restored after process death, same key.
         * - Anything else is a new login and gets a new key.
         */
        fun next(
            saved: LoginKey?,
            session: Session,
            process: String = thisProcess,
            newKey: () -> String = { UUID.randomUUID().toString() },
        ): LoginKey {
            val who = session.who()
            val kept = saved?.takeIf {
                // Verification can fill in the username without starting a new login.
                if (it.process == process) it.generation == session.generation else it.who == who
            }?.key
            return LoginKey(process, session.generation, who, kept ?: newKey())
        }

        val saver: Saver<LoginKey?, Any> = Saver(
            save = { record -> record?.let { arrayListOf(it.process, it.generation, it.who, it.key) } },
            restore = { saved ->
                val parts = saved as? List<*>
                if (parts == null || parts.size != 4) {
                    null
                } else {
                    val process = parts[0] as? String
                    val generation = parts[1] as? Long
                    val who = parts[2] as? String
                    val key = parts[3] as? String
                    if (process == null || generation == null || who == null || key == null) {
                        null
                    } else {
                        LoginKey(process, generation, who, key)
                    }
                }
            },
        )

        /**
         * The host without the brackets of an IPv6 address, as 0.1.4 saved it. A port stays in: 0.1.4 left it
         * out, so its record cannot tell two servers on one host apart, and that login starts at the top once.
         */
        private fun Session.who(): String =
            listOf(host.orEmpty().removeSurrounding("[", "]"), username.orEmpty(), role.name, isDemo.toString()).joinToString("\u001F")
    }
}

/**
 * The [LoginKey] of [session]. Call it above the shell, outside any key on the
 * session, and key the shell by the result:
 * `key(loginKey) { ArchiveShell(session, loginKey, ...) }`.
 *
 * @param process the process ID; tests pass another one to act out process death.
 */
@Composable
fun rememberLoginKey(session: Session, process: String = LoginKey.thisProcess): String {
    var saved by rememberSaveable(stateSaver = LoginKey.saver) { mutableStateOf<LoginKey?>(null) }
    val record = LoginKey.next(saved, session, process)
    SideEffect { if (saved != record) saved = record }
    return record.key
}
