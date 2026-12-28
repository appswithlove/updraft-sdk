package com.appswithlove.updraft

sealed interface UpdraftEvent {
    /** [version] is the build number, [versionName] the readable version. Older backends don't send the name. */
    data class UpdateAvailable(
        val url: String,
        val version: String?,
        val yourVersion: String?,
        val createAt: String?,
        val buildUrl: String? = null,
        val whatsNew: String? = null,
        val versionName: String? = null,
    ) : UpdraftEvent

    data object ShowFeedbackHint : UpdraftEvent
    data object FeedbackDisabled : UpdraftEvent
    data object FeedbackRequested : UpdraftEvent
    data object CloseFeedback : UpdraftEvent
    data class Error(val cause: Throwable) : UpdraftEvent
}

fun interface FeedbackUiPresenter {
    fun presentFeedback(screenshotPng: ByteArray?)
}
