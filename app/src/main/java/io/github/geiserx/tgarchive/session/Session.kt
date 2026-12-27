package io.github.geiserx.tgarchive.session

import io.github.geiserx.tgarchive.api.ArchiveRepository
import kotlinx.coroutines.flow.StateFlow

data class Session(val generation: Long, val repository: ArchiveRepository,
                   val host: String?, val username: String?, val role: Role,
                   val noDownload: Boolean, val isDemo: Boolean,
                   /** The saved login this is ([SavedArchive.id]). The demo is none. */
                   val login: String? = null,
                   /** This opening of it. A launch goes on with the last one; a switch, a sign-in and the demo start another. */
                   val opening: String = "")
enum class Role { MASTER, VIEWER, TOKEN, ANONYMOUS }
interface SessionActions {
    suspend fun restore()
    suspend fun connect(input: String)
    /** [form] is the one the reader filled in. What it holds goes to its server only, and only while it still shows. */
    suspend fun signIn(form: Phase.SignIn, username: String, password: String)
    suspend fun signInWithToken(form: Phase.SignIn, token: String)
    suspend fun startDemo()
    /** Ends what is open, or tries the deletion of [Phase.ClearFailed] again. With a [generation], only while that one is open. */
    suspend fun signOut(generation: Long? = null)
    suspend fun sessionEnded(generation: Long)
    suspend fun clearCache()
}

/** The saved logins, and what the reader can do with them. Exactly one is open, or none. */
interface SavedArchives {
    val archives: StateFlow<List<SavedArchive>>
    /** Opens another one, without a logout for the one that was open. One whose session is over opens its sign-in. */
    suspend fun open(id: String)
    /** Shows the connect form over what is open. */
    suspend fun add()
    suspend fun signOut(id: String)
    suspend fun signOutAll()
}
