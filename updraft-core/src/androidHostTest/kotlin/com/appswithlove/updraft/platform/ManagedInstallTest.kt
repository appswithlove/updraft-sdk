package com.appswithlove.updraft.platform

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ManagedInstallTest {

    private fun managed(installer: String?, installsBlocked: Boolean = false) = isManagedInstall(
        installer = installer,
        ownPackage = "com.app",
        adminPackages = listOf("com.mdm", "com.app"),
        installsBlocked = installsBlocked,
    )

    @Test
    fun installedByMdmOrPlayStore_isManaged() {
        assertTrue(managed("com.mdm"))
        assertTrue(managed("com.android.vending"))
    }

    @Test
    fun installedFromUpdraft_isNotManaged() {
        assertFalse(managed("com.google.android.packageinstaller"))
        assertFalse(managed("com.app"))
        assertFalse(managed(null))
    }

    @Test
    fun userMayNotInstallApps_isManaged() {
        assertTrue(managed("com.google.android.packageinstaller", installsBlocked = true))
    }
}
