package io.github.geiserx.tgarchive.ui.navigation

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue

/** The three tabs, as on iOS (MainTabView): Chats, Search, Settings. */
enum class ShellTab { CHATS, SEARCH, SETTINGS }

/**
 * The one navigation model of the signed-in shell. Pane layouts change with the
 * window (phone, tablet, fold, rotation), and this model does not, so resizing
 * never loses what is open (docs/DESIGN.md, "Adaptive layout and input").
 *
 * - Chats has a list stack (Chats, then Archived or a forum's Topics) and a
 *   detail: the open thread. Opening a thread replaces the detail and leaves
 *   the list stack as it is.
 * - Search has its own detail, so a hit opened from Search never replaces the
 *   chat open under Chats.
 * - Settings has a stack (Settings, then About).
 * - The viewer sits above everything, so a photo stays open when its cell
 *   scrolls away or the window changes size.
 *
 * Back undoes, in order: the viewer, the current tab's detail, the current
 * tab's stack, then the tab itself (back to Chats). [canGoBack] says whether
 * Back would do anything, so the system can play its back-to-home animation
 * when it would not.
 */
@Stable
class ShellState(
    tab: ShellTab = ShellTab.CHATS,
    chatsStack: List<Route> = listOf(Route.Chats),
    chatsDetail: Route.Thread? = null,
    searchDetail: Route.Thread? = null,
    settingsStack: List<Route> = listOf(Route.Settings),
    viewer: Route.Viewer? = null,
) {
    var tab by mutableStateOf(tab)
        private set
    var chatsStack by mutableStateOf(chatsStack)
        private set
    var chatsDetail by mutableStateOf(chatsDetail)
        private set
    var searchDetail by mutableStateOf(searchDetail)
        private set
    var settingsStack by mutableStateOf(settingsStack)
        private set
    var viewer by mutableStateOf(viewer)
        private set

    init {
        require(chatsStack.firstOrNull() == Route.Chats && chatsStack.all(::isChatsListRoute)) {
            "the Chats stack starts at Chats and holds only list screens"
        }
        require(settingsStack.firstOrNull() == Route.Settings && settingsStack.all(::isSettingsRoute)) {
            "the Settings stack starts at Settings"
        }
    }

    /** The detail of [tab]: the thread open beside or over its list. Settings has none. */
    fun detailOf(tab: ShellTab): Route.Thread? = when (tab) {
        ShellTab.CHATS -> chatsDetail
        ShellTab.SEARCH -> searchDetail
        ShellTab.SETTINGS -> null
    }

    /** Opens [route] where it belongs. Screens call this through their `onOpen` callback. */
    fun open(route: Route) {
        when (route) {
            Route.Chats -> selectTab(ShellTab.CHATS)
            Route.Search -> selectTab(ShellTab.SEARCH)
            Route.Settings -> selectTab(ShellTab.SETTINGS)
            Route.Archived, is Route.Topics -> {
                tab = ShellTab.CHATS
                if (chatsStack.last() != route) chatsStack = chatsStack + route
            }
            is Route.Thread -> when (tab) {
                // A search hit opens beside the results. Anything else opens under Chats.
                ShellTab.SEARCH -> searchDetail = route
                else -> {
                    tab = ShellTab.CHATS
                    chatsDetail = route
                }
            }
            is Route.Viewer -> viewer = route
            Route.About -> {
                tab = ShellTab.SETTINGS
                if (settingsStack.last() != route) settingsStack = settingsStack + route
            }
        }
    }

    /**
     * Shows [target]. Choosing the tab that is already showing returns its
     * list to the top of its stack, as tab bars do; the open thread stays.
     */
    fun selectTab(target: ShellTab) {
        if (tab != target) {
            tab = target
            return
        }
        when (target) {
            ShellTab.CHATS -> chatsStack = listOf(Route.Chats)
            ShellTab.SETTINGS -> settingsStack = listOf(Route.Settings)
            ShellTab.SEARCH -> Unit
        }
    }

    /** Empties [tab]'s detail: its thread went away (404) or the user closed it. */
    fun closeDetail(tab: ShellTab) {
        when (tab) {
            ShellTab.CHATS -> chatsDetail = null
            ShellTab.SEARCH -> searchDetail = null
            ShellTab.SETTINGS -> Unit
        }
    }

    /** Closes the viewer. */
    fun closeViewer() {
        viewer = null
    }

    /** Pops the top of the current tab's stack, if it has more than its root. */
    fun popStack() {
        when (tab) {
            ShellTab.CHATS -> if (chatsStack.size > 1) chatsStack = chatsStack.dropLast(1)
            ShellTab.SETTINGS -> if (settingsStack.size > 1) settingsStack = settingsStack.dropLast(1)
            ShellTab.SEARCH -> Unit
        }
    }

    /** True when [goBack] would change something. */
    fun canGoBack(): Boolean =
        viewer != null || detailOf(tab) != null || currentStack().size > 1 || tab != ShellTab.CHATS

    /** One Back step. Returns false when there is nothing left to undo. */
    fun goBack(): Boolean {
        when {
            viewer != null -> viewer = null
            detailOf(tab) != null -> closeDetail(tab)
            currentStack().size > 1 -> popStack()
            tab != ShellTab.CHATS -> tab = ShellTab.CHATS
            else -> return false
        }
        return true
    }

    /**
     * The key of every screen this state still shows or can return to, as
     * [routeKey] builds it. A screen whose key is not here can drop its state.
     */
    fun liveKeys(): Set<String> = buildSet {
        chatsStack.forEach { add(routeKey(ShellSlot.CHATS, it)) }
        settingsStack.forEach { add(routeKey(ShellSlot.SETTINGS, it)) }
        add(routeKey(ShellSlot.SEARCH, Route.Search))
        chatsDetail?.let { add(routeKey(ShellSlot.detail(ShellTab.CHATS), it)) }
        searchDetail?.let { add(routeKey(ShellSlot.detail(ShellTab.SEARCH), it)) }
        viewer?.let { add(routeKey(ShellSlot.VIEWER, it)) }
    }

    private fun currentStack(): List<Route> = when (tab) {
        ShellTab.CHATS -> chatsStack
        ShellTab.SEARCH -> listOf(Route.Search)
        ShellTab.SETTINGS -> settingsStack
    }

    companion object {
        private fun isChatsListRoute(route: Route) =
            route == Route.Chats || route == Route.Archived || route is Route.Topics

        private fun isSettingsRoute(route: Route) = route == Route.Settings || route == Route.About

        /**
         * Saves the state as strings and numbers only. [identity]
         * ([Session.opening][io.github.geiserx.tgarchive.session.Session.opening]) ties the saved
         * state to one opening of an archive: a restore for another one starts afresh instead of reopening someone else's chats.
         */
        fun saver(identity: String): Saver<ShellState, Any> = Saver(
            save = { state ->
                arrayListOf(
                    identity,
                    state.tab.name,
                    RouteCodec.encodeAll(state.chatsStack),
                    state.chatsDetail?.let(RouteCodec::encode).orEmpty(),
                    state.searchDetail?.let(RouteCodec::encode).orEmpty(),
                    RouteCodec.encodeAll(state.settingsStack),
                    state.viewer?.let(RouteCodec::encode).orEmpty(),
                )
            },
            restore = { saved -> restore(identity, saved) },
        )

        /** Rebuilds a saved state, or null when it is for another session or does not decode. */
        internal fun restore(identity: String, saved: Any): ShellState? {
            val parts = saved as? List<*> ?: return null
            if (parts.size != 7 || parts[0] != identity) return null
            val tab = ShellTab.entries.firstOrNull { it.name == parts[1] } ?: return null
            val chats = (parts[2] as? List<*>)?.decodeStack() ?: return null
            val settings = (parts[5] as? List<*>)?.decodeStack() ?: return null
            if (chats.firstOrNull() != Route.Chats || !chats.all(::isChatsListRoute)) return null
            if (settings.firstOrNull() != Route.Settings || !settings.all(::isSettingsRoute)) return null
            return ShellState(
                tab = tab,
                chatsStack = chats,
                chatsDetail = (parts[3] as? String).decodeOptional() as? Route.Thread,
                searchDetail = (parts[4] as? String).decodeOptional() as? Route.Thread,
                settingsStack = settings,
                viewer = (parts[6] as? String).decodeOptional() as? Route.Viewer,
            )
        }

        private fun List<*>.decodeStack(): List<Route>? =
            RouteCodec.decodeAll(map { it as? String ?: return null })

        private fun String?.decodeOptional(): Route? =
            if (isNullOrEmpty()) null else RouteCodec.decode(this)
    }
}

/** Where the shell hosts a screen. The same thread under Chats and Search has two slots. */
internal object ShellSlot {
    const val CHATS = "chats"
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val VIEWER = "viewer"

    fun detail(tab: ShellTab): String = tab.name
}

/** The key of one screen: its slot and its route. */
internal fun routeKey(slot: String, route: Route): String = slot + "/" + RouteCodec.encode(route)
