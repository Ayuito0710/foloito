package com.folioplus.fork.controlcenter

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.edit
import androidx.core.graphics.drawable.toBitmap
import com.folioplus.fork.core.ForkFeatureFlags
import com.mccal.folio.CcLook
import com.mccal.folio.CcSlot
import com.mccal.folio.FolioButton
import com.mccal.folio.FolioButtonStyle
import com.mccal.folio.FolioColors
import com.mccal.folio.FolioDialog
import com.mccal.folio.FolioDialogWindow
import com.mccal.folio.FolioGlass
import com.mccal.folio.FolioMotion
import com.mccal.folio.FolioRadius
import com.mccal.folio.FolioSpace
import com.mccal.folio.FolioTouch
import com.mccal.folio.FolioType
import com.mccal.folio.LocalCcLook
import com.mccal.folio.LocalReduceMotion
import com.mccal.folio.LocalWallpaperTone
import com.mccal.folio.R
import com.mccal.folio.SettingKeys
import com.mccal.folio.WallpaperTone
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import kotlin.math.roundToInt

/** Fork-added resizable wide module identifiers cleanly integrated with `ControlCenterLayout.kt` (#Task 2.5). */
internal object ForkCcModules {
    const val TELEMETRY = "telemetry"
    const val VOLUME_SLIDERS = "volume_sliders"
    const val MEDIA_OUTPUT = "media_output"
    const val QUICK_APPS = "quick_apps"

    val ALL_IDS = setOf(TELEMETRY, VOLUME_SLIDERS, MEDIA_OUTPUT, QUICK_APPS)

    fun allowedSizes(id: String, cols: Int): List<Pair<Int, Int>>? = when (id) {
        TELEMETRY -> listOf(2 to 1, minOf(4, cols) to 1).distinct()
        VOLUME_SLIDERS -> listOf(2 to 2, minOf(4, cols) to 1, 2 to 1).distinct()
        MEDIA_OUTPUT -> listOf(2 to 1, minOf(4, cols) to 1).distinct()
        QUICK_APPS -> listOf(2 to 1, minOf(4, cols) to 1).distinct()
        else -> null
    }

    /** Optional wide widgets offered in `+ Add a Control` without altering upstream `ccMissingModules` test contract. */
    fun missingExtraModules(slots: List<CcSlot>): List<String> {
        if (!ForkFeatureFlags.CONTROL_CENTER_OVERHAUL) return emptyList()
        return listOf(TELEMETRY, VOLUME_SLIDERS, MEDIA_OUTPUT, QUICK_APPS).filter { id ->
            slots.none { it.id == id }
        }
    }
}

/** Shared Liquid Glass module chrome matching `TopPanels.kt`'s `Module` surface rules. */
@Composable
internal fun CcGlassModuleSurface(
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val look = LocalCcLook.current
    val fill = when (look) {
        CcLook.CLEAR -> FolioGlass.frostedTile.copy(alpha = .42f)
        CcLook.FROSTED -> FolioGlass.frostedTile
        CcLook.SOLID -> FolioGlass.module
    }
    val border = when (look) {
        CcLook.CLEAR -> androidx.compose.foundation.BorderStroke(
            0.85.dp,
            Brush.linearGradient(listOf(FolioGlass.specularTop.copy(alpha = .42f), FolioGlass.specularTop.copy(alpha = .12f))),
        )
        CcLook.FROSTED -> androidx.compose.foundation.BorderStroke(0.85.dp, FolioGlass.specularTop.copy(alpha = .14f))
        CcLook.SOLID -> FolioGlass.edge
    }
    Box(
        modifier
            .clip(RoundedCornerShape(FolioRadius.PANEL.dp))
            .background(fill)
            .border(border, RoundedCornerShape(FolioRadius.PANEL.dp)),
    ) {
        content()
    }
}

/** Wide (`2x1` or `4x1`) Hardware Telemetry Control Center widget with zero idle drain (#Task 2.5). */
@Composable
internal fun HardwareTelemetryModule(
    modifier: Modifier,
    editing: Boolean,
    previewSample: HardwareTelemetrySample? = null,
) {
    val sample = previewSample ?: rememberHardwareTelemetry(active = !editing)
    val tempText = HardwareTelemetryFormatter.formatTemp(sample.batteryTempC)
    val powerText = HardwareTelemetryFormatter.formatPower(sample.charging, sample.batteryWatts, sample.batteryCurrentMa)
    val cpuText = stringResource(R.string.cc_telemetry_cpu, sample.cpuUsagePercent ?: 0)
    val ramText = stringResource(
        R.string.cc_telemetry_ram,
        HardwareTelemetryFormatter.formatBytesCompact(sample.usedRamBytes),
        HardwareTelemetryFormatter.formatBytesCompact(sample.totalRamBytes),
    )
    val netText = stringResource(
        R.string.cc_telemetry_net,
        HardwareTelemetryFormatter.formatSpeed(sample.downloadBytesPerSec),
        HardwareTelemetryFormatter.formatSpeed(sample.uploadBytesPerSec),
    )

    CcGlassModuleSurface(modifier.testTag("cc-module-telemetry")) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = FolioSpace.MEDIUM.dp, vertical = FolioSpace.SMALL.dp)) {
            val wide = maxWidth >= 220.dp
            if (wide) {
                Row(
                    Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FolioSpace.MEDIUM.dp),
                ) {
                    TelemetryStat(Icons.Rounded.Thermostat, tempText, FolioColors.Orange, Modifier.weight(1f))
                    TelemetryStat(Icons.Rounded.Bolt, powerText, if (sample.charging) FolioColors.Green else FolioColors.Cyan, Modifier.weight(1f))
                    TelemetryStat(Icons.Rounded.Speed, cpuText, FolioColors.Blue, Modifier.weight(1f))
                    TelemetryStat(Icons.Rounded.Memory, ramText, FolioColors.Purple, Modifier.weight(1.25f))
                    TelemetryStat(Icons.Rounded.SwapVert, netText, Color.White, Modifier.weight(1.25f))
                }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp)) {
                        TelemetryStat(Icons.Rounded.Thermostat, "$tempText · $powerText", if (sample.charging) FolioColors.Green else FolioColors.Orange, Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp)) {
                        TelemetryStat(Icons.Rounded.Memory, "$cpuText · ${HardwareTelemetryFormatter.formatBytesCompact(sample.usedRamBytes)}", FolioColors.Cyan, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryStat(icon: ImageVector, value: String, tint: Color, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp)) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(15.dp))
        Text(
            text = value,
            color = Color.White,
            fontSize = FolioType.CAPTION.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** iOS 27 Separate Volume Sliders module (Media, Ring/Notification, Alarm) with haptic endpoint ticks (#Task 2.5). */
@Composable
internal fun SeparateVolumeSlidersModule(
    modifier: Modifier,
    ticks: Boolean,
    editing: Boolean,
    readFraction: (Int) -> Float,
    writeFraction: (Int, Float) -> Unit,
) {
    var mediaVal by remember { mutableStateOf(readFraction(AudioManager.STREAM_MUSIC)) }
    var ringVal by remember { mutableStateOf(readFraction(AudioManager.STREAM_RING)) }
    var alarmVal by remember { mutableStateOf(readFraction(AudioManager.STREAM_ALARM)) }

    CcGlassModuleSurface(modifier.testTag("cc-module-volume-sliders")) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = FolioSpace.MEDIUM.dp, vertical = FolioSpace.SMALL.dp),
            horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VolumeStreamPillar(
                icon = if (mediaVal <= .01f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                label = stringResource(R.string.cc_hold_media),
                value = mediaVal,
                ticks = ticks,
                enabled = !editing,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) { v -> mediaVal = v; writeFraction(AudioManager.STREAM_MUSIC, v) }

            VolumeStreamPillar(
                icon = Icons.Rounded.NotificationsActive,
                label = stringResource(R.string.cc_hold_ring),
                value = ringVal,
                ticks = ticks,
                enabled = !editing,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) { v -> ringVal = v; writeFraction(AudioManager.STREAM_RING, v) }

            VolumeStreamPillar(
                icon = Icons.Rounded.Alarm,
                label = stringResource(R.string.cc_hold_alarm),
                value = alarmVal,
                ticks = ticks,
                enabled = !editing,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) { v -> alarmVal = v; writeFraction(AudioManager.STREAM_ALARM, v) }
        }
    }
}

@Composable
private fun VolumeStreamPillar(
    icon: ImageVector,
    label: String,
    value: Float,
    ticks: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onChange: (Float) -> Unit,
) {
    val reduce = LocalReduceMotion.current
    val shown by animateFloatAsState(
        value.coerceIn(0f, 1f),
        if (reduce) androidx.compose.animation.core.snap() else FolioMotion.spring(FolioMotion.Snap),
        label = label,
    )
    val haptic = LocalHapticFeedback.current
    Box(
        modifier
            .heightIn(min = FolioTouch.MIN.dp)
            .clip(RoundedCornerShape(FolioRadius.CARD.dp))
            .background(Color.White.copy(alpha = .12f))
            .then(
                if (!enabled) Modifier else Modifier.pointerInput(Unit) {
                    var lastTickEdge = -1f
                    detectVerticalDragGestures { change, _ ->
                        change.consume()
                        val fraction = (1f - change.position.y / size.height).coerceIn(0f, 1f)
                        if (ticks && (fraction == 0f || fraction == 1f) && fraction != lastTickEdge) {
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                        }
                        lastTickEdge = fraction
                        onChange(fraction)
                    }
                }.pointerInput(Unit) {
                    detectTapGestures { at ->
                        onChange((1f - at.y / size.height).coerceIn(0f, 1f))
                    }
                },
            )
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(0f, 1f), 0f..1f)
            },
    ) {
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(shown)
                .background(Color.White),
        )
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = FolioSpace.TINY.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                icon,
                null,
                tint = if (shown > .28f) FolioColors.MenuSurface else Color.White,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                color = if (shown > .18f) FolioColors.MenuSurface else Color.White.copy(alpha = .8f),
                fontSize = FolioType.GROUP_LABEL.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Active audio route lookup & Android Media Output Switcher launcher (#Task 2.5). */
internal object MediaOutputHelper {
    data class RouteInfo(val name: String?, val isExternalBluetooth: Boolean)

    fun activeRoute(context: Context): RouteInfo {
        val am = runCatching { context.getSystemService(AudioManager::class.java) }.getOrNull() ?: return RouteInfo(null, false)
        val devices = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull().orEmpty()
        val bt = devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_HEARING_AID
        }
        return if (bt != null) {
            RouteInfo(bt.productName?.toString()?.takeIf { it.isNotBlank() }, true)
        } else {
            RouteInfo(null, false)
        }
    }

    fun openOutputSwitcher(context: Context) {
        val packageName = context.packageName
        val candidates = listOf(
            Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG")
                .setPackage("com.android.systemui")
                .putExtra("package_name", packageName),
            Intent("android.settings.panel.action.VOLUME"),
            Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS),
        )
        candidates.forEach { intent ->
            val started = runCatching {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
            if (started) return
        }
    }
}

/** Media Output Switcher Control Center widget (`2x1` or `4x1`, #Task 2.5). */
@Composable
internal fun MediaOutputSwitcherModule(
    modifier: Modifier,
    editing: Boolean,
    previewDeviceName: String? = null,
    onOpened: () -> Unit,
) {
    val context = LocalContext.current
    val route = remember(previewDeviceName) {
        if (previewDeviceName != null) MediaOutputHelper.RouteInfo(previewDeviceName, true) else MediaOutputHelper.activeRoute(context)
    }
    val speakerName = stringResource(R.string.cc_media_output_speaker)
    val routeName = route.name ?: speakerName

    CcGlassModuleSurface(
        modifier
            .testTag("cc-module-media-output")
            .clickable(enabled = !editing, role = Role.Button) {
                MediaOutputHelper.openOutputSwitcher(context)
                onOpened()
            },
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = FolioSpace.MEDIUM.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FolioSpace.MEDIUM.dp),
        ) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (route.isExternalBluetooth) FolioColors.Blue else FolioGlass.raised),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (route.isExternalBluetooth) Icons.Rounded.Headphones else Icons.Rounded.Speaker,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.cc_media_output_switch),
                    color = FolioGlass.secondary,
                    fontSize = FolioType.CAPTION.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                Text(
                    text = routeName,
                    color = Color.White,
                    fontSize = FolioType.SUBHEAD.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Persistent pinned app list (max 4 packages) for the Quick App Shortcuts Control Center widget. */
internal object QuickAppsStore {
    const val MAX_PINNED_APPS = 4
    private const val KEY = "fork_cc_quick_apps"
    val version = MutableStateFlow(0)

    fun load(context: Context): List<String> {
        val raw = context.getSharedPreferences(SettingKeys.PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }.distinct().take(MAX_PINNED_APPS)
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, packages: List<String>) {
        val clean = packages.filter { it.isNotBlank() }.distinct().take(MAX_PINNED_APPS)
        context.getSharedPreferences(SettingKeys.PREFS, Context.MODE_PRIVATE).edit {
            putString(KEY, JSONArray(clean).toString())
        }
        version.value += 1
    }

    internal data class AppChoice(val packageName: String, val label: String)

    fun installedLaunchableApps(context: Context): List<AppChoice> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        }.getOrDefault(emptyList())
        return resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                val label = info.loadLabel(pm).toString().takeIf { it.isNotBlank() } ?: pkg
                AppChoice(pkg, label)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }
}

/** Quick App Shortcuts Control Center widget (`2x1` or `4x1`) launching up to 4 pinned apps over any app (#Task 2.5). */
@Composable
internal fun QuickAppShortcutsModule(
    modifier: Modifier,
    editing: Boolean,
    onLaunchPackage: (String) -> Unit,
) {
    val context = LocalContext.current
    val storeVersion by QuickAppsStore.version.collectAsState()
    val pinned = remember(storeVersion) { QuickAppsStore.load(context) }
    var pickerOpen by remember { mutableStateOf(false) }

    if (pickerOpen) {
        QuickAppsPickerDialog(
            initialSelected = pinned,
            onDismiss = { pickerOpen = false },
            onSave = { next ->
                QuickAppsStore.save(context, next)
                pickerOpen = false
            },
        )
    }

    CcGlassModuleSurface(
        modifier
            .testTag("cc-module-quick-apps")
            .then(
                if (editing || pinned.isEmpty()) Modifier.clickable(role = Role.Button) { pickerOpen = true } else Modifier,
            ),
    ) {
        if (pinned.isEmpty()) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = FolioSpace.MEDIUM.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(FolioSpace.SMALL.dp))
                Text(
                    text = stringResource(R.string.cc_quick_apps_empty),
                    color = Color.White,
                    fontSize = FolioType.FOOTNOTE.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        } else {
            val pm = context.packageManager
            Row(
                Modifier.fillMaxSize().padding(horizontal = FolioSpace.SMALL.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                pinned.forEach { pkg ->
                    val label = remember(pkg) {
                        runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
                    }
                    val iconBitmap = remember(pkg) {
                        runCatching { pm.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull()
                    }
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(FolioRadius.CARD.dp))
                            .background(FolioGlass.raised)
                            .clickable(role = Role.Button, onClickLabel = label) {
                                if (editing) pickerOpen = true else onLaunchPackage(pkg)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (iconBitmap != null) {
                            Image(iconBitmap, label, Modifier.size(32.dp).clip(RoundedCornerShape(FolioRadius.CONTROL.dp)))
                        } else {
                            Text(
                                text = label.take(2).uppercase(),
                                color = Color.White,
                                fontSize = FolioType.FOOTNOTE.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickAppsPickerDialog(
    initialSelected: List<String>,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit,
) {
    val context = LocalContext.current
    val apps = remember { QuickAppsStore.installedLaunchableApps(context) }
    var selected by remember { mutableStateOf(initialSelected) }
    val pm = context.packageManager

    FolioDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        FolioDialogWindow(dim = 0.45f, blurRadiusDp = 24)
        Box(
            Modifier
                .fillMaxSize()
                .background(FolioGlass.scrim)
                .clickable(onClick = onDismiss)
                .padding(FolioSpace.LARGE.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .heightIn(max = 560.dp)
                    .clip(RoundedCornerShape(FolioRadius.PANEL.dp))
                    .background(FolioGlass.card)
                    .border(FolioGlass.edge, RoundedCornerShape(FolioRadius.PANEL.dp))
                    .clickable(enabled = false) {}
                    .padding(FolioSpace.LARGE.dp),
                verticalArrangement = Arrangement.spacedBy(FolioSpace.MEDIUM.dp),
            ) {
                Text(
                    text = stringResource(R.string.cc_quick_apps_picker_title),
                    color = Color.White,
                    fontSize = FolioType.TITLE3.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.cc_quick_apps_picker_note, QuickAppsStore.MAX_PINNED_APPS),
                    color = FolioGlass.secondary,
                    fontSize = FolioType.FOOTNOTE.sp,
                )
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
                    verticalArrangement = Arrangement.spacedBy(FolioSpace.MEDIUM.dp),
                ) {
                    items(apps, key = { it.packageName }) { app ->
                        val checked = app.packageName in selected
                        val bmp = remember(app.packageName) {
                            runCatching { pm.getApplicationIcon(app.packageName).toBitmap(96, 96).asImageBitmap() }.getOrNull()
                        }
                        Column(
                            Modifier
                                .clip(RoundedCornerShape(FolioRadius.CARD.dp))
                                .background(if (checked) FolioColors.Blue.copy(alpha = .28f) else FolioGlass.raised)
                                .border(
                                    FolioSpace.HAIR.dp,
                                    if (checked) FolioColors.Blue else Color.Transparent,
                                    RoundedCornerShape(FolioRadius.CARD.dp),
                                )
                                .clickable(role = Role.Checkbox) {
                                    selected = if (checked) {
                                        selected - app.packageName
                                    } else if (selected.size < QuickAppsStore.MAX_PINNED_APPS) {
                                        selected + app.packageName
                                    } else {
                                        selected
                                    }
                                }
                                .padding(FolioSpace.SMALL.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp),
                        ) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                if (bmp != null) {
                                    Image(bmp, null, Modifier.size(36.dp).clip(RoundedCornerShape(FolioRadius.CONTROL.dp)))
                                } else {
                                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(FolioRadius.CONTROL.dp)).background(FolioGlass.scrim))
                                }
                                if (checked) {
                                    Box(
                                        Modifier.size(16.dp).clip(CircleShape).background(FolioColors.Blue),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(12.dp))
                                    }
                                }
                            }
                            Text(
                                text = app.label,
                                color = Color.White,
                                fontSize = FolioType.GROUP_LABEL.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FolioSpace.COMPACT.dp)) {
                    FolioButton(
                        text = stringResource(R.string.cancel),
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        style = FolioButtonStyle.TONAL,
                    )
                    FolioButton(
                        text = stringResource(R.string.done),
                        onClick = { onSave(selected) },
                        modifier = Modifier.weight(1f),
                        style = FolioButtonStyle.FILLED,
                    )
                }
            }
        }
    }
}
