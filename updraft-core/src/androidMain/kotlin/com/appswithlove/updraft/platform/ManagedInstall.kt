package com.appswithlove.updraft.platform

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.Build
import android.os.UserManager
import androidx.core.content.getSystemService

private const val PLAY_STORE = "com.android.vending"

private val INSTALL_RESTRICTIONS = listOf(
    UserManager.DISALLOW_INSTALL_APPS,
    UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
    "no_install_unknown_sources_globally", // UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY, API 29
)

// When Android gives no answer, a prompt too many is better than a missed update.
actual fun isManagedInstall(): Boolean = runCatching {
    val context = UpdraftContext.application
    val users = context.getSystemService<UserManager>()
    val admins = context.getSystemService<DevicePolicyManager>()?.activeAdmins.orEmpty()
    isManagedInstall(
        installer = context.installerPackage(),
        ownPackage = context.packageName,
        adminPackages = admins.map { it.packageName },
        installsBlocked = INSTALL_RESTRICTIONS.any { users?.hasUserRestriction(it) == true },
    )
}.getOrDefault(false)

/**
 * An MDM installs apps itself as device admin, or through Google Play. Apps from Updraft come from the
 * system's package installer, from the app itself (`updraft-sdk-installer`), or from adb (no installer).
 */
internal fun isManagedInstall(
    installer: String?,
    ownPackage: String,
    adminPackages: List<String>,
    installsBlocked: Boolean,
): Boolean = installsBlocked || installer == PLAY_STORE || (installer != ownPackage && installer in adminPackages)

private fun Context.installerPackage(): String? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
    packageManager.getInstallSourceInfo(packageName).installingPackageName
} else {
    @Suppress("DEPRECATION")
    packageManager.getInstallerPackageName(packageName)
}
