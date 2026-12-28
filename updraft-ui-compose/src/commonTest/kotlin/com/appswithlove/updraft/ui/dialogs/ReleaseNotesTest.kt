package com.appswithlove.updraft.ui.dialogs

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReleaseNotesTest {

    @Test
    fun bullets_becomeAList() {
        assertEquals(
            ReleaseNotes(listOf("Faster start", "Fixed login", "Dark mode"), isList = true),
            parseReleaseNotes("- Faster start\r\n\n* Fixed login\n• Dark mode"),
        )
    }

    @Test
    fun commitMessage_staysText() {
        assertEquals(
            ReleaseNotes(listOf("Fix login", "- on tablets"), isList = false),
            parseReleaseNotes("Fix login\n\n- on tablets"),
        )
    }

    @Test
    fun leadingHyphenInText_isNoBullet() {
        assertEquals(ReleaseNotes(listOf("-5% battery use"), isList = false), parseReleaseNotes("-5% battery use"))
    }

    @Test
    fun blank_isNull() {
        assertNull(parseReleaseNotes(null))
        assertNull(parseReleaseNotes(" \n "))
    }
}
