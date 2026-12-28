package com.appswithlove.updraft.installer

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import androidx.core.content.IntentCompat
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.withStarted
import com.appswithlove.updraft.UpdateInstaller
import com.appswithlove.updraft.UpdateState
import com.appswithlove.updraft.UpdateState.FailureReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

internal const val TAG = "UpdraftInstaller"

/** Streams the APK straight into a [PackageInstaller] session, so no file is left behind. */
internal class SessionUpdateInstaller(private val context: Context) : UpdateInstaller {

    // Lazy: a device without an installer would otherwise crash the app on start.
    private val installer by lazy { context.packageManager.packageInstaller }
    private val updateMarker = UpdateMarker(context)

    override fun consumeJustUpdated(): Boolean = updateMarker.consume()

    override fun install(buildUrl: String): Flow<UpdateState> = flow {
        var sessionId: Int? = null
        var step = FailureReason.Install
        try {
            emit(UpdateState.Downloading(downloadedBytes = 0, totalBytes = null))
            val id = installer.createSession(sessionParams())
            sessionId = id
            installer.openSession(id).use { session ->
                step = FailureReason.Download
                download(buildUrl, session)

                step = FailureReason.Install
                emit(UpdateState.Installing)
                // Android may ask the user to confirm, and only a visible app can show that screen.
                withContext(Dispatchers.Main) { ProcessLifecycleOwner.get().lifecycle.withStarted {} }
                updateMarker.set()
                session.commit(statusIntent(id).intentSender)
            }
            // On success the process ends here, so only failures arrive.
            emit(UpdateState.Failed(failures.filterNotNull().first { it.sessionId == id }.reason))
        } catch (e: CancellationException) {
            sessionId?.let(::abandon)
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Update failed", e)
            sessionId?.let(::abandon)
            emit(UpdateState.Failed(step))
        }
    }.conflate().flowOn(Dispatchers.IO)

    private fun sessionParams() =
        PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }

    private suspend fun FlowCollector<UpdateState>.download(buildUrl: String, session: PackageInstaller.Session) {
        val connection = URL(buildUrl).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        try {
            check(connection.responseCode == HttpURLConnection.HTTP_OK) { "HTTP ${connection.responseCode}" }
            val total = connection.getHeaderField("Content-Length")?.toLongOrNull()
            connection.inputStream.use { input ->
                session.openWrite("update.apk", 0, total ?: -1).use { output ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    var downloaded = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        emit(UpdateState.Downloading(downloaded, total))
                    }
                    session.fsync(output)
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun statusIntent(sessionId: Int): PendingIntent {
        // The system adds the status to the intent, which needs a mutable one.
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(
            context,
            sessionId,
            Intent(context, InstallStatusReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or mutable,
        )
    }

    private fun abandon(sessionId: Int) {
        // Throws when the session is already gone.
        runCatching { installer.abandonSession(sessionId) }
    }

    internal data class Failure(val sessionId: Int, val reason: FailureReason)

    internal companion object {
        private const val TIMEOUT_MS = 30_000
        private const val BUFFER_BYTES = 64 * 1024

        val failures = MutableStateFlow<Failure?>(null)
    }
}

internal class InstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> Unit

            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    ?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

            else -> {
                Log.w(TAG, "Install failed: $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                val canceled = status == PackageInstaller.STATUS_FAILURE_ABORTED
                SessionUpdateInstaller.failures.value = SessionUpdateInstaller.Failure(
                    sessionId,
                    if (canceled) FailureReason.Canceled else FailureReason.Install,
                )
            }
        }
    }
}
