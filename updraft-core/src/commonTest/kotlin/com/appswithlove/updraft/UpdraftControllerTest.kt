package com.appswithlove.updraft

import app.cash.turbine.test
import com.appswithlove.updraft.api.UpdraftApiContract
import com.appswithlove.updraft.api.response.CheckLastVersionResponse
import com.appswithlove.updraft.api.response.GetLastVersionResponse
import com.appswithlove.updraft.platform.KeyValueStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private class FakeStore : KeyValueStore {
    val map = mutableMapOf<String, Boolean>()
    override fun getBoolean(key: String, default: Boolean) = map[key] ?: default
    override fun putBoolean(key: String, value: Boolean) { map[key] = value }
    val strings = mutableMapOf<String, String>()
    override fun getString(key: String) = strings[key]
    override fun putString(key: String, value: String) { strings[key] = value }
}

private class FakeApi : UpdraftApiContract {
    var check = CheckLastVersionResponse(isNewVersion = false, isAutoupdateEnabled = false)
    var last = GetLastVersionResponse()
    var feedbackEnabled = true
    override suspend fun checkLastVersion() = check
    override suspend fun getLastVersion() = last
    override suspend fun isFeedbackEnabled() = feedbackEnabled
    override fun sendFeedback(screenshotPng: ByteArray, type: FeedbackType, description: String, email: String, navigationStack: String): Flow<Double> = emptyFlow()
}

class UpdraftControllerTest {

    private val settings = UpdraftSettings(appKey = "a", sdkKey = "s", showFeedbackAlert = true)

    @Test
    fun onForeground_updateAvailable_emitsEvent() = runTest {
        val api = FakeApi().apply {
            check = CheckLastVersionResponse(isNewVersion = true, isAutoupdateEnabled = true, version = "7")
            last = GetLastVersionResponse(updateUrl = "https://u")
            feedbackEnabled = true
        }
        val store = FakeStore().apply { map["is_feedback_enabled_property"] = true }
        val controller = UpdraftController(settings, api, store, backgroundScope)

        controller.events.test {
            controller.onForeground()
            val event = awaitItem()
            val update = assertIs<UpdraftEvent.UpdateAvailable>(event)
            assertEquals("https://u", update.url)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun managedInstall_showsNoUpdate() = runTest {
        val api = FakeApi().apply {
            check = CheckLastVersionResponse(isNewVersion = true, isAutoupdateEnabled = true, version = "7")
            last = GetLastVersionResponse(updateUrl = "https://u")
        }
        val controller = UpdraftController(settings, api, FakeStore(), this, isManagedInstall = { true })

        controller.events.test {
            controller.checkForUpdate(ignoreSnooze = false)
            controller.checkForUpdate()
            advanceUntilIdle()
            expectNoEvents()
        }
    }

    @Test
    fun onForeground_feedbackBecameDisabled_emitsFeedbackDisabled() = runTest {
        val api = FakeApi().apply { feedbackEnabled = false }
        val store = FakeStore().apply { map["is_feedback_enabled_property"] = true }
        val controller = UpdraftController(settings, api, store, backgroundScope)

        controller.events.test {
            controller.onForeground()
            assertIs<UpdraftEvent.FeedbackDisabled>(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun firstStart_showsFeedbackHintOnlyOnce() = runTest {
        val controller = UpdraftController(settings, FakeApi(), FakeStore(), this)

        controller.events.test {
            controller.onForeground()
            assertIs<UpdraftEvent.ShowFeedbackHint>(awaitItem())
            advanceUntilIdle()
            expectNoEvents()
        }
    }

    @Test
    fun feedbackDisabledInUpdraft_showsNoHint() = runTest {
        val api = FakeApi().apply { feedbackEnabled = false }
        val controller = UpdraftController(settings, api, FakeStore(), this)

        controller.events.test {
            controller.onForeground()
            assertIs<UpdraftEvent.CloseFeedback>(awaitItem())
            advanceUntilIdle()
            expectNoEvents()
        }
    }

    @Test
    fun feedbackDisabledInCode_showsNothing() = runTest {
        val settings = UpdraftSettings(appKey = "a", sdkKey = "s", feedbackEnabled = false)

        for (enabledInUpdraft in listOf(true, false)) {
            val api = FakeApi().apply { feedbackEnabled = enabledInUpdraft }
            val store = FakeStore().apply { map["is_feedback_enabled_property"] = !enabledInUpdraft }
            val controller = UpdraftController(settings, api, store, this)

            controller.events.test {
                controller.onForeground()
                advanceUntilIdle()
                expectNoEvents()
            }
        }
    }

    @Test
    fun shake_opensFeedbackOnlyWhileUpdraftAllowsIt() = runTest {
        val api = FakeApi().apply { feedbackEnabled = false }
        val controller = UpdraftController(settings, api, FakeStore(), this)
        assertFalse(controller.shakeOpensFeedback())

        api.feedbackEnabled = true
        controller.onForeground()
        advanceUntilIdle()
        assertTrue(controller.shakeOpensFeedback())

        api.feedbackEnabled = false
        controller.onForeground()
        advanceUntilIdle()
        assertFalse(controller.shakeOpensFeedback())
    }

    @Test
    fun feedbackRequested_emittedOnShakePath() = runTest {
        val controller = UpdraftController(settings, FakeApi(), FakeStore(), backgroundScope)
        controller.events.test {
            controller.onFeedbackTriggered(screenshotPng = byteArrayOf(1))
            assertIs<UpdraftEvent.FeedbackRequested>(awaitItem())
            assertEquals(1, controller.takePendingScreenshot()!!.size)
            cancelAndIgnoreRemainingEvents()
        }
    }
}

class UpdraftControllerLateSubscriberTest {

    private val settings = UpdraftSettings(appKey = "a", sdkKey = "s", showFeedbackAlert = false)

    @Test
    fun updateAvailable_emittedBeforeAnySubscriber_isDeliveredToFirstSubscriber() = runTest {
        val api = FakeApi().apply {
            check = CheckLastVersionResponse(isNewVersion = true, isAutoupdateEnabled = true, version = "7")
            last = GetLastVersionResponse(updateUrl = "https://u")
        }
        val store = FakeStore().apply { map["is_feedback_enabled_property"] = true }
        val controller = UpdraftController(settings, api, store, this)

        controller.onForeground()
        advanceUntilIdle()

        controller.events.test {
            val update = assertIs<UpdraftEvent.UpdateAvailable>(awaitItem())
            assertEquals("https://u", update.url)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun bufferedEvents_areDeliveredOnce() = runTest {
        val api = FakeApi().apply {
            check = CheckLastVersionResponse(isNewVersion = true, isAutoupdateEnabled = true)
            last = GetLastVersionResponse(updateUrl = "https://u")
        }
        val store = FakeStore().apply { map["is_feedback_enabled_property"] = true }
        val controller = UpdraftController(settings, api, store, this)

        controller.onForeground()
        advanceUntilIdle()

        controller.events.test {
            assertIs<UpdraftEvent.UpdateAvailable>(awaitItem())
            expectNoEvents()
            cancel()
        }
        controller.events.test {
            expectNoEvents()
            cancel()
        }
    }

    @Test
    fun updateCheckFailure_emitsErrorEvent() = runTest {
        val api = object : UpdraftApiContract by FakeApi() {
            override suspend fun checkLastVersion(): CheckLastVersionResponse = throw IllegalStateException("boom")
        }
        val controller = UpdraftController(settings, api, FakeStore(), this)
        controller.events.test {
            controller.checkForUpdate()
            val error = assertIs<UpdraftEvent.Error>(awaitItem())
            assertEquals("boom", error.cause.message)
            cancelAndIgnoreRemainingEvents()
        }
    }
}

class UpdraftControllerUpdateTest {

    private val settings = UpdraftSettings(appKey = "a", sdkKey = "s", showFeedbackAlert = false)
    private val store = FakeStore().apply { map["is_feedback_enabled_property"] = true }
    private val api = FakeApi().apply {
        check = CheckLastVersionResponse(isNewVersion = true, isAutoupdateEnabled = true, version = "7")
        last = GetLastVersionResponse(updateUrl = "https://u", buildUrl = "https://old.apk")
    }

    private class FakeInstaller : UpdateInstaller {
        val urls = mutableListOf<String>()
        override fun install(buildUrl: String): Flow<UpdateState> {
            urls += buildUrl
            return flowOf(UpdateState.Installing)
        }
        override fun consumeJustUpdated() = false
    }

    @Test
    fun snoozedVersion_staysQuietOnForeground_butShowsOnManualCheck() = runTest {
        val controller = UpdraftController(settings, api, store, backgroundScope)
        controller.events.test {
            controller.onForeground()
            controller.snoozeUpdate(assertIs<UpdraftEvent.UpdateAvailable>(awaitItem()))

            controller.onForeground()
            expectNoEvents()

            controller.checkForUpdate()
            assertIs<UpdraftEvent.UpdateAvailable>(awaitItem())
        }
    }

    @Test
    fun newerVersion_showsDespiteSnooze() = runTest {
        val controller = UpdraftController(settings, api, store, backgroundScope)
        controller.events.test {
            controller.onForeground()
            controller.snoozeUpdate(assertIs<UpdraftEvent.UpdateAvailable>(awaitItem()))

            api.check = api.check.copy(version = "8")
            controller.onForeground()
            assertEquals("8", assertIs<UpdraftEvent.UpdateAvailable>(awaitItem()).version)
        }
    }

    @Test
    fun installUpdate_usesFreshBuildUrl() = runTest {
        val controller = UpdraftController(settings, api, store, backgroundScope)
        val installer = FakeInstaller()
        api.last = api.last.copy(buildUrl = "https://new.apk")

        val states = controller.installUpdate(event(), installer).toList()

        assertEquals(listOf<UpdateState>(UpdateState.Installing), states)
        assertEquals(listOf("https://new.apk"), installer.urls)
    }

    @Test
    fun installUpdate_fallsBackToKnownBuildUrl_whenRefreshFails() = runTest {
        val offline = object : UpdraftApiContract by api {
            override suspend fun getLastVersion(): GetLastVersionResponse = throw IllegalStateException("offline")
        }
        val installer = FakeInstaller()

        UpdraftController(settings, offline, store, backgroundScope).installUpdate(event(), installer).toList()

        assertEquals(listOf("https://old.apk"), installer.urls)
    }

    private fun event() = UpdraftEvent.UpdateAvailable("https://u", "7", "6", null, buildUrl = "https://old.apk")
}
