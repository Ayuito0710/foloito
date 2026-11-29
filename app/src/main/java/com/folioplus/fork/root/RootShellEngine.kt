package com.folioplus.fork.root

import android.app.ActivityManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.media.AudioManager
import android.media.MediaScannerConnection
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.nfc.NfcManager
import android.os.BatteryManager
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.core.content.edit
import com.folioplus.fork.core.ForkFeatureFlags
import com.mccal.folio.AuditEvent
import com.mccal.folio.BackendStatus
import com.mccal.folio.CapabilityProvider
import com.mccal.folio.FolioCapability
import com.mccal.folio.PrivilegeTier
import com.mccal.folio.RootHingeRunner
import com.mccal.folio.RootState
import com.mccal.folio.SafeMode
import com.mccal.folio.SystemBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Structured outcome of a single command executed through [SuShellSession]. */
internal data class RootExecResult(
    val success: Boolean,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean = false,
) {
    val refusedByRootManager: Boolean get() = !success && exitCode != 0 && RootHingeRunner.refusedRoot(stderr)
}

/** Injectable interactive root shell session interface so Magisk/KernelSU/APatch execution is 100% unit-testable. */
internal interface SuShellSession {
    val isAlive: Boolean
    fun exec(command: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): RootExecResult
    fun close()

    companion object {
        const val DEFAULT_TIMEOUT_MS = 3500L
    }
}

/** Factory creating a new persistent `su` interactive process using system `su` binary candidates. */
internal fun interface SuSessionFactory {
    @Throws(IOException::class)
    fun open(): SuShellSession
}

/**
 * Lightweight, dependency-free persistent interactive `su` shell session (Magisk / KernelSU / APatch compatible).
 * Uses sentinel delimiters and daemon reader threads so pipe buffers never deadlock.
 */
internal class ProcessSuShellSession private constructor(
    private val process: Process,
    private val writer: BufferedWriter,
    private val outQueue: LinkedBlockingQueue<String>,
    private val errBuffer: StringBuilder,
) : SuShellSession {
    override val isAlive: Boolean
        get() = process.isAlive

    @Synchronized
    override fun exec(command: String, timeoutMs: Long): RootExecResult {
        if (!isAlive) return RootExecResult(false, -1, "", drainErr(), false)
        val token = UUID.randomUUID().toString().replace("-", "").take(12)
        val sentinelPrefix = "__FOLIO_DONE_${token}__:"
        // Clear any leftover lines from a previous timed-out read cleanly before writing next command.
        outQueue.clear()
        val wrapped = "{ $command; }; printf '\\n%s%d\\n' '$sentinelPrefix' \$?\n"
        try {
            writer.write(wrapped)
            writer.flush()
        } catch (e: IOException) {
            close()
            return RootExecResult(false, -1, "", e.message ?: drainErr(), false)
        }

        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs.coerceAtLeast(250L))
        val lines = mutableListOf<String>()
        while (true) {
            val leftNs = deadline - System.nanoTime()
            if (leftNs <= 0L) {
                close()
                return RootExecResult(false, -1, lines.joinToString("\n"), drainErr(), timedOut = true)
            }
            val line = try {
                outQueue.poll(leftNs.coerceAtMost(TimeUnit.MILLISECONDS.toNanos(250L)), TimeUnit.NANOSECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                close()
                return RootExecResult(false, -1, lines.joinToString("\n"), drainErr(), true)
            } ?: run {
                if (!process.isAlive) {
                    val code = runCatching { process.exitValue() }.getOrDefault(-1)
                    val err = drainErr()
                    close()
                    return RootExecResult(false, code, lines.joinToString("\n"), err, false)
                }
                continue
            }
            if (line == EOF_MARKER) {
                val code = runCatching { process.exitValue() }.getOrDefault(-1)
                val err = drainErr()
                close()
                return RootExecResult(false, code, lines.joinToString("\n"), err, false)
            }
            if (line.startsWith(sentinelPrefix)) {
                val exit = line.removePrefix(sentinelPrefix).trim().toIntOrNull() ?: -1
                return RootExecResult(exit == 0, exit, lines.joinToString("\n"), drainErr(), false)
            }
            lines += line
        }
    }

    private fun drainErr(): String = synchronized(errBuffer) {
        val text = errBuffer.toString().trim()
        errBuffer.setLength(0)
        text
    }

    override fun close() {
        runCatching { writer.close() }
        runCatching { process.destroy() }
        runCatching {
            if (process.isAlive) process.destroyForcibly()
        }
    }

    companion object {
        private const val EOF_MARKER = "__FOLIO_SU_STREAM_EOF__"

        fun openDefault(): ProcessSuShellSession {
            var lastError: IOException? = null
            for (candidate in RootHingeRunner.SU_CANDIDATES) {
                try {
                    val proc = ProcessBuilder(candidate).start()
                    val queue = LinkedBlockingQueue<String>()
                    val errBuf = StringBuilder()
                    val outReader = BufferedReader(InputStreamReader(proc.inputStream))
                    val errReader = BufferedReader(InputStreamReader(proc.errorStream))
                    Thread({
                        runCatching { outReader.forEachLine { queue.offer(it) } }
                        queue.offer(EOF_MARKER)
                    }, "folio-su-out").apply { isDaemon = true }.start()
                    Thread({
                        runCatching {
                            errReader.forEachLine { line ->
                                synchronized(errBuf) {
                                    if (errBuf.length < 4096) errBuf.append(line).append('\n')
                                }
                            }
                        }
                    }, "folio-su-err").apply { isDaemon = true }.start()
                    val writer = BufferedWriter(OutputStreamWriter(proc.outputStream))
                    return ProcessSuShellSession(proc, writer, queue, errBuf)
                } catch (e: IOException) {
                    lastError = e
                }
            }
            throw lastError ?: IOException("No su binary found")
        }
    }
}

/** Private DNS states supported by Android global settings (`private_dns_mode`). */
internal enum class PrivateDnsState { OFF, OPPORTUNISTIC, HOSTNAME }

/** Destructive and instant power actions exposed cleanly inside the Liquid Glass Root Power Sheet. */
internal enum class RootPowerAction(val destructive: Boolean) {
    LOCK_SCREEN(false),
    RESTART_SYSTEM_UI(true),
    SOFT_REBOOT(true),
    REBOOT(true),
    RECOVERY(true),
    BOOTLOADER(true),
    POWER_OFF(true),
}

/**
 * Pure root command formatting & state helpers (#Task 2.4 / #Task 2.5).
 * No hardcoded PII/keys; sanitized parameters only.
 */
internal object RootCommandBuilder {
    const val DEFAULT_PRIVATE_DNS_HOST = "dns.adguard-dns.com"
    private val HOSTNAME_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9.-]{1,120}\\.[A-Za-z]{2,24}$")

    fun sanitizeHostname(raw: String?): String {
        val candidate = raw?.trim().orEmpty()
        return if (HOSTNAME_REGEX.matches(candidate)) candidate else DEFAULT_PRIVATE_DNS_HOST
    }

    fun wifiCommand(enable: Boolean): String = if (enable) "svc wifi enable" else "svc wifi disable"

    fun mobileDataCommand(enable: Boolean): String = if (enable) "svc data enable" else "svc data disable"

    fun bluetoothCommand(enable: Boolean): String =
        if (enable) "cmd bluetooth_manager enable || svc bluetooth enable"
        else "cmd bluetooth_manager disable || svc bluetooth disable"

    fun airplaneModeCommand(enable: Boolean): String =
        if (enable) "cmd connectivity airplane-mode enable" else "cmd connectivity airplane-mode disable"

    fun locationCommand(enable: Boolean): String =
        "settings put secure location_mode ${if (enable) 3 else 0}" // english-only

    fun nfcCommand(enable: Boolean): String = if (enable) "svc nfc enable" else "svc nfc disable"

    fun batterySaverCommand(enable: Boolean): String = "cmd power set-mode ${if (enable) 1 else 0}" // english-only

    fun darkModeCommand(enable: Boolean): String = "cmd uimode night ${if (enable) "yes" else "no"}" // english-only

    fun nightLightCommand(enable: Boolean): String = "settings put secure night_display_activated ${if (enable) 1 else 0}" // english-only

    fun hotspotCommand(enable: Boolean): String =
        if (enable) "cmd wifi start-softap \"\" open || service call connectivity 24"
        else "cmd wifi stop-softap || service call connectivity 25"

    fun soundModeCommand(ringerMode: Int): String = when (ringerMode) {
        AudioManager.RINGER_MODE_SILENT -> "cmd audio set-ringer-mode SILENT 2>/dev/null || settings put global mode_ringer 0"
        AudioManager.RINGER_MODE_VIBRATE -> "cmd audio set-ringer-mode VIBRATE 2>/dev/null || settings put global mode_ringer 1"
        else -> "cmd audio set-ringer-mode NORMAL 2>/dev/null || settings put global mode_ringer 2"
    }

    fun nextPrivateDnsState(current: PrivateDnsState): PrivateDnsState = when (current) {
        PrivateDnsState.OFF -> PrivateDnsState.OPPORTUNISTIC
        PrivateDnsState.OPPORTUNISTIC -> PrivateDnsState.HOSTNAME
        PrivateDnsState.HOSTNAME -> PrivateDnsState.OFF
    }

    fun privateDnsCommand(state: PrivateDnsState, customHost: String): String {
        val safeHost = sanitizeHostname(customHost)
        return when (state) {
            PrivateDnsState.OFF -> "settings put global private_dns_mode off"
            PrivateDnsState.OPPORTUNISTIC -> "settings put global private_dns_mode opportunistic"
            PrivateDnsState.HOSTNAME -> "settings put global private_dns_specifier $safeHost && settings put global private_dns_mode hostname" // english-only
        }
    }

    fun wirelessAdbCommand(enable: Boolean): String =
        if (enable) "settings put global adb_enabled 1 && settings put global adb_wifi_enabled 1"
        else "settings put global adb_wifi_enabled 0"

    fun lteOnlyCommand(lteOnly: Boolean): String {
        // Android standard preferred_network_mode flags: 11 = LTE_ONLY, 26 = NR_LTE_GSM_WCDMA (Auto 5G/LTE)
        val legacyMode = if (lteOnly) 11 else 26
        val bitmask = if (lteOnly) "LTE" else "NR|LTE|GSM|WCDMA"
        return "cmd phone set-allowed-network-types-for-users -t $bitmask 2>/dev/null || settings put global preferred_network_mode $legacyMode" // english-only
    }

    fun screenshotCommand(filePath: String): String {
        val safePath = filePath.replace("'", "")
        return "mkdir -p \"\$(dirname '$safePath')\" && screencap -p '$safePath'" // english-only
    }

    fun powerCommand(action: RootPowerAction): String = when (action) {
        RootPowerAction.LOCK_SCREEN -> "input keyevent 26"
        RootPowerAction.RESTART_SYSTEM_UI -> "pkill -f com.android.systemui"
        RootPowerAction.SOFT_REBOOT -> "setprop ctl.restart zygote"
        RootPowerAction.REBOOT -> "svc power reboot"
        RootPowerAction.RECOVERY -> "svc power reboot recovery"
        RootPowerAction.BOOTLOADER -> "svc power reboot bootloader"
        RootPowerAction.POWER_OFF -> "svc power shutdown"
    }
}

/** Persistent Root Shell Bridge manager integrated cleanly with [SystemBridge] policies & audit log. */
internal class RootBridgeEngine(
    private val sessionFactory: SuSessionFactory = SuSessionFactory { ProcessSuShellSession.openDefault() },
) {
    private val _status = MutableStateFlow(RootPrivilegeStatus.UNCHECKED)
    val status = _status.asStateFlow()

    @Volatile private var session: SuShellSession? = null
    private val sessionLock = Any()

    fun setStatusForTest(status: RootPrivilegeStatus) {
        _status.value = status
    }

    fun persistedStatus(context: Context): RootPrivilegeStatus {
        val name = context.getSharedPreferences(SystemBridge.PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ROOT_BRIDGE_STATUS, null)
        return RootPrivilegeStatus.entries.firstOrNull { it.name == name } ?: RootPrivilegeStatus.UNCHECKED
    }

    private fun saveStatus(context: Context, status: RootPrivilegeStatus) {
        _status.value = status
        context.getSharedPreferences(SystemBridge.PREFS, Context.MODE_PRIVATE).edit {
            putString(KEY_ROOT_BRIDGE_STATUS, status.name)
        }
    }

    /** Returns true when System Bridge integration is active, Safe Mode is off, and Root is ready. */
    fun canAttemptRoot(context: Context, safeMode: Boolean = SafeMode.active): Boolean {
        if (!ForkFeatureFlags.ROOT_SYSTEM_BRIDGE || safeMode) return false
        if (SystemBridge.isOff(context)) return false
        val current = if (_status.value != RootPrivilegeStatus.UNCHECKED) _status.value else persistedStatus(context)
        return current != RootPrivilegeStatus.UNAVAILABLE && current != RootPrivilegeStatus.DENIED
    }

    /** Synchronously probes `id` over persistent `su` session (call only on background dispatcher). */
    fun probeSync(context: Context? = null): RootPrivilegeStatus {
        val result = execRawSync("id", timeoutMs = 2000L)
        val resolved = when {
            result.success && result.stdout.contains("uid=0") -> RootPrivilegeStatus.GRANTED
            result.refusedByRootManager -> RootPrivilegeStatus.DENIED
            else -> RootPrivilegeStatus.UNAVAILABLE
        }
        _status.value = resolved
        context?.let { saveStatus(it, resolved) }
        return resolved
    }

    /** Executes [command] on persistent `su` shell session with automatic recovery if shell died. */
    fun execRawSync(command: String, timeoutMs: Long = SuShellSession.DEFAULT_TIMEOUT_MS): RootExecResult {
        synchronized(sessionLock) {
            var active = session
            if (active == null || !active.isAlive) {
                active?.close()
                active = try {
                    sessionFactory.open().also { session = it }
                } catch (e: IOException) {
                    session = null
                    return RootExecResult(false, -1, "", e.message ?: "su unavailable", false) // english-only
                }
            }
            var result = active.exec(command, timeoutMs)
            // Retry once automatically with a fresh persistent shell if the previous interactive session closed unexpectedly.
            if (!result.success && !active.isAlive && !result.refusedByRootManager && !result.timedOut) {
                active.close()
                session = null
                val reopened = runCatching { sessionFactory.open().also { session = it } }.getOrNull() ?: return result
                result = reopened.exec(command, timeoutMs)
            }
            if (result.refusedByRootManager) {
                _status.value = RootPrivilegeStatus.DENIED
            } else if (result.success) {
                _status.value = RootPrivilegeStatus.GRANTED
            }
            return result
        }
    }

    /** Non-blocking suspend root command integrated into Folio's SystemBridge policy & audit log. */
    suspend fun execute(
        context: Context,
        command: String,
        capability: FolioCapability = FolioCapability.SYSTEM_ACTIONS,
        timeoutMs: Long = SuShellSession.DEFAULT_TIMEOUT_MS,
    ): RootExecResult = withContext(Dispatchers.IO) {
        if (!canAttemptRoot(context)) {
            SystemBridge.recordAudit(AuditEvent(capability, null, AuditEvent.Outcome.FELL_BACK))
            return@withContext RootExecResult(false, -1, "", "root bridge disabled or unavailable") // english-only
        }
        val res = execRawSync(command, timeoutMs)
        saveStatus(context, _status.value)
        val outcome = if (res.success) AuditEvent.Outcome.RAN else AuditEvent.Outcome.FAILED_THEN_FELL_BACK
        SystemBridge.recordAudit(AuditEvent(capability, PrivilegeTier.ROOT, outcome))
        res
    }

    fun closeSession() {
        synchronized(sessionLock) {
            session?.close()
            session = null
        }
    }

    companion object {
        const val KEY_ROOT_BRIDGE_STATUS = "fork_root_bridge_status"
        const val KEY_PRIVATE_DNS_HOST = "fork_custom_private_dns_host"
    }
}

/** Shared singleton engine + helper actions used across System Bridge, Control Center, and Settings. */
internal object RootSystemBridge {
    val engine = RootBridgeEngine()

    fun loadCustomPrivateDnsHost(context: Context): String {
        val raw = context.getSharedPreferences(SystemBridge.PREFS, Context.MODE_PRIVATE)
            .getString(RootBridgeEngine.KEY_PRIVATE_DNS_HOST, null)
        return RootCommandBuilder.sanitizeHostname(raw)
    }

    fun saveCustomPrivateDnsHost(context: Context, rawHost: String) {
        val clean = RootCommandBuilder.sanitizeHostname(rawHost)
        context.getSharedPreferences(SystemBridge.PREFS, Context.MODE_PRIVATE).edit {
            putString(RootBridgeEngine.KEY_PRIVATE_DNS_HOST, clean)
        }
    }

    fun readPrivateDnsState(context: Context): Pair<PrivateDnsState, String> {
        val mode = runCatching { Settings.Global.getString(context.contentResolver, "private_dns_mode") }.getOrNull()
        val specifier = runCatching { Settings.Global.getString(context.contentResolver, "private_dns_specifier") }
            .getOrNull()?.takeIf { it.isNotBlank() } ?: loadCustomPrivateDnsHost(context)
        val state = when (mode?.lowercase()) {
            "off" -> PrivateDnsState.OFF
            "hostname" -> PrivateDnsState.HOSTNAME
            else -> PrivateDnsState.OPPORTUNISTIC
        }
        return state to specifier
    }

    fun isWirelessAdbEnabled(context: Context): Boolean =
        runCatching { Settings.Global.getInt(context.contentResolver, "adb_wifi_enabled", 0) == 1 }.getOrDefault(false)

    fun isNfcEnabled(context: Context): Boolean =
        runCatching { context.getSystemService(NfcManager::class.java)?.defaultAdapter?.isEnabled == true }.getOrDefault(false)

    fun isDarkModeEnabled(context: Context): Boolean =
        (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

    fun isMobileDataEnabled(context: Context): Boolean = runCatching {
        Settings.Global.getInt(context.contentResolver, "mobile_data", 0) == 1
    }.getOrDefault(false)

    fun isHotspotEnabled(context: Context): Boolean = runCatching {
        val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
        val method = wifi?.javaClass?.getMethod("isWifiApEnabled")
        (method?.invoke(wifi) as? Boolean) == true
    }.getOrDefault(false)

    fun isLocationEnabled(context: Context): Boolean = runCatching {
        context.getSystemService(LocationManager::class.java)?.isLocationEnabled == true
    }.getOrDefault(false)

    fun isLteOnlyPreferred(context: Context): Boolean = runCatching {
        Settings.Global.getInt(context.contentResolver, "preferred_network_mode", 26) == 11
    }.getOrDefault(false)

    suspend fun takeRootScreenshot(context: Context): Boolean {
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_SCREENSHOTS)
        val file = File(dir, "Folio_${System.currentTimeMillis()}.png")
        val res = engine.execute(context, RootCommandBuilder.screenshotCommand(file.absolutePath), FolioCapability.SYSTEM_ACTIONS, timeoutMs = 6000L)
        if (res.success) {
            runCatching {
                MediaScannerConnection.scanFile(context.applicationContext, arrayOf(file.absolutePath), arrayOf("image/png"), null)
            }
        }
        return res.success
    }

    fun isRootReadyNow(context: Context): Boolean {
        if (!ForkFeatureFlags.ROOT_SYSTEM_BRIDGE || SafeMode.active || SystemBridge.isOff(context)) return false
        val status = engine.status.value.let { if (it == RootPrivilegeStatus.UNCHECKED) engine.persistedStatus(context) else it }
        return status == RootPrivilegeStatus.GRANTED || com.mccal.folio.RootHingeStore.state(context) == RootState.READY
    }

    /** Android Settings target opened on long-press (Hold) for any Control Center toggle. */
    fun settingsIntentFor(context: Context, key: String): Intent = when (key) {
        "WIFI" -> Intent(Settings.ACTION_WIFI_SETTINGS)
        "MOBILE_DATA", "FIVE_G_LTE" -> Intent(Settings.ACTION_DATA_ROAMING_SETTINGS).takeIf {
            it.resolveActivity(context.packageManager) != null
        } ?: Intent(Settings.ACTION_WIRELESS_SETTINGS)
        "BLUETOOTH" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
        "AIRPLANE" -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
        "HOTSPOT" -> Intent("android.settings.TETHER_SETTINGS").takeIf {
            it.resolveActivity(context.packageManager) != null
        } ?: Intent(Settings.ACTION_WIRELESS_SETTINGS)
        "LOCATION" -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        "NFC" -> Intent(Settings.ACTION_NFC_SETTINGS)
        "BATTERY_SAVER" -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
        "DARK_MODE", "NIGHT_LIGHT", "DISPLAY", "ROTATION", "SCREEN_TIMEOUT" -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
        "SOUND_MODE" -> Intent(Settings.ACTION_SOUND_SETTINGS)
        "PRIVATE_DNS" -> Intent(Settings.ACTION_WIRELESS_SETTINGS)
        "WIRELESS_ADB" -> Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
        "DND" -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        "VPN" -> Intent(Settings.ACTION_VPN_SETTINGS)
        else -> Intent(Settings.ACTION_SETTINGS)
    }
}

/** Exposes [FolioCapability.SYSTEM_ACTIONS] & [FolioCapability.SYSTEM_QUICK_SETTINGS_LAYOUT] cleanly in System Bridge. */
internal class RootSystemBridgeProvider(
    private val context: Context,
) : CapabilityProvider {
    override val tier: PrivilegeTier = PrivilegeTier.ROOT
    override val capabilities: Set<FolioCapability> = setOf(
        FolioCapability.SYSTEM_ACTIONS,
        FolioCapability.SYSTEM_QUICK_SETTINGS_LAYOUT,
    )

    override fun status(): BackendStatus {
        val cached = RootSystemBridge.engine.status.value.let {
            if (it == RootPrivilegeStatus.UNCHECKED) RootSystemBridge.engine.persistedStatus(context) else it
        }
        return when {
            cached == RootPrivilegeStatus.GRANTED || com.mccal.folio.RootHingeStore.state(context) == RootState.READY -> BackendStatus.AVAILABLE
            cached == RootPrivilegeStatus.DENIED -> BackendStatus.NOT_GRANTED
            cached == RootPrivilegeStatus.UNAVAILABLE -> BackendStatus.UNSUPPORTED
            else -> BackendStatus.NOT_GRANTED
        }
    }
}
