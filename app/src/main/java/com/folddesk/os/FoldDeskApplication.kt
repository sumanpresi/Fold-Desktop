package com.folddesk.os

import android.app.Application
import com.folddesk.os.storage.SettingsBackup

class FoldDeskApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // A restore chosen in Settings is applied here, before the database and settings are opened.
        SettingsBackup.applyPendingRestore(this)
        com.folddesk.os.storage.DesktopCloudSnapshot.markStart(this)
    }
}
