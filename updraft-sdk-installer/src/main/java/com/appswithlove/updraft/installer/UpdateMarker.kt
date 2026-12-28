package com.appswithlove.updraft.installer

import android.content.Context
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat

/** Remembers which version started an update, so the new version knows it was installed by the SDK. */
internal class UpdateMarker(private val context: Context) {

    private val prefs = context.getSharedPreferences("updraft_installer", Context.MODE_PRIVATE)

    // commit, not apply: the process is about to be replaced.
    fun set() = prefs.edit(commit = true) { putLong(KEY_UPDATED_FROM, versionCode()) }

    fun isJustUpdated(): Boolean = prefs.contains(KEY_UPDATED_FROM) && versionCode() > prefs.getLong(KEY_UPDATED_FROM, 0)

    fun consume(): Boolean = isJustUpdated().also { updated ->
        if (updated) prefs.edit { remove(KEY_UPDATED_FROM) }
    }

    private fun versionCode() =
        PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))

    private companion object {
        const val KEY_UPDATED_FROM = "updated_from"
    }
}
