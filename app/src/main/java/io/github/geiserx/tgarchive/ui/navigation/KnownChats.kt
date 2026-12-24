package io.github.geiserx.tgarchive.ui.navigation

import io.github.geiserx.tgarchive.api.model.Chat
import io.github.geiserx.tgarchive.api.model.SearchChat
import io.github.geiserx.tgarchive.api.model.Topic

/**
 * The chats and topics the reader opened, as the list showed them. A route
 * carries no name, so a thread takes its name and picture from here until its
 * own answer, and keeps them when that fails. In memory, for one session.
 */
class KnownChats {
    private val chats = mutableMapOf<String, Chat>()
    private val topics = mutableMapOf<Pair<String, Long>, Topic>()

    operator fun get(ref: String): Chat? = chats[ref]
    fun topic(ref: String, id: Long?): Topic? = topics[ref to (id ?: return null)]

    fun add(chat: Chat) { chats[chat.ref] = chat }
    fun add(ref: String, topic: Topic) { topics[ref to topic.id] = topic }

    /** A search hit knows less of its chat than the chat list, so it adds only a new one. */
    fun add(chat: SearchChat) {
        if (chat.ref !in chats) add(Chat(
            ref = chat.ref, type = chat.type, title = chat.title, firstName = chat.firstName, lastName = chat.lastName,
            username = chat.username, isForum = chat.isForum, avatarUrl = chat.avatarUrl, accountDeletedAt = chat.accountDeletedAt,
        ))
    }
}
