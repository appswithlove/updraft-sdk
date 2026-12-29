package com.appswithlove.updraft.android

import android.app.Activity
import android.os.Build
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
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
import com.appswithlove.updraft.ui.dialogs.AnimatedCard
import com.appswithlove.updraft.ui.dialogs.CardVisibility
import com.appswithlove.updraft.ui.dialogs.FeedbackDisabledCard
import com.appswithlove.updraft.ui.dialogs.FeedbackHintCard
import com.appswithlove.updraft.ui.dialogs.UpdateCard
import com.appswithlove.updraft.ui.dialogs.UpdateInstalledCard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Puts the update card and short messages into the activity the user sees, above the app's content and only as tall as
 * the card, so the app stays usable. The update runs in [scope] and survives screen changes.
 */
internal class CardHost(private val scope: CoroutineScope) {

    private sealed interface Content {
        data class Available(val event: UpdraftEvent.UpdateAvailable) : Content
        data class Installed(val version: String) : Content
        data object FeedbackHint : Content
        data object FeedbackDisabled : Content
    }

    private var content by mutableStateOf<Content?>(null)
    private var state by mutableStateOf<UpdateState?>(null)
    private var cardVisibility = CardVisibility()
    private var installJob: Job? = null
    private var hideJob: Job? = null
    private var container: FrameLayout? = null

    fun start() = CurrentActivityManager.addListener { activity ->
        hideJob?.cancel()
        // Leaving the screen cuts the exit animation short, so it doesn't continue on the next one.
        if (!cardVisibility.isShown) remove()
        if (activity == null || activity.isUpdraftScreen()) return@addListener
        if (Updraft.updateInstaller?.consumeJustUpdated() == true) {
            content = currentAppInfo().let { Content.Installed("${it.versionName} (${it.versionCode})") }
            cardVisibility.show()
        }
        if (content != null) attach(activity)
    }

    fun show(event: UpdraftEvent.UpdateAvailable) {
        if (installJob?.isActive == true) return
        state = null
        present(Content.Available(event))
    }

    fun showFeedbackHint() = presentIfFree(Content.FeedbackHint)

    fun showFeedbackDisabled() = presentIfFree(Content.FeedbackDisabled)

    // News about updates goes first. The wait keeps this message from flashing up right before it.
    private fun presentIfFree(message: Content) {
        scope.launch {
            delay(UPDATE_CHECK_MS)
            if (content !is Content.Available && content !is Content.Installed) present(message)
        }
    }

    private fun present(new: Content) {
        content = new
        cardVisibility.show()
        CurrentActivityManager.current?.takeUnless { it.isUpdraftScreen() }?.let(::attach)
    }

    // Runs only while the card is visible: it stops on pause and starts again on resume.
    private fun hideMessageSoon() {
        hideJob?.cancel()
        if (content is Content.Available) return
        hideJob = scope.launch {
            delay(MESSAGE_VISIBLE_MS)
            hide()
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
        cardVisibility.hide()
        if (container == null) remove()
    }

    private fun remove() {
        cardVisibility = CardVisibility()
        content = null
        state = null
        detach()
    }

    private fun attach(activity: Activity) {
        hideMessageSoon()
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
        view.addView(
            ComposeView(activity).apply {
                setContent {
                    AnimatedCard(cardVisibility, onEnter = { vibrateForUpdate(this) }, onHidden = ::remove) { Card(icon) }
                }
            },
        )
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

    // Follows the touch feedback setting of the device and needs no permission.
    private fun vibrateForUpdate(view: View) {
        if (content !is Content.Available) return
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // Chosen for its feel: a double click, easier to notice than the single click of CONFIRM.
                HapticFeedbackConstants.REJECT
            } else {
                HapticFeedbackConstants.LONG_PRESS
            },
        )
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

            Content.FeedbackHint -> FeedbackHintCard(onClose = ::hide)

            Content.FeedbackDisabled -> FeedbackDisabledCard(onClose = ::hide)

            null -> Unit
        }
    }

    private fun Activity.isUpdraftScreen() = this is UpdraftFeedbackActivity

    private companion object {
        const val MESSAGE_VISIBLE_MS = 5_000L
        const val UPDATE_CHECK_MS = 1_000L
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
