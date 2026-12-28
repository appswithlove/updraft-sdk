package com.appswithlove.updraft.installer

import android.content.Context
import androidx.startup.Initializer
import com.appswithlove.updraft.Updraft
import com.appswithlove.updraft.platform.CurrentActivityManager
import com.appswithlove.updraft.platform.UpdraftCoreInitializer

class InstallerInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        val appContext = context.applicationContext
        Updraft.updateInstaller = SessionUpdateInstaller(appContext)
        // Newer Android versions reopen the app after an update; the notification is pointless then.
        CurrentActivityManager.addListener { activity ->
            if (activity != null) AppUpdatedReceiver.cancelNotification(appContext)
        }
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = listOf(UpdraftCoreInitializer::class.java)
}
