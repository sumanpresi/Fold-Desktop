package com.folddesk.os.androidintegration.eject

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbAuthenticationFailedException
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.android.AdbMdns
import org.bouncycastle.asn1.ASN1Encoding
import org.bouncycastle.asn1.ASN1EncodableVector
import org.bouncycastle.asn1.ASN1Integer
import org.bouncycastle.asn1.DERBitString
import org.bouncycastle.asn1.DERNull
import org.bouncycastle.asn1.DERSequence
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.AlgorithmIdentifier
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo
import org.bouncycastle.asn1.x509.Time
import org.bouncycastle.asn1.x509.V3TBSCertificateGenerator
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * FoldDesk's own eject helper, so drives eject without the Shizuku app. It works the way Shizuku starts itself:
 * FoldDesk pairs once with Android's Wireless debugging (a 6-digit code), which gives it the rights of ADB's shell,
 * and those may run "sm unmount". Pairing also lets FoldDesk give itself WRITE_SECURE_SETTINGS, so later it can
 * switch Wireless debugging on just for the eject (and off again), even after the phone restarts.
 *
 * Needs Wi-Fi at eject time (Android runs Wireless debugging only on Wi-Fi). Everything blocks: call off the main thread.
 */
object AdbEject {
    const val NOT_PAIRED = "adb-not-paired"
    const val NO_WIFI = "adb-no-wifi"
    const val WIRELESS_DEBUGGING_OFF = "adb-off"

    private const val PREFS = "direct_eject"
    private const val KEY_PAIRED = "paired"
    private const val ADB_WIFI_ENABLED = "adb_wifi_enabled"

    fun isPaired(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_PAIRED, false)

    /** May FoldDesk switch Wireless debugging on by itself (granted over ADB at pairing)? */
    fun canSwitchWirelessDebugging(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun isOnWifi(ctx: Context): Boolean = runCatching {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }.getOrDefault(false)

    fun isWirelessDebuggingOn(ctx: Context): Boolean =
        runCatching { Settings.Global.getInt(ctx.contentResolver, ADB_WIFI_ENABLED, 0) == 1 }.getOrDefault(false)

    /** Forgets the pairing (FoldDesk side; Android lists FoldDesk under Wireless debugging › Paired devices). */
    fun forget(ctx: Context) {
        prefs(ctx).edit().putBoolean(KEY_PAIRED, false).apply()
        runCatching { Manager.get(ctx).disconnect() }
    }

    /**
     * Finds the port of Android's "Pair device with pairing code" dialog while it is open (it is announced on the
     * local network). Null if none showed up within [timeoutMs].
     */
    fun discoverPairingPort(ctx: Context, timeoutMs: Long = 8000): Int? {
        val port = AtomicInteger(-1)
        val found = CountDownLatch(1)
        val mdns = AdbMdns(ctx, AdbMdns.SERVICE_TYPE_TLS_PAIRING) { host, p ->
            if (host != null && p > 0) {
                port.set(p)
                found.countDown()
            }
        }
        mdns.start()
        try {
            found.await(timeoutMs, TimeUnit.MILLISECONDS)
        } finally {
            runCatching { mdns.stop() }
        }
        return port.get().takeIf { it > 0 }
    }

    /** Outcome of [pair]: ok, and whether FoldDesk may now switch Wireless debugging on by itself. */
    data class PairResult(val ok: Boolean, val canSwitch: Boolean, val error: String? = null)

    /** Pairs with the code shown by Android's "Pair device with pairing code" dialog. */
    fun pair(ctx: Context, code: String, port: Int): PairResult {
        val m = Manager.get(ctx)
        try {
            m.pair("127.0.0.1", port, code.trim())
        } catch (e: Throwable) {
            return PairResult(false, false, "Pairing failed. Check the code and try again (${e.javaClass.simpleName}).")
        }
        prefs(ctx).edit().putBoolean(KEY_PAIRED, true).apply()
        // While Wireless debugging is on, let FoldDesk switch it on later by itself (survives restarts).
        val granted = runCatching {
            if (!m.isConnected) m.connectTls(ctx, 15_000)
            shell(m, listOf("pm", "grant", ctx.packageName, Manifest.permission.WRITE_SECURE_SETTINGS))
            true
        }.getOrDefault(false)
        runCatching { m.disconnect() }
        return PairResult(true, granted && canSwitchWirelessDebugging(ctx))
    }

    /**
     * Unmounts the drive with file-system UUID [uuid]. Answers "ok", [NOT_PAIRED], [NO_WIFI],
     * [WIRELESS_DEBUGGING_OFF], "notfound" or "failed:<why>".
     */
    fun unmount(ctx: Context, uuid: String): String {
        if (!isPaired(ctx)) return NOT_PAIRED
        if (!isOnWifi(ctx)) return NO_WIFI
        val cr = ctx.contentResolver
        var switchedOn = false
        if (!isWirelessDebuggingOn(ctx)) {
            if (!canSwitchWirelessDebugging(ctx)) return WIRELESS_DEBUGGING_OFF
            val ok = runCatching { Settings.Global.putInt(cr, ADB_WIFI_ENABLED, 1) }.getOrDefault(false)
            if (!ok) return WIRELESS_DEBUGGING_OFF
            switchedOn = true
        }
        val m = Manager.get(ctx)
        try {
            val connected = try {
                m.isConnected || m.connectTls(ctx, 20_000) || m.isConnected
            } catch (e: AdbPairingRequiredException) {
                forget(ctx); return NOT_PAIRED
            } catch (e: AdbAuthenticationFailedException) {
                forget(ctx); return NOT_PAIRED
            } catch (e: Throwable) {
                false
            }
            if (!connected) return "failed:could not reach Wireless debugging"
            return SmVolumes.unmountWith(uuid) { shell(m, it) }
        } catch (e: Throwable) {
            return "failed:" + e.javaClass.simpleName
        } finally {
            runCatching { m.disconnect() }
            if (switchedOn) runCatching { Settings.Global.putInt(cr, ADB_WIFI_ENABLED, 0) }
        }
    }

    private fun shell(m: AbsAdbConnectionManager, cmd: List<String>): String =
        m.openStream("shell:" + cmd.joinToString(" ")).use { s ->
            s.openInputStream().use { it.readBytes().toString(Charsets.UTF_8) }
        }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** FoldDesk's ADB identity: an RSA key and self-signed certificate kept in no-backup storage. */
    private class Manager(ctx: Context) : AbsAdbConnectionManager() {
        private val key: PrivateKey
        private val cert: Certificate

        init {
            setApi(Build.VERSION.SDK_INT)
            setTimeout(20, TimeUnit.SECONDS)
            isThrowOnUnauthorised = true
            val dir = File(ctx.noBackupFilesDir, "adb").apply { mkdirs() }
            val keyFile = File(dir, "key.pk8")
            val certFile = File(dir, "cert.der")
            val loaded = runCatching {
                val k = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
                val c = certFile.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
                k to c
            }.getOrNull()
            if (loaded != null) {
                key = loaded.first
                cert = loaded.second
            } else {
                val (k, der) = newIdentity()
                keyFile.writeBytes(k.encoded)
                certFile.writeBytes(der)
                key = k
                cert = CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream())
            }
        }

        override fun getPrivateKey(): PrivateKey = key
        override fun getCertificate(): Certificate = cert
        override fun getDeviceName(): String = "FoldDesk"

        companion object {
            private val instance = AtomicReference<Manager?>(null)

            @Synchronized
            fun get(ctx: Context): Manager = instance.get() ?: Manager(ctx.applicationContext).also { instance.set(it) }

            /** A 2048-bit RSA key and a self-signed X.509 certificate (DER) for it. */
            fun newIdentity(): Pair<PrivateKey, ByteArray> {
                val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048, SecureRandom()) }.generateKeyPair()
                val name = X500Name("CN=FoldDesk")
                val now = System.currentTimeMillis()
                val sigAlg = AlgorithmIdentifier(PKCSObjectIdentifiers.sha256WithRSAEncryption, DERNull.INSTANCE)
                val tbs = V3TBSCertificateGenerator().apply {
                    setSerialNumber(ASN1Integer(BigInteger(63, SecureRandom())))
                    setIssuer(name)
                    setSubject(name)
                    setStartDate(Time(Date(now - 86_400_000L)))
                    setEndDate(Time(Date(now + 30L * 365 * 86_400_000L)))
                    setSubjectPublicKeyInfo(SubjectPublicKeyInfo.getInstance(kp.public.encoded))
                    setSignature(sigAlg)
                }.generateTBSCertificate()
                val sig = Signature.getInstance("SHA256withRSA").run {
                    initSign(kp.private)
                    update(tbs.getEncoded(ASN1Encoding.DER))
                    sign()
                }
                val v = ASN1EncodableVector().apply { add(tbs); add(sigAlg); add(DERBitString(sig)) }
                return kp.private to DERSequence(v).getEncoded(ASN1Encoding.DER)
            }
        }
    }
}
