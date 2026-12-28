package com.appswithlove.updraft.interactor

import com.appswithlove.updraft.platform.KeyValueStore
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** "Remind me later": keeps one version quiet for a day. A newer version shows up right away. */
@OptIn(ExperimentalTime::class)
internal class UpdateSnooze(private val store: KeyValueStore, private val now: () -> Instant) {

    constructor(store: KeyValueStore) : this(store, { Clock.System.now() })

    fun snooze(version: String?) {
        store.putString(KEY_VERSION, version.orEmpty())
        store.putString(KEY_UNTIL, (now() + DURATION).toString())
    }

    fun isSnoozed(version: String?): Boolean {
        val until = store.getString(KEY_UNTIL)?.let(Instant::parse) ?: return false
        return store.getString(KEY_VERSION) == version.orEmpty() && now() < until
    }

    private companion object {
        const val KEY_VERSION = "update_snoozed_version"
        const val KEY_UNTIL = "update_snoozed_until"
        val DURATION = 1.days
    }
}
