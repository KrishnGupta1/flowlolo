package com.flowlolo.keyboard.flowlolo

import android.view.View
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * Persistent InputMethodService Lifecycle/SavedState/ViewModel host for ComposeView.
 *
 * Crucial stability fix: Android's InputMethodService reuses the same Window `decorView` across
 * theme switches, orientation changes, and `setInputView` rebuilds, and Compose attaches a
 * `WindowRecomposer` directly onto `decorView`. Destroying or nulling the `LifecycleOwner` during
 * view rebuilds cancels `WindowRecomposer` permanently and crashes the IME on subsequent opens.
 * Therefore we keep ONE persistent owner attached across the service lifetime, transition cleanly
 * between CREATED <-> RESUMED on window show/hide, dispose each ComposeView independently via
 * DisposeOnDetachedFromWindow, and only transition to DESTROYED inside LatinIME.onDestroy().
 */
class ImeComposeLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun attachTo(decorView: View?, rootView: View?, composeView: ComposeView) {
        if (lifecycleRegistry.currentState == Lifecycle.State.DESTROYED) {
            return
        }
        if (lifecycleRegistry.currentState == Lifecycle.State.INITIALIZED) {
            savedStateController.performAttach()
            savedStateController.performRestore(null)
            lifecycleRegistry.currentState = Lifecycle.State.CREATED
        }
        decorView?.let { dv ->
            dv.setViewTreeLifecycleOwner(this)
            dv.setViewTreeViewModelStoreOwner(this)
            dv.setViewTreeSavedStateRegistryOwner(this)
        }
        rootView?.let { rv ->
            rv.setViewTreeLifecycleOwner(this)
            rv.setViewTreeViewModelStoreOwner(this)
            rv.setViewTreeSavedStateRegistryOwner(this)
        }
        composeView.setViewTreeLifecycleOwner(this)
        composeView.setViewTreeViewModelStoreOwner(this)
        composeView.setViewTreeSavedStateRegistryOwner(this)
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
    }

    fun onWindowShown() {
        val st = lifecycleRegistry.currentState
        if (st == Lifecycle.State.CREATED || st == Lifecycle.State.STARTED) {
            lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        }
    }

    fun onWindowHidden() {
        val st = lifecycleRegistry.currentState
        if (st == Lifecycle.State.RESUMED || st == Lifecycle.State.STARTED) {
            lifecycleRegistry.currentState = Lifecycle.State.CREATED
        }
    }

    fun onDestroy() {
        runCatching {
            if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED &&
                lifecycleRegistry.currentState != Lifecycle.State.INITIALIZED
            ) {
                lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
            }
        }
        store.clear()
    }
}
