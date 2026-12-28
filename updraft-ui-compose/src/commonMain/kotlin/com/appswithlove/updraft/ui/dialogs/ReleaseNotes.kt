package com.appswithlove.updraft.ui.dialogs

/** [isList] when every line is a bullet, as opposed to running text such as a commit message. */
internal data class ReleaseNotes(val lines: List<String>, val isList: Boolean)

private val Bullet = Regex("^[-*•]\\s+")

internal fun parseReleaseNotes(text: String?): ReleaseNotes? {
    val lines = text.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.isEmpty()) return null
    val isList = lines.all { Bullet.containsMatchIn(it) }
    return ReleaseNotes(if (isList) lines.map { it.replace(Bullet, "") } else lines, isList)
}
