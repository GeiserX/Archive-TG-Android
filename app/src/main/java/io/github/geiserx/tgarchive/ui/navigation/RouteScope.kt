package io.github.geiserx.tgarchive.ui.navigation

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * One ViewModelStore per open route, kept across rotation in the activity's
 * own store. A store is cleared when its route closes, and every store is
 * cleared when the session changes, so no ViewModel outlives the session it
 * read from.
 */
internal class ShellStores : ViewModel() {
    private val stores = HashMap<String, ViewModelStore>()
    private var identity: String? = null

    fun storeFor(identity: String, key: String): ViewModelStore {
        if (this.identity != identity) {
            clearAll()
            this.identity = identity
        }
        return stores.getOrPut(key) { ViewModelStore() }
    }

    fun clear(key: String) {
        stores.remove(key)?.clear()
    }

    /** Every key a store was made for and not cleared yet. */
    fun keys(): Set<String> = stores.keys.toSet()

    /** Keys of the screens composed right now; their own onDispose cleans them up. */
    val composed = HashSet<String>()

    fun clearAll() {
        stores.values.forEach(ViewModelStore::clear)
        stores.clear()
    }

    /** Clears only while [identity] still owns the stores: a new login's stores stay. */
    fun clearFor(identity: String) {
        if (this.identity == identity) clearAll()
    }

    override fun onCleared() = clearAll()
}

@Composable
internal fun rememberShellStores(identity: String): ShellStores {
    val stores = viewModel { ShellStores() }
    val activity = LocalActivity.current
    // The shell leaving composition while the activity stays (sign-out, session
    // end) releases every screen's ViewModel. A rotation recreates the activity
    // and keeps them.
    DisposableEffect(stores, identity) {
        onDispose {
            if (activity?.isChangingConfigurations != true) stores.clearFor(identity)
        }
    }
    return stores
}

/**
 * Drops the stores and saved UI state of every screen that left [live], also
 * the ones not composed when they left: a list hidden behind a thread on a
 * phone, or a tab that is not showing, has no composition whose onDispose
 * could do it (reselecting Chats while a thread covers Topics, for example).
 */
@Composable
internal fun PruneClosedScreens(holder: SaveableStateHolder, stores: ShellStores, live: State<Set<String>>) {
    val known = remember { HashSet<String>() }
    val current = live.value
    SideEffect {
        known += stores.keys()
        known += current
        val closed = known - current - stores.composed
        for (key in closed) {
            stores.clear(key)
            holder.removeState(key)
        }
        known -= closed
    }
}

/**
 * Hosts one route's screen: its saved UI state ([holder]) and its
 * ViewModels survive the pane being hidden, the window resizing and the
 * activity being recreated, and both are dropped once [live] no longer holds
 * its key ([routeKey] of [slot] and [route]).
 */
@Composable
internal fun RouteScope(
    route: Route,
    slot: String,
    identity: String,
    holder: SaveableStateHolder,
    stores: ShellStores,
    live: State<Set<String>>,
    content: @Composable () -> Unit,
) {
    val key = remember(route, slot) { routeKey(slot, route) }
    holder.SaveableStateProvider(key) {
        val owner = remember(key, identity) {
            object : ViewModelStoreOwner {
                override val viewModelStore: ViewModelStore = stores.storeFor(identity, key)
            }
        }
        DisposableEffect(key) {
            stores.composed += key
            onDispose {
                stores.composed -= key
                if (key !in live.value) {
                    stores.clear(key)
                    holder.removeState(key)
                }
            }
        }
        CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = content)
    }
}
