package com.folioplus.fork.status

import android.app.NotificationManager
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.hardware.camera2.CameraManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.folioplus.fork.core.ForkFeatureFlags
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.folioplus.fork.root.RootSystemBridge
import com.mccal.folio.AirPodsBattery
import com.mccal.folio.AirPodsRead
import com.mccal.folio.AirPodsReading
import com.mccal.folio.AirPodsRoot
import com.mccal.folio.AuditEvent
import com.mccal.folio.FolioCapability
import com.mccal.folio.IslandListenerService
import com.mccal.folio.PrivilegeTier
import com.mccal.folio.SafeMode
import com.mccal.folio.StatusStyle
import com.mccal.folio.SystemBridge
import com.mccal.folio.rememberMinuteTick
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Process-scoped Screen-On Time receiver & store (#Step 3 Pillar 3).
 * Uses passive Android screen/power broadcasts with zero wakelocks and zero background timers.
 */
internal object SotRuntime {
    private val lock = Any()
    private val tracker = SotAccumulator()
    @Volatile private var registered = false
    @Volatile private var dirtyVersion = 0

    fun ensureStarted(context: Context) {
        if (registered) return
        val app = context.applicationContext
        synchronized(lock) {
            if (registered) return
            SotPrefsStore.loadInto(app, tracker)
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                addAction(Intent.ACTION_BATTERY_CHANGED)
            }
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    val now = SystemClock.elapsedRealtime()
                    synchronized(lock) {
                        when (intent.action) {
                            Intent.ACTION_SCREEN_ON -> tracker.onScreenOn(now)
                            Intent.ACTION_SCREEN_OFF -> tracker.onScreenOff(now)
                            Intent.ACTION_POWER_DISCONNECTED -> {
                                val bm = app.getSystemService(BatteryManager::class.java)
                                val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
                                tracker.onBatteryOrPowerEvent(pct, isPlugged = false, wasUnpluggedEvent = true, elapsedNowMs = now)
                            }
                            Intent.ACTION_BATTERY_CHANGED -> {
                                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                                val pct = if (level >= 0) (level * 100) / scale else null
                                val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                                tracker.onBatteryOrPowerEvent(pct, isPlugged = plugged, wasUnpluggedEvent = false, elapsedNowMs = now)
                            }
                        }
                        SotPrefsStore.persist(app, tracker)
                        dirtyVersion += 1
                    }
                }
            }
            runCatching {
                ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
                tracker.onScreenOn(SystemClock.elapsedRealtime())
                SotPrefsStore.persist(app, tracker)
            }
            registered = true
        }
    }

    fun currentMinutes(context: Context): Int {
        ensureStarted(context)
        synchronized(lock) {
            return tracker.currentTotalMinutes(SystemClock.elapsedRealtime())
        }
    }

    fun reset(context: Context) {
        val app = context.applicationContext
        synchronized(lock) {
            tracker.reset(SystemClock.elapsedRealtime())
            SotPrefsStore.persist(app, tracker)
            dirtyVersion += 1
        }
    }
}

internal object StatusModulesReader {
    private val HEADSET_OUTPUT_TYPES = setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    )

    fun readVpnActive(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        @Suppress("DEPRECATION")
        cm.allNetworks.any { net ->
            cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }
    }.getOrDefault(false)

    fun readPrivateDnsActive(context: Context): Boolean = runCatching {
        val mode = Settings.Global.getString(context.contentResolver, "private_dns_mode")?.lowercase()
        mode == "hostname" || mode == "opportunistic"
    }.getOrDefault(false)

    fun readRingerCycleMode(context: Context): RingerCycleMode = runCatching {
        val nm = context.getSystemService(NotificationManager::class.java)
        val filter = nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
        if (filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        ) {
            return RingerCycleMode.DND
        }
        val am = context.getSystemService(AudioManager::class.java)
        when (am?.ringerMode) {
            AudioManager.RINGER_MODE_VIBRATE -> RingerCycleMode.VIBRATE
            AudioManager.RINGER_MODE_SILENT -> RingerCycleMode.SILENT
            else -> RingerCycleMode.NORMAL
        }
    }.getOrDefault(RingerCycleMode.NORMAL)

    fun isBtAudioConnected(context: Context): Boolean = runCatching {
        val am = context.getSystemService(AudioManager::class.java) ?: return false
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in HEADSET_OUTPUT_TYPES }
    }.getOrDefault(false)

    fun readBatteryFromBroadcastDevice(intent: Intent): Int? {
        val level = intent.getIntExtra("android.bluetooth.device.extra.BATTERY_LEVEL", -1)
        return level.takeIf { it in 0..100 }
    }

    fun extractAirPodsPercent(battery: AirPodsBattery?): Int? {
        if (battery == null) return null
        return battery.overall ?: listOfNotNull(battery.left, battery.right).minOrNull()
    }

    suspend fun cycleRingerMode(
        context: Context,
        current: RingerCycleMode,
    ): RingerCycleMode {
        val next = StatusModulesPolicy.nextRingerMode(current)
        val canUseSystemBridge = ForkFeatureFlags.SIDEBAR_CONTINUOUS_SCROLL_AND_CAPSULE &&
            !SafeMode.active &&
            !SystemBridge.isOff(context)

        // Try standard Android APIs first if allowed cleanly without SecurityException.
        val stdSuccess = withContext(Dispatchers.Main) {
            runCatching {
                val nm = context.getSystemService(NotificationManager::class.java)
                val am = context.getSystemService(AudioManager::class.java)
                val hasPolicy = nm?.isNotificationPolicyAccessGranted == true
                if (!hasPolicy && (next == RingerCycleMode.DND || current == RingerCycleMode.DND)) {
                    false
                } else {
                    when (next) {
                        RingerCycleMode.DND -> {
                            nm?.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                        }
                        RingerCycleMode.NORMAL -> {
                            if (hasPolicy) nm?.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                            am?.ringerMode = AudioManager.RINGER_MODE_NORMAL
                        }
                        RingerCycleMode.VIBRATE -> {
                            if (hasPolicy) nm?.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                            am?.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                        }
                        RingerCycleMode.SILENT -> {
                            if (hasPolicy) nm?.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                            if (hasPolicy) am?.ringerMode = AudioManager.RINGER_MODE_SILENT
                            else return@runCatching false
                        }
                    }
                    readRingerCycleMode(context) == next
                }
            }.getOrDefault(false)
        }

        if (stdSuccess) {
            StatusModulesProvider.recordStatusBridgeAudit(PrivilegeTier.STANDARD, AuditEvent.Outcome.RAN)
            return next
        }

        if (canUseSystemBridge && RootSystemBridge.engine.canAttemptRoot(context)) {
            val res = RootSystemBridge.engine.execute(
                context = context,
                command = StatusModulesPolicy.rootCommandForRingerCycle(next),
                capability = FolioCapability.SYSTEM_STATUS_MODULES,
            )
            if (res.success) {
                return readRingerCycleMode(context)
            }
        } else {
            StatusModulesProvider.recordStatusBridgeAudit(null, AuditEvent.Outcome.FELL_BACK)
        }
        return readRingerCycleMode(context)
    }
}

/**
 * Lifecycle-gated collector for the 6 compact Status Capsule modules (#Step 3 Pillar 3).
 * Registers ZERO listeners when all 6 switches are off and stops all active observers on ON_PAUSE.
 */
@Composable
internal fun rememberStatusModulesSnapshot(
    style: StatusStyle,
    externalLocationInUse: Boolean,
): Pair<StatusModulesSnapshot, () -> Unit> {
    val anyEnabled = StatusModulesPolicy.hasAnyModuleEnabled(style)
    if (!anyEnabled) {
        return remember { StatusModulesSnapshot() to {} }
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var resumed by remember { mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumed = true
            else if (event == Lifecycle.Event.ON_PAUSE) resumed = false
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 1. SoT: minute tick reads only while resumed & enabled.
    val minuteTick = if (resumed && style.showSot) rememberMinuteTick().value else 0
    val sotMinutes = remember(style.showSot, resumed, minuteTick) {
        if (style.showSot) StatusModulesReader.let { SotRuntime.currentMinutes(context) } else 0
    }

    // 2. VPN & Private DNS
    var vpnActive by remember(style.showVpnDns) {
        mutableStateOf(if (style.showVpnDns) StatusModulesReader.readVpnActive(context) else false)
    }
    var dnsActive by remember(style.showVpnDns) {
        mutableStateOf(if (style.showVpnDns) StatusModulesReader.readPrivateDnsActive(context) else false)
    }
    DisposableEffect(style.showVpnDns, resumed) {
        if (!style.showVpnDns || !resumed) return@DisposableEffect onDispose {}
        vpnActive = StatusModulesReader.readVpnActive(context)
        dnsActive = StatusModulesReader.readPrivateDnsActive(context)

        val cm = context.getSystemService(ConnectivityManager::class.java)
        val mainHandler = Handler(Looper.getMainLooper())
        val netCallback = object : ConnectivityManager.NetworkCallback() {
            private fun update() {
                mainHandler.post { vpnActive = StatusModulesReader.readVpnActive(context) }
            }
            override fun onAvailable(network: Network) = update()
            override fun onLost(network: Network) = update()
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = update()
        }
        val netReg = runCatching { cm?.registerDefaultNetworkCallback(netCallback) }.isSuccess

        val dnsObserver = object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean) {
                dnsActive = StatusModulesReader.readPrivateDnsActive(context)
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(Settings.Global.getUriFor("private_dns_mode"), false, dnsObserver)
            context.contentResolver.registerContentObserver(Settings.Global.getUriFor("private_dns_specifier"), false, dnsObserver)
        }
        onDispose {
            if (netReg) runCatching { cm?.unregisterNetworkCallback(netCallback) }
            runCatching { context.contentResolver.unregisterContentObserver(dnsObserver) }
        }
    }

    // 3. Bluetooth Audio / TWS Battery (Root BT / AirPods + Android Bluetooth broadcasts)
    var twsConnected by remember(style.showTwsBattery) {
        mutableStateOf(if (style.showTwsBattery) StatusModulesReader.isBtAudioConnected(context) else false)
    }
    var broadcastBtBattery by remember(style.showTwsBattery) { mutableStateOf<Int?>(null) }
    val airPodsState by AirPodsRoot.state.collectAsStateWithLifecycle()
    DisposableEffect(style.showTwsBattery, resumed) {
        if (!style.showTwsBattery || !resumed) return@DisposableEffect onDispose {}
        twsConnected = StatusModulesReader.isBtAudioConnected(context)
        if (twsConnected && RootSystemBridge.isRootReadyNow(context) && AirPodsRoot.allowed(context)) {
            AirPodsRoot.refresh(context)
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED")
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.action == "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED") {
                    StatusModulesReader.readBatteryFromBroadcastDevice(intent)?.let { broadcastBtBattery = it }
                }
                val connectedNow = StatusModulesReader.isBtAudioConnected(ctx)
                twsConnected = connectedNow
                if (!connectedNow) {
                    broadcastBtBattery = null
                } else if (RootSystemBridge.isRootReadyNow(ctx) && AirPodsRoot.allowed(ctx)) {
                    AirPodsRoot.refresh(ctx)
                }
            }
        }
        runCatching { ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED) }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
    val rootAirPodsPercent = (airPodsState.last as? AirPodsRead.Done)
        ?.let { it.reading as? AirPodsReading.Found }
        ?.let { StatusModulesReader.extractAirPodsPercent(it.battery) }
    val effectiveTwsBattery = if (twsConnected) (broadcastBtBattery ?: rootAirPodsPercent) else null

    // 4. Interactive Ringer & DND
    var ringerMode by remember(style.showRingerModule) {
        mutableStateOf(if (style.showRingerModule) StatusModulesReader.readRingerCycleMode(context) else RingerCycleMode.NORMAL)
    }
    var ringerBump by remember { mutableIntStateOf(0) }
    DisposableEffect(style.showRingerModule, resumed, ringerBump) {
        if (!style.showRingerModule || !resumed) return@DisposableEffect onDispose {}
        ringerMode = StatusModulesReader.readRingerCycleMode(context)
        val filter = IntentFilter().apply {
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                ringerMode = StatusModulesReader.readRingerCycleMode(ctx)
            }
        }
        runCatching { ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED) }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    // 5. Privacy Dot (Camera / Mic / GPS)
    var camActive by remember { mutableStateOf(false) }
    var micActive by remember { mutableStateOf(false) }
    var gpsActiveByAppOps by remember { mutableStateOf(false) }
    DisposableEffect(style.showPrivacyDot, resumed) {
        if (!style.showPrivacyDot || !resumed) {
            camActive = false
            micActive = false
            gpsActiveByAppOps = false
            return@DisposableEffect onDispose {}
        }
        val mainHandler = Handler(Looper.getMainLooper())
        val camMgr = context.getSystemService(CameraManager::class.java)
        val busyCams = mutableSetOf<String>()
        val camCallback = object : CameraManager.AvailabilityCallback() {
            override fun onCameraUnavailable(cameraId: String) {
                mainHandler.post {
                    busyCams += cameraId
                    camActive = busyCams.isNotEmpty()
                }
            }
            override fun onCameraAvailable(cameraId: String) {
                mainHandler.post {
                    busyCams -= cameraId
                    camActive = busyCams.isNotEmpty()
                }
            }
        }
        runCatching { camMgr?.registerAvailabilityCallback(camCallback, mainHandler) }

        val audioMgr = context.getSystemService(AudioManager::class.java)
        micActive = runCatching { audioMgr?.activeRecordingConfigurations?.isNotEmpty() == true }.getOrDefault(false)
        val recCallback = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
                mainHandler.post { micActive = !configs.isNullOrEmpty() }
            }
        }
        runCatching { audioMgr?.registerAudioRecordingCallback(recCallback, mainHandler) }

        onDispose {
            runCatching { camMgr?.unregisterAvailabilityCallback(camCallback) }
            runCatching { audioMgr?.unregisterAudioRecordingCallback(recCallback) }
            camActive = false
            micActive = false
        }
    }
    LaunchedEffect(style.showPrivacyDot, resumed) {
        if (!style.showPrivacyDot || !resumed) return@LaunchedEffect
        if (RootSystemBridge.isRootReadyNow(context) && RootSystemBridge.engine.canAttemptRoot(context)) {
            val active = withContext(Dispatchers.IO) {
                val res = RootSystemBridge.engine.execRawSync(
                    "cmd appops query-op --user 0 FINE_LOCATION allow 2>/dev/null | head -n 1",
                    timeoutMs = 900L,
                )
                res.success && res.stdout.contains("ACTIVE", ignoreCase = true)
            }
            gpsActiveByAppOps = active
        }
    }

    val privacySensors = remember(style.showPrivacyDot, camActive, micActive, externalLocationInUse, gpsActiveByAppOps) {
        if (!style.showPrivacyDot) emptySet()
        else buildSet {
            if (camActive) add(PrivacySensorKind.CAMERA)
            if (micActive) add(PrivacySensorKind.MIC)
            if (externalLocationInUse || gpsActiveByAppOps) add(PrivacySensorKind.GPS)
        }
    }

    // 6. Unread Notification Counter (NotificationListenerService reactive flow)
    val notifications = if (style.showUnreadCount) {
        IslandListenerService.notifications.collectAsStateWithLifecycle().value
    } else {
        emptyList()
    }
    val hasNotifAccess = remember(style.showUnreadCount, resumed) {
        if (style.showUnreadCount) IslandListenerService.hasAccess(context) else false
    }
    val unreadCount = remember(notifications, hasNotifAccess) {
        if (!hasNotifAccess) 0 else notifications.count { !it.ongoing }
    }

    val snapshot = StatusModulesSnapshot(
        sotMinutes = sotMinutes,
        vpnActive = vpnActive,
        privateDnsActive = dnsActive,
        twsBatteryPercent = effectiveTwsBattery,
        twsConnected = twsConnected,
        ringerMode = ringerMode,
        activePrivacySensors = privacySensors,
        unreadCount = unreadCount,
        notificationAccessGranted = hasNotifAccess,
    )

    val cycleRinger: () -> Unit = {
        scope.launch {
            ringerMode = StatusModulesReader.cycleRingerMode(context, ringerMode)
            ringerBump += 1
        }
    }
    return snapshot to cycleRinger
}
