package io.github.geiserx.tgarchive.ui.navigation

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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

    fun clearAll() {
        stores.values.forEach(ViewModelStore::clear)
        stores.clear()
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
            if (activity?.isChangingConfigurations != true) stores.clearAll()
        }
    }
    return stores
}

/**
 * Hosts one route's screen: its saved UI state ([holder]) and its
 * ViewModels survive the pane being hidden, the window resizing and the
 * activity being recreated, and both are dropped once [live] no longer holds
 * [route].
 */
@Composable
internal fun RouteScope(
    route: Route,
    slot: String,
    identity: String,
    holder: SaveableStateHolder,
    stores: ShellStores,
    live: State<Set<Route>>,
    content: @Composable () -> Unit,
) {
    val key = remember(route, slot) { slot + "/" + RouteCodec.encode(route) }
    holder.SaveableStateProvider(key) {
        val owner = remember(key, identity) {
            object : ViewModelStoreOwner {
                override val viewModelStore: ViewModelStore = stores.storeFor(identity, key)
            }
        }
        DisposableEffect(key) {
            onDispose {
                if (route !in live.value) {
                    stores.clear(key)
                    holder.removeState(key)
                }
            }
        }
        CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = content)
    }
}
