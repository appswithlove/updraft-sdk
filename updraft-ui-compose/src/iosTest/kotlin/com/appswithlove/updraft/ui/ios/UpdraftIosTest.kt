package com.appswithlove.updraft.ui.ios

import com.appswithlove.updraft.Updraft
import com.appswithlove.updraft.UpdraftSettings
import kotlin.coroutines.CoroutineContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class UpdraftIosTest {

    private class CountingDispatcher : CoroutineDispatcher() {
        var runs = 0
            private set

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            runs++
            block.run()
        }
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun autoWire_runsNothingUntilStart() = runBlocking {
        val main = CountingDispatcher()
        Dispatchers.setMain(main)

        UpdraftIos.autoWire()
        delay(500)
        assertEquals(1, main.runs, "work runs without start()")

        Updraft.start(UpdraftSettings(appKey = "app", sdkKey = "sdk", storeRelease = true))
        delay(500)
        assertEquals(2, main.runs, "start() wakes the UI once")
    }
}
