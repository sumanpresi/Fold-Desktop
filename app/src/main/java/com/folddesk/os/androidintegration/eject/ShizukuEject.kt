package com.folddesk.os.androidintegration.eject

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Ejects (unmounts) a USB drive or SD card right from FoldDesk, the way FoldFiles does. Android lets only
 * system apps unmount storage; Shizuku (a free app the user starts with Wireless debugging) lends FoldDesk
 * the rights of ADB's shell, which may. Without Shizuku, FoldDesk falls back to Android's storage page.
 */
object ShizukuEject {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST = 4711

    /** Answers of [unmount] besides "ok", "notfound" and "failed:<why>". */
    const val NOT_INSTALLED = "not-installed"
    const val NOT_RUNNING = "not-running"
    const val OLD = "old"
    const val DENIED = "denied"

    /** Answers meaning Shizuku can't eject now, so FoldDesk's own helper ([AdbEject]) may try instead. */
    val UNAVAILABLE = setOf(NOT_INSTALLED, NOT_RUNNING, OLD, DENIED)

    /**
     * Blocks (call it off the main thread). Answers "ok", "not-installed", "not-running", "old",
     * "denied", "notfound" or "failed:<why>".
     */
    fun unmount(ctx: Context, uuid: String): String {
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) return if (isInstalled(ctx)) NOT_RUNNING else NOT_INSTALLED
        if (Shizuku.isPreV11()) return OLD
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            if (Shizuku.shouldShowRequestPermissionRationale()) return DENIED // "Deny and don't ask again"
            val answered = CountDownLatch(1)
            val result = AtomicInteger(PackageManager.PERMISSION_DENIED)
            val l = Shizuku.OnRequestPermissionResultListener { code, grant ->
                if (code == REQUEST) {
                    result.set(grant)
                    answered.countDown()
                }
            }
            Shizuku.addRequestPermissionResultListener(l)
            try {
                Shizuku.requestPermission(REQUEST)
                answered.await(90, TimeUnit.SECONDS)
            } finally {
                Shizuku.removeRequestPermissionResultListener(l)
            }
            if (result.get() != PackageManager.PERMISSION_GRANTED) return DENIED
        }

        val args = Shizuku.UserServiceArgs(ComponentName(ctx.packageName, EjectService::class.java.name))
            .daemon(false)
            .processNameSuffix("eject")
            .tag("folddesk-eject")
            .version(versionCode(ctx))
        val service = AtomicReference<IBinder?>(null)
        val connected = CountDownLatch(1)
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder != null && binder.pingBinder()) service.set(binder)
                connected.countDown()
            }

            override fun onServiceDisconnected(name: ComponentName?) {}
        }
        Shizuku.bindUserService(args, conn)
        try {
            connected.await(20, TimeUnit.SECONDS)
            val b = service.get() ?: return "failed:Shizuku did not start the eject helper"
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(EjectService.DESCRIPTOR)
                data.writeString(uuid)
                b.transact(EjectService.UNMOUNT, data, reply, 0)
                reply.readException()
                return reply.readString() ?: "failed:no answer"
            } finally {
                data.recycle()
                reply.recycle()
            }
        } catch (e: RemoteException) {
            return "failed:the eject helper stopped"
        } finally {
            try {
                Shizuku.unbindUserService(args, conn, true)
            } catch (_: RuntimeException) {
                // Shizuku already gone
            }
        }
    }

    fun isInstalled(ctx: Context): Boolean = try {
        ctx.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    /** Opens Shizuku (to start it), or its download page when it is not installed. */
    fun openShizuku(ctx: Context) {
        val i = ctx.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
            ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }

    /** Pushes everything written onto the drives (the system's "sync"), as FoldFiles does before ejecting. */
    fun flush(): Boolean = runCatching {
        val p = ProcessBuilder("sync").redirectErrorStream(true).start()
        val done = p.waitFor(60, TimeUnit.SECONDS) && p.exitValue() == 0
        if (!done) p.destroy()
        done
    }.getOrDefault(false)

    /** A short line for the sheet when FoldDesk could not eject by itself (null: nothing to add). */
    fun tipFor(reason: String): String? = when {
        reason == NOT_INSTALLED || reason == NOT_RUNNING || reason == AdbEject.NOT_PAIRED ->
            "Tip: set up \"Eject without Shizuku\" once (a pairing code from Wireless debugging) and FoldDesk will eject drives itself, also after a restart."
        reason == AdbEject.NO_WIFI -> "FoldDesk ejects by itself only on Wi-Fi (Android's Wireless debugging needs it), so Android's page opened instead."
        reason == AdbEject.WIRELESS_DEBUGGING_OFF -> "Wireless debugging is off and FoldDesk may not switch it on. Turn it on, or pair again, so FoldDesk can eject by itself."
        reason == DENIED -> "Shizuku permission was not given to FoldDesk, so Android's page opened instead."
        reason == OLD -> "Tip: update Shizuku so FoldDesk can eject drives itself."
        reason == "notfound" -> "Shizuku could not find this drive, so Android's page opened instead."
        reason.startsWith("failed:") -> "FoldDesk could not eject it (${reason.removePrefix("failed:")})."
        else -> null
    }

    /** Should the sheet offer an "Open Shizuku" button for this answer? */
    fun offersShizuku(reason: String): Boolean = reason == NOT_INSTALLED || reason == NOT_RUNNING || reason == OLD

    @Suppress("DEPRECATION")
    private fun versionCode(ctx: Context): Int = try {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() else pi.versionCode
    } catch (_: PackageManager.NameNotFoundException) {
        1
    }
}
