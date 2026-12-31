package com.appswithlove.updraft.android

import android.app.Application
import android.os.Looper
import com.appswithlove.updraft.Updraft
import com.appswithlove.updraft.UpdraftSettings
import com.appswithlove.updraft.platform.ScreenshotGrabber
import com.appswithlove.updraft.platform.UpdraftCoreInitializer
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * [Updraft] and [UpdraftAndroid] keep their state for the whole process. Robolectric loads them anew
 * for each Android version, so every test needs its own `sdk`.
 */
@RunWith(RobolectricTestRunner::class)
class UpdraftAndroidTest {

    private val app: Application = RuntimeEnvironment.getApplication()
    private val mainLooper = shadowOf(Looper.getMainLooper())

    @Test
    @Config(sdk = [34])
    fun startAfterInitializer_runsNothingUntilStart() {
        UpdraftCoreInitializer().create(app)
        UpdraftSdkInitializer().create(app)

        mainLooper.idleFor(Duration.ofSeconds(10))
        assertEquals(Duration.ZERO, mainLooper.nextScheduledTaskTime, "work is scheduled without start()")

        start()
        assertFeedbackOpensOnce()

        start()
        assertFeedbackOpensOnce()
    }

    @Test
    @Config(sdk = [35])
    fun startBeforeInitializer_deliversEvents() {
        UpdraftCoreInitializer().create(app)
        start()
        Updraft.showFeedback()
        mainLooper.idle()

        UpdraftSdkInitializer().create(app)
        mainLooper.idle()

        assertNotNull(shadowOf(app).nextStartedActivity, "the event from before the initializer got lost")
        assertFeedbackOpensOnce()
    }

    // A store build does no network calls, but still delivers events.
    private fun start() {
        Updraft.screenshotGrabber = ScreenshotGrabber { null }
        Updraft.start(UpdraftSettings(appKey = "app", sdkKey = "sdk", storeRelease = true))
    }

    private fun assertFeedbackOpensOnce() {
        Updraft.showFeedback()
        mainLooper.idle()
        assertEquals(
            UpdraftFeedbackActivity::class.java.name,
            shadowOf(app).nextStartedActivity?.component?.className,
        )
        assertNull(shadowOf(app).nextStartedActivity)
    }
}
