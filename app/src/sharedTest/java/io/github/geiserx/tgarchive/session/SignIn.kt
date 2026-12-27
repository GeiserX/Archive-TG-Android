package io.github.geiserx.tgarchive.session

/** The sign-in form the reader sees. */
internal fun SessionStore.shownForm(): Phase.SignIn = (adding.value?.form ?: phase.value) as Phase.SignIn

/** Signs in with the form that shows, as the screens do. */
internal suspend fun SessionStore.signIn(username: String, password: String) = signIn(shownForm(), username, password)

internal suspend fun SessionStore.signInWithToken(token: String) = signInWithToken(shownForm(), token)
