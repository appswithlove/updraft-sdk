package com.appswithlove.updraft.android

import android.app.Activity
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.appswithlove.updraft.UpdateState
import com.appswithlove.updraft.Updraft
import com.appswithlove.updraft.UpdraftEvent
import com.appswithlove.updraft.platform.CurrentActivityManager
import com.appswithlove.updraft.platform.currentAppInfo
import com.appswithlove.updraft.ui.dialogs.UpdateCard
import com.appswithlove.updraft.ui.dialogs.UpdateInstalledCard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Puts the update card into the activity the user sees, above the app's content and only as tall as
 * the card, so the app stays usable. The update runs in [scope] and survives screen changes.
 */
internal class UpdateCardHost(private val scope: CoroutineScope) {

    private sealed interface Content {
        data class Available(val event: UpdraftEvent.UpdateAvailable) : Content
        data class Installed(val version: String) : Content
    }

    private var content by mutableStateOf<Content?>(null)
    private var state by mutableStateOf<UpdateState?>(null)
    private var installJob: Job? = null
    private var hideInstalledJob: Job? = null
    private var container: FrameLayout? = null

    fun start() = CurrentActivityManager.addListener { activity ->
        hideInstalledJob?.cancel()
        if (activity == null || activity.isUpdraftScreen()) return@addListener
        if (Updraft.updateInstaller?.consumeJustUpdated() == true) {
            content = currentAppInfo().let { Content.Installed("${it.versionName} (${it.versionCode})") }
        }
        if (content != null) attach(activity)
        if (content is Content.Installed) hideInstalledSoon()
    }

    fun show(event: UpdraftEvent.UpdateAvailable) {
        if (installJob?.isActive == true) return
        state = null
        content = Content.Available(event)
        CurrentActivityManager.current?.takeUnless { it.isUpdraftScreen() }?.let(::attach)
    }

    // Starts again on every resume, so the card doesn't run out behind the feedback hint.
    private fun hideInstalledSoon() {
        hideInstalledJob = scope.launch {
            delay(INSTALLED_VISIBLE_MS)
            if (content is Content.Installed) hide()
        }
    }

    private fun install(event: UpdraftEvent.UpdateAvailable) {
        installJob = scope.launch { Updraft.installUpdate(event).collect { state = it } }
    }

    private fun cancelInstall() {
        installJob?.cancel()
        installJob = null
        state = null
    }

    private fun hide() {
        content = null
        state = null
        detach()
    }

    private fun attach(activity: Activity) {
        val parent = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        if (container?.parent === parent) return
        detach()
        val icon = runCatching { activity.applicationInfo.loadIcon(activity.packageManager).toBitmap().asImageBitmap() }
            .getOrNull()
        // The extra FrameLayout keeps ComponentActivity.setContent from mistaking this for its own view.
        val view = FrameLayout(activity)
        if (parent.findViewTreeLifecycleOwner() == null || parent.findViewTreeSavedStateRegistryOwner() == null) {
            val owner = PlainActivityOwner()
            view.setViewTreeLifecycleOwner(owner)
            view.setViewTreeSavedStateRegistryOwner(owner)
        }
        view.addView(ComposeView(activity).apply { setContent { Card(icon) } })
        parent.addView(
            view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )
        container = view
    }

    private fun detach() {
        container?.let { (it.parent as? ViewGroup)?.removeView(it) }
        container = null
    }

    @Composable
    private fun Card(icon: ImageBitmap?) {
        when (val current = content) {
            is Content.Available -> UpdateCard(
                event = current.event,
                state = state,
                canInstall = Updraft.canInstallUpdate(current.event),
                appIcon = icon,
                onInstall = { install(current.event) },
                onOpen = {
                    Updraft.openUpdateUrl(current.event.url)
                    hide()
                },
                onLater = {
                    Updraft.snoozeUpdate(current.event)
                    hide()
                },
                onCancel = ::cancelInstall,
            )

            is Content.Installed -> UpdateInstalledCard(current.version, icon)

            null -> Unit
        }
    }

    private fun Activity.isUpdraftScreen() = this is UpdraftFeedbackActivity || this is UpdraftOverlayActivity

    private companion object {
        const val INSTALLED_VISIBLE_MS = 4_000L
    }
}

/** Compose needs these owners, and a plain [Activity] has none. */
private class PlainActivityOwner : SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val controller = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry get() = controller.savedStateRegistry

    init {
        controller.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }
}
