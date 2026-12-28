package com.appswithlove.updraft

sealed interface UpdraftEvent {
    /** [version] and [yourVersion] are build numbers. */
    data class UpdateAvailable(
        val url: String,
        val version: String?,
        val yourVersion: String?,
        val createAt: String?,
        val buildUrl: String? = null,
        val whatsNew: String? = null,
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
