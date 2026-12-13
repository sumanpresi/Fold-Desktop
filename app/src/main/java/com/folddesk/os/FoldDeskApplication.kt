package com.folddesk.os

import android.app.Application
import com.folddesk.os.storage.SettingsBackup

class FoldDeskApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Save any crash so the next start can offer to send a crash report.
        com.folddesk.os.support.BugReporter.installCrashHandler(this)
        // The saved "Bug report chat" link (a tiny read), so Report a bug knows where to send from its first frame.
        com.folddesk.os.support.BugReportChat.load(this)
        // A restore chosen in Settings is applied here, before the database and settings are opened.
        SettingsBackup.applyPendingRestore(this)
        com.folddesk.os.storage.DesktopCloudSnapshot.markStart(this)
    }
}
