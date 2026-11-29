package com.folioplus.fork.previews

import android.media.AudioManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folioplus.fork.controlcenter.HardwareTelemetryModule
import com.folioplus.fork.controlcenter.HardwareTelemetrySample
import com.folioplus.fork.controlcenter.MediaOutputSwitcherModule
import com.folioplus.fork.controlcenter.RootPowerSheetContent
import com.folioplus.fork.controlcenter.SeparateVolumeSlidersModule
import com.folioplus.fork.glass.GlassSurfaceRole
import com.folioplus.fork.glass.LiquidGlassInteractivePreviewCard
import com.folioplus.fork.glass.LiquidGlassLook
import com.folioplus.fork.glass.LiquidGlassSurface
import com.folioplus.fork.overlay.TopTriggerConfig
import com.folioplus.fork.overlay.TopTriggerInlineBoundaryCard
import com.folioplus.fork.root.RootPowerAction
import com.folioplus.fork.slab.SlabLayoutMode
import com.folioplus.fork.slab.SlabLayoutPreviewCanvas
import com.folioplus.fork.status.PrivacyDotCrown
import com.folioplus.fork.status.PrivacySensorKind
import com.folioplus.fork.status.RingerCycleMode
import com.folioplus.fork.status.StatusAdaptiveDivider
import com.folioplus.fork.status.StatusModulesSnapshot
import com.folioplus.fork.status.StatusModulesTray
import com.mccal.folio.CcLook
import com.mccal.folio.FolioColors
import com.mccal.folio.FolioRadius
import com.mccal.folio.FolioSpace
import com.mccal.folio.FolioType
import com.mccal.folio.LocalCcLook
import com.mccal.folio.LocalWallpaperTone
import com.mccal.folio.StatusStyle
import com.mccal.folio.WallpaperTone

@Preview(name = "Slab Side Bar — Dark Wallpaper", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
private fun SlabSideBarDarkWallpaperPreview() = SlabLayoutPreviewCanvas(SlabLayoutMode.SIDE_BAR, lightWallpaper = false)

@Preview(name = "Slab Side Bar — Light Wallpaper", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
private fun SlabSideBarLightWallpaperPreview() = SlabLayoutPreviewCanvas(SlabLayoutMode.SIDE_BAR, lightWallpaper = true)

@Preview(name = "Slab Classic Dock — Dark Wallpaper", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
private fun SlabClassicDockDarkWallpaperPreview() = SlabLayoutPreviewCanvas(SlabLayoutMode.CLASSIC_BOTTOM_DOCK, lightWallpaper = false)

@Preview(name = "Slab Classic Dock — Light Wallpaper", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
private fun SlabClassicDockLightWallpaperPreview() = SlabLayoutPreviewCanvas(SlabLayoutMode.CLASSIC_BOTTOM_DOCK, lightWallpaper = true)

@Preview(name = "Expanded Control Center Widgets — Dark", showBackground = true, widthDp = 412, heightDp = 360)
@Composable
private fun ControlCenterWidgetsDarkPreview() {
    CompositionLocalProvider(
        LocalWallpaperTone provides WallpaperTone(prefersDarkText = false),
        LocalCcLook provides CcLook.CLEAR,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(FolioColors.SurfaceLowest, FolioColors.SecondaryBackground)))
                .padding(FolioSpace.LARGE.dp),
            verticalArrangement = Arrangement.spacedBy(FolioSpace.MEDIUM.dp),
        ) {
            val sample = HardwareTelemetrySample(
                batteryTempC = 34.2f,
                charging = true,
                batteryWatts = 24.5f,
                usedRamBytes = 5_800_000_000L,
                totalRamBytes = 12_000_000_000L,
                cpuUsagePercent = 18,
                downloadBytesPerSec = 1_450_000L,
                uploadBytesPerSec = 240_000L,
            )
            HardwareTelemetryModule(Modifier.fillMaxWidth().height(64.dp), editing = false, previewSample = sample)
            SeparateVolumeSlidersModule(
                modifier = Modifier.fillMaxWidth().height(128.dp),
                ticks = true,
                editing = false,
                readFraction = { stream ->
                    when (stream) {
                        AudioManager.STREAM_MUSIC -> 0.72f
                        AudioManager.STREAM_RING -> 0.55f
                        else -> 0.85f
                    }
                },
                writeFraction = { _, _ -> },
            )
            MediaOutputSwitcherModule(Modifier.fillMaxWidth().height(64.dp), editing = false, previewDeviceName = "Pixel Buds Pro 2") {}
        }
    }
}

@Preview(name = "Expanded Control Center Widgets — Light", showBackground = true, widthDp = 412, heightDp = 360)
@Composable
private fun ControlCenterWidgetsLightPreview() {
    CompositionLocalProvider(
        LocalWallpaperTone provides WallpaperTone(prefersDarkText = true),
        LocalCcLook provides CcLook.FROSTED,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(FolioColors.CyanLight, FolioColors.BlueOnDark)))
                .padding(FolioSpace.LARGE.dp),
            verticalArrangement = Arrangement.spacedBy(FolioSpace.MEDIUM.dp),
        ) {
            val sample = HardwareTelemetrySample(
                batteryTempC = 31.8f,
                charging = false,
                batteryWatts = null,
                batteryCurrentMa = 410,
                usedRamBytes = 4_200_000_000L,
                totalRamBytes = 12_000_000_000L,
                cpuUsagePercent = 9,
                downloadBytesPerSec = 32_000L,
                uploadBytesPerSec = 8_000L,
            )
            HardwareTelemetryModule(Modifier.fillMaxWidth().height(64.dp), editing = false, previewSample = sample)
            SeparateVolumeSlidersModule(
                modifier = Modifier.fillMaxWidth().height(128.dp),
                ticks = true,
                editing = false,
                readFraction = { 0.6f },
                writeFraction = { _, _ -> },
            )
            MediaOutputSwitcherModule(Modifier.fillMaxWidth().height(64.dp), editing = false, previewDeviceName = null) {}
        }
    }
}

@Preview(name = "Root Power Sheet — Normal (Dark)", showBackground = true, widthDp = 412, heightDp = 640)
@Composable
private fun RootPowerSheetNormalPreview() {
    CompositionLocalProvider(LocalWallpaperTone provides WallpaperTone(prefersDarkText = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(FolioColors.SurfaceLowest, FolioColors.SecondaryBackground))),
            contentAlignment = Alignment.Center,
        ) {
            RootPowerSheetContent(
                rootAvailable = true,
                pendingConfirm = null,
                onDismiss = {},
                onTapAction = {},
                onFallbackSystemMenu = {},
            )
        }
    }
}

@Preview(name = "Root Power Sheet — Confirming Reboot (Light)", showBackground = true, widthDp = 412, heightDp = 640)
@Composable
private fun RootPowerSheetConfirmLightPreview() {
    CompositionLocalProvider(LocalWallpaperTone provides WallpaperTone(prefersDarkText = true)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(FolioColors.CyanLight, FolioColors.BlueOnDark))),
            contentAlignment = Alignment.Center,
        ) {
            RootPowerSheetContent(
                rootAvailable = true,
                pendingConfirm = RootPowerAction.REBOOT,
                onDismiss = {},
                onTapAction = {},
                onFallbackSystemMenu = {},
            )
        }
    }
}

@Preview(name = "Liquid Glass Preview — Dark Clear", showBackground = true, widthDp = 380, heightDp = 148)
@Composable
private fun LiquidGlassDarkPreview() {
    CompositionLocalProvider(LocalWallpaperTone provides WallpaperTone(prefersDarkText = false)) {
        Box(Modifier.fillMaxSize().background(FolioColors.SurfaceLowest).padding(FolioSpace.MEDIUM.dp)) {
            LiquidGlassInteractivePreviewCard(level = 0.0f, tintColor = null, solid = false)
        }
    }
}

@Preview(name = "Liquid Glass Preview — Pastel Tinted", showBackground = true, widthDp = 380, heightDp = 148)
@Composable
private fun LiquidGlassLightPreview() {
    CompositionLocalProvider(LocalWallpaperTone provides WallpaperTone(prefersDarkText = true)) {
        Box(Modifier.fillMaxSize().background(FolioColors.CyanLight).padding(FolioSpace.MEDIUM.dp)) {
            LiquidGlassInteractivePreviewCard(level = 0.65f, tintColor = FolioColors.BlueOnDark, solid = false)
        }
    }
}

@Preview(name = "Top Trigger Guide — Dark Wallpaper", showBackground = true, widthDp = 412, heightDp = 160)
@Composable
private fun TopTriggerGuideDarkPreview() {
    CompositionLocalProvider(LocalWallpaperTone provides WallpaperTone(prefersDarkText = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(FolioColors.SurfaceLowest, FolioColors.SecondaryBackground)))
                .padding(FolioSpace.MEDIUM.dp),
        ) {
            TopTriggerInlineBoundaryCard(TopTriggerConfig(heightDp = 36f, splitFraction = 0.35f, sideInsetDp = 16f, showPreviewGuide = true))
        }
    }
}

@Preview(name = "Top Trigger Guide — Light Wallpaper", showBackground = true, widthDp = 412, heightDp = 160)
@Composable
private fun TopTriggerGuideLightPreview() {
    CompositionLocalProvider(LocalWallpaperTone provides WallpaperTone(prefersDarkText = true)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(FolioColors.CyanLight, FolioColors.BlueOnDark)))
                .padding(FolioSpace.MEDIUM.dp),
        ) {
            TopTriggerInlineBoundaryCard(TopTriggerConfig(heightDp = 32f, splitFraction = 0.5f, sideInsetDp = 24f, showPreviewGuide = true))
        }
    }
}

@Preview(name = "Status Modules Tray — Dark Wallpaper", showBackground = true, widthDp = 96, heightDp = 260)
@Composable
private fun StatusModulesTrayDarkPreview() {
    val style = StatusStyle(
        showSot = true,
        showVpnDns = true,
        showTwsBattery = true,
        showRingerModule = true,
        showPrivacyDot = true,
        showUnreadCount = true,
    )
    val sample = StatusModulesSnapshot(
        sotMinutes = 134,
        vpnActive = false,
        privateDnsActive = true,
        twsBatteryPercent = 85,
        twsConnected = true,
        ringerMode = RingerCycleMode.VIBRATE,
        activePrivacySensors = setOf(PrivacySensorKind.CAMERA),
        unreadCount = 12,
        notificationAccessGranted = true,
    )
    CompositionLocalProvider(LocalWallpaperTone provides WallpaperTone(prefersDarkText = false)) {
        Box(Modifier.fillMaxSize().background(FolioColors.SurfaceLowest).padding(FolioSpace.MEDIUM.dp), contentAlignment = Alignment.Center) {
            LiquidGlassSurface(
                role = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
                cornerRadius = FolioRadius.RAIL.dp,
                look = LiquidGlassLook.resolve(0.50f, onLight = false, solid = false),
                modifier = Modifier.width(68.dp),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = FolioSpace.SMALL.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(FolioSpace.SNUG.dp),
                ) {
                    PrivacyDotCrown(sample.activePrivacySensors, enabled = true)
                    Text("09:41", color = Color.White, fontSize = FolioType.CALLOUT.sp, fontWeight = FontWeight.SemiBold) // english-only
                    StatusAdaptiveDivider(onLight = false, ink = Color.White)
                    StatusModulesTray(
                        style = style,
                        snapshot = sample,
                        ink = Color.White,
                        onLight = false,
                        fontScale = 1f,
                        maxTrayHeightDp = 160f,
                        onCycleRinger = {},
                    )
                }
            }
        }
    }
}

@Preview(name = "Status Modules Tray — Pastel Clear", showBackground = true, widthDp = 96, heightDp = 260)
@Composable
private fun StatusModulesTrayLightPreview() {
    val style = StatusStyle(
        showSot = true,
        showVpnDns = true,
        showTwsBattery = true,
        showRingerModule = true,
        showPrivacyDot = true,
        showUnreadCount = true,
    )
    val sample = StatusModulesSnapshot(
        sotMinutes = 48,
        vpnActive = true,
        privateDnsActive = true,
        twsBatteryPercent = 15,
        twsConnected = true,
        ringerMode = RingerCycleMode.DND,
        activePrivacySensors = setOf(PrivacySensorKind.MIC, PrivacySensorKind.GPS),
        unreadCount = 124,
        notificationAccessGranted = true,
    )
    CompositionLocalProvider(LocalWallpaperTone provides WallpaperTone(prefersDarkText = true)) {
        Box(Modifier.fillMaxSize().background(FolioColors.CyanLight).padding(FolioSpace.MEDIUM.dp), contentAlignment = Alignment.Center) {
            LiquidGlassSurface(
                role = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
                cornerRadius = FolioRadius.RAIL.dp,
                look = LiquidGlassLook.resolve(0.25f, onLight = true, solid = false),
                modifier = Modifier.width(68.dp),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = FolioSpace.SMALL.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(FolioSpace.SNUG.dp),
                ) {
                    PrivacyDotCrown(sample.activePrivacySensors, enabled = true)
                    Text("09:41", color = Color.White, fontSize = FolioType.CALLOUT.sp, fontWeight = FontWeight.SemiBold) // english-only
                    StatusAdaptiveDivider(onLight = true, ink = Color.White)
                    StatusModulesTray(
                        style = style,
                        snapshot = sample,
                        ink = Color.White,
                        onLight = true,
                        fontScale = 1f,
                        maxTrayHeightDp = 160f,
                        onCycleRinger = {},
                    )
                }
            }
        }
    }
}
