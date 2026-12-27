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
 * Rock-solid Android 14/15/16 InputMethodService Lifecycle/SavedState/ViewModel host for ComposeView.
 * Attaches all ViewTree owners onto both the IME Window decorView and ComposeView,
 * strictly performs SavedStateRegistry attach+restore in INITIALIZED state, and toggles cleanly between
 * CREATED <-> RESUMED so background animation frame clocks consume zero battery when hidden.
 */
class ImeComposeLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()
    private var attachedDecorView: View? = null

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun attachTo(decorView: View?, composeView: ComposeView) {
        if (lifecycleRegistry.currentState == Lifecycle.State.INITIALIZED) {
            savedStateController.performAttach()
            savedStateController.performRestore(null)
            lifecycleRegistry.currentState = Lifecycle.State.CREATED
        }
        decorView?.let { dv ->
            attachedDecorView = dv
            dv.setViewTreeLifecycleOwner(this)
            dv.setViewTreeViewModelStoreOwner(this)
            dv.setViewTreeSavedStateRegistryOwner(this)
        }
        composeView.setViewTreeLifecycleOwner(this)
        composeView.setViewTreeViewModelStoreOwner(this)
        composeView.setViewTreeSavedStateRegistryOwner(this)
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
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
        attachedDecorView?.let { dv ->
            dv.setViewTreeLifecycleOwner(null)
            dv.setViewTreeViewModelStoreOwner(null)
            dv.setViewTreeSavedStateRegistryOwner(null)
        }
        attachedDecorView = null
        if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
            lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        }
        store.clear()
    }
}
