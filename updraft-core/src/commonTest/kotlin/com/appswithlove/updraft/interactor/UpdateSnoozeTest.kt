package com.appswithlove.updraft.interactor

import com.appswithlove.updraft.platform.KeyValueStore
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class UpdateSnoozeTest {

    private val store = object : KeyValueStore {
        val strings = mutableMapOf<String, String>()
        override fun getBoolean(key: String, default: Boolean) = default
        override fun putBoolean(key: String, value: Boolean) = Unit
        override fun getString(key: String) = strings[key]
        override fun putString(key: String, value: String) { strings[key] = value }
    }
    private var now = Instant.parse("2026-12-28T12:00:00Z")
    private val snooze = UpdateSnooze(store) { now }

    @Test
    fun endsAfterADay() {
        assertFalse(snooze.isSnoozed("7"))
        snooze.snooze("7")
        now += 23.hours
        assertTrue(snooze.isSnoozed("7"))
        now += 1.hours
        assertFalse(snooze.isSnoozed("7"))
    }

    @Test
    fun appliesToOneVersionOnly() {
        snooze.snooze("7")
        assertFalse(snooze.isSnoozed("8"))
    }

    @Test
    fun worksWithoutVersion() {
        snooze.snooze(null)
        assertTrue(snooze.isSnoozed(null))
    }
}
