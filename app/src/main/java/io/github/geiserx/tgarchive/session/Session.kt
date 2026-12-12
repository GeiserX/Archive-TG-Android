package io.github.geiserx.tgarchive.session

import io.github.geiserx.tgarchive.api.ArchiveRepository

data class Session(val generation: Long, val repository: ArchiveRepository,
                   val host: String?, val username: String?, val role: Role,
                   val noDownload: Boolean, val isDemo: Boolean)
enum class Role { MASTER, VIEWER, TOKEN, ANONYMOUS }
interface SessionActions {
    suspend fun restore()
    suspend fun connect(input: String)
    suspend fun signIn(username: String, password: String)
    suspend fun signInWithToken(token: String)
    suspend fun startDemo()
    suspend fun signOut()
    suspend fun sessionEnded(generation: Long)
    suspend fun clearCache()
}
