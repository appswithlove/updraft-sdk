package com.appswithlove.updraft

import com.appswithlove.updraft.api.UpdraftApi
import com.appswithlove.updraft.api.UpdraftApiContract
import com.appswithlove.updraft.interactor.CheckFeedbackEnabledInteractor
import com.appswithlove.updraft.interactor.CheckUpdateInteractor
import com.appswithlove.updraft.interactor.UpdateSnooze
import com.appswithlove.updraft.platform.KeyValueStore
import com.appswithlove.updraft.platform.ScreenshotGrabber
import com.appswithlove.updraft.platform.ShakeDetector
import com.appswithlove.updraft.platform.createAppForegroundObserver
import com.appswithlove.updraft.platform.createKeyValueStore
import com.appswithlove.updraft.platform.createScreenshotGrabber
import com.appswithlove.updraft.platform.createShakeDetector
import com.appswithlove.updraft.platform.currentAppInfo
import com.appswithlove.updraft.platform.currentNavigationStack
import com.appswithlove.updraft.platform.isManagedInstall
import com.appswithlove.updraft.platform.openUrl
import kotlin.experimental.ExperimentalObjCRefinement
import kotlin.native.HiddenFromObjC
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch

internal class UpdraftController(
    private val settings: UpdraftSettings,
    private val api: UpdraftApiContract,
    store: KeyValueStore,
    private val scope: CoroutineScope,
    private val navigationStackSource: () -> String = { "" },
    private val isManagedInstall: () -> Boolean = { false },
) {
    private val checkUpdateInteractor = CheckUpdateInteractor(api)
    private val checkFeedbackInteractor = CheckFeedbackEnabledInteractor(api, store)
    private val updateSnooze = UpdateSnooze(store)

    private val _events = MutableSharedFlow<UpdraftEvent>(extraBufferCapacity = 16)
    private val pendingEvents = Channel<UpdraftEvent>(capacity = 32, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /**
     * Events published while nobody is subscribed yet (typically during a slow cold start, before the
     * platform UI host starts collecting) are buffered and handed to the first subscriber. A plain
     * SharedFlow without replay would drop them.
     */
    val events: SharedFlow<UpdraftEvent> = _events.onSubscription { drainPending { emit(it) } }

    // Send first, then check: a subscriber that appears between the two steps drains the channel
    // itself in onSubscription, so the event is delivered exactly once either way.
    private fun publish(event: UpdraftEvent) {
        pendingEvents.trySend(event)
        if (_events.subscriptionCount.value > 0) drainPending { _events.tryEmit(it) }
    }

    private inline fun drainPending(deliver: (UpdraftEvent) -> Unit) {
        while (true) {
            val event = pendingEvents.tryReceive().getOrNull() ?: break
            deliver(event)
        }
    }

    private fun logError(message: String, cause: Throwable) {
        if (settings.shouldShowErrors()) println("Updraft: $message: $cause")
    }

    private var updateAlertShown = false
    private var feedbackHintShown = false
    private var pendingScreenshot: ByteArray? = null
    private var pendingNavigationStack: String? = null

    var feedbackUiPresenter: FeedbackUiPresenter? = null

    fun onForeground() {
        checkForUpdate(ignoreSnooze = false)
        if (settings.feedbackEnabled) checkFeedbackEnabled()
    }

    /** Follows the last answer from Updraft, also while offline. */
    fun shakeOpensFeedback(): Boolean = checkFeedbackInteractor.wasEnabled()

    fun checkForUpdate(ignoreSnooze: Boolean = true) {
        scope.launch {
            try {
                if (isManagedInstall()) {
                    if (settings.logLevel == LogLevel.Debug) {
                        println("Updraft: no update check, an MDM or a store updates this app")
                    }
                    return@launch
                }
                val result = checkUpdateInteractor.checkUpdate()
                val url = result.url
                val snoozed = !ignoreSnooze && updateSnooze.isSnoozed(result.version)
                if (result.showAlert && url != null && !updateAlertShown && !snoozed) {
                    updateAlertShown = true
                    publish(
                        UpdraftEvent.UpdateAvailable(
                            url = url,
                            version = result.version,
                            yourVersion = result.yourVersion,
                            createAt = result.createAt,
                            buildUrl = result.buildUrl,
                            whatsNew = result.whatsNew,
                        ),
                    )
                }
            } catch (t: Throwable) {
                logError("update check failed", t)
                publish(UpdraftEvent.Error(t))
            }
        }
    }

    fun snoozeUpdate(event: UpdraftEvent.UpdateAvailable) {
        updateSnooze.snooze(event.version)
        // From here on the snooze decides, so a long-running app reminds again as well.
        updateAlertShown = false
    }

    fun installUpdate(event: UpdraftEvent.UpdateAvailable, installer: UpdateInstaller): Flow<UpdateState> = flow {
        // The link can expire while the prompt is open, so get a new one.
        val freshUrl = try {
            api.getLastVersion().buildUrl
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            logError("could not refresh the build link", t)
            null
        }
        emitAll(installer.install(freshUrl?.ifBlank { null } ?: checkNotNull(event.buildUrl)))
    }

    private fun showFeedbackHint() {
        if (!settings.showFeedbackAlert || feedbackHintShown) return
        feedbackHintShown = true
        publish(UpdraftEvent.ShowFeedbackHint)
    }

    private fun checkFeedbackEnabled() {
        scope.launch {
            try {
                val result = checkFeedbackInteractor.run()
                if (result.isFeedbackEnabled) {
                    showFeedbackHint()
                } else {
                    if (result.showAlert) publish(UpdraftEvent.FeedbackDisabled)
                    publish(UpdraftEvent.CloseFeedback)
                }
            } catch (t: Throwable) {
                logError("feedback-enabled check failed", t)
                publish(UpdraftEvent.Error(t))
            }
        }
    }

    fun onFeedbackTriggered(screenshotPng: ByteArray?) {
        pendingScreenshot = screenshotPng
        pendingNavigationStack = navigationStackSource()
        val presenter = feedbackUiPresenter
        if (presenter != null) {
            presenter.presentFeedback(screenshotPng)
        } else {
            publish(UpdraftEvent.FeedbackRequested)
        }
    }

    fun takePendingScreenshot(): ByteArray? {
        val screenshot = pendingScreenshot
        pendingScreenshot = null
        return screenshot
    }

    fun sendFeedback(screenshotPng: ByteArray, type: FeedbackType, description: String, email: String): Flow<Double> {
        val navigationStack = pendingNavigationStack ?: navigationStackSource()
        pendingNavigationStack = null
        return api.sendFeedback(screenshotPng, type, description, email, navigationStack)
    }
}

object Updraft {
    private var controller: UpdraftController? = null
    private var currentSettings: UpdraftSettings? = null
    private var shakeDetector: ShakeDetector? = null
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var feedbackJob: Job? = null
    private val started = CompletableDeferred<Unit>()

    val settings: UpdraftSettings
        get() = checkNotNull(currentSettings) { "Must call Updraft.start() first" }

    val events: SharedFlow<UpdraftEvent>
        get() = requireController().events

    /** Suspends until [start] was called. From then on [events] is available. */
    @InternalUpdraftApi
    @OptIn(ExperimentalObjCRefinement::class)
    @HiddenFromObjC
    suspend fun awaitStart() = started.await()

    /**
     * Optional hook to report the app's navigation stack with feedback uploads,
     * captured when feedback is triggered (e.g. on shake). Return screen names
     * from your navigation library, ordered root to top. When null, the SDK
     * falls back to the platform default: the activity stack on Android, the
     * view controller chain on iOS.
     */
    var navigationStackProvider: (() -> List<String>)? = null

    /**
     * Optional hook to replace the SDK's screenshot capture. Called on the main
     * thread when feedback is triggered. Return null to open feedback without a
     * screenshot. When null, the SDK uses the platform default (PixelCopy of the
     * current window on Android 7+, View.draw on Android 6, the key window on iOS). Exceptions are caught
     * and treated as "no screenshot".
     */
    var screenshotGrabber: ScreenshotGrabber? = null

    /**
     * Installs updates without leaving the app. Set by the `updraft-sdk-installer` module; without it
     * the update prompt opens the download page.
     */
    var updateInstaller: UpdateInstaller? = null

    private fun resolveNavigationStack(): String {
        if (currentSettings?.sendNavigationStack != true) return ""
        return navigationStackProvider?.invoke()?.joinToString(", ") ?: currentNavigationStack()
    }

    /**
     * Initializes the SDK. With [UpdraftSettings.storeRelease] set, only the manual API stays
     * active: no shake-to-feedback and no automatic update checks on foreground.
     */
    fun start(settings: UpdraftSettings) {
        if (controller != null) return
        currentSettings = settings
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val api = UpdraftApi(settings, currentAppInfo())
        val store = createKeyValueStore(CheckFeedbackEnabledInteractor.STORE_NAME)
        val newController = UpdraftController(settings, api, store, scope, ::resolveNavigationStack, ::isManagedInstall)
        controller = newController
        started.complete(Unit)

        // Store builds: no shake detector and no automatic update checks. Updraft.events stays
        // subscribable so platform hosts that auto-wire keep working.
        if (settings.storeRelease) return

        if (settings.feedbackEnabled) {
            // The detector pauses itself after a shake, so an ignored one has to resume it.
            val detector = createShakeDetector {
                if (newController.shakeOpensFeedback()) showFeedback() else shakeDetector?.setEnabled(true)
            }
            shakeDetector = detector
            detector.start()
        }
        createAppForegroundObserver(
            onForeground = { newController.onForeground() },
            onBackground = { },
        ).start()
    }

    fun checkForUpdate() = requireController().checkForUpdate()

    /**
     * Captures a screenshot and opens the feedback UI. Returns immediately; the
     * capture completes asynchronously on the main thread without blocking it.
     */
    fun showFeedback() {
        val controller = requireController()
        if (feedbackJob?.isActive == true) return
        val grabber = screenshotGrabber ?: createScreenshotGrabber()
        feedbackJob = mainScope.launch {
            val screenshot = captureScreenshotOrNull(grabber) { message ->
                if (currentSettings?.shouldShowErrors() == true) println("Updraft: $message")
            }
            controller.onFeedbackTriggered(screenshot)
        }
    }

    fun sendFeedback(screenshotPng: ByteArray, type: FeedbackType, description: String, email: String): Flow<Double> =
        requireController().sendFeedback(screenshotPng, type, description, email)

    fun openUpdateUrl(url: String) = openUrl(url)

    /** True when [installUpdate] can install this update, false when only [openUpdateUrl] can. */
    fun canInstallUpdate(event: UpdraftEvent.UpdateAvailable): Boolean =
        updateInstaller != null && event.buildUrl != null

    /** Downloads and installs the update. Requires [canInstallUpdate]. */
    fun installUpdate(event: UpdraftEvent.UpdateAvailable): Flow<UpdateState> =
        requireController().installUpdate(event, checkNotNull(updateInstaller) { "No update installer" })

    /** Hides the prompt for this version for a day. [checkForUpdate] still shows it. */
    fun snoozeUpdate(event: UpdraftEvent.UpdateAvailable) = requireController().snoozeUpdate(event)

    fun setFeedbackUiPresenter(presenter: FeedbackUiPresenter?) {
        requireController().feedbackUiPresenter = presenter
    }

    fun onFeedbackUiClosed() {
        shakeDetector?.setEnabled(true)
    }

    /**
     * Returns the screenshot captured for the pending feedback request, once.
     * Call from your feedback UI host when handling [UpdraftEvent.FeedbackRequested].
     */
    fun takePendingScreenshot(): ByteArray? = requireController().takePendingScreenshot()

    private fun requireController(): UpdraftController =
        checkNotNull(controller) { "Must call Updraft.start() first" }
}

/** A failed screenshot must never crash the host app: feedback opens without one instead. */
internal suspend fun captureScreenshotOrNull(grabber: ScreenshotGrabber, logError: (String) -> Unit): ByteArray? =
    try {
        grabber.capturePng()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        logError("screenshot capture failed, opening feedback without one: $e")
        null
    }
