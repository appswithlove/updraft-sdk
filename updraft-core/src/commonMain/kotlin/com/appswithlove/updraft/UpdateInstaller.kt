package com.appswithlove.updraft

import kotlinx.coroutines.flow.Flow

/** Installs a build without leaving the app. The optional `updraft-sdk-installer` module provides it. */
interface UpdateInstaller {
    /** Downloads and installs the build. Cancelling the collection cancels the update. */
    fun install(buildUrl: String): Flow<UpdateState>

    /** True once, on the first call after [install] replaced the app. */
    fun consumeJustUpdated(): Boolean
}

sealed interface UpdateState {
    /** [totalBytes] is null when the server doesn't tell the size. */
    data class Downloading(val downloadedBytes: Long, val totalBytes: Long?) : UpdateState
    data object Installing : UpdateState
    data class Failed(val reason: FailureReason) : UpdateState

    enum class FailureReason { Canceled, Download, Install }
}
