package com.folioplus.fork.slab

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mccal.folio.DarkDuoPalette
import com.mccal.folio.FolioColors
import com.mccal.folio.FolioRadius
import com.mccal.folio.FolioSpace
import com.mccal.folio.FolioType
import com.mccal.folio.GlassLook
import com.mccal.folio.LightDuoPalette
import com.mccal.folio.LocalDuoPalette
import com.mccal.folio.LocalGlassLook
import com.mccal.folio.LocalWallpaperTone
import com.mccal.folio.R
import com.mccal.folio.WallpaperTone

/**
 * Dual-wallpaper Liquid Glass previews validating Slab-Phone Side Bar proportions and
 * Classic iOS Bottom Dock + Top Dynamic Island legibility over dark and light backgrounds.
 */
@Composable
internal fun SlabLayoutPreviewCanvas(
    mode: SlabLayoutMode,
    lightWallpaper: Boolean,
) {
    val tone = WallpaperTone(prefersDarkText = lightWallpaper)
    val palette = if (lightWallpaper) LightDuoPalette else DarkDuoPalette
    val glassLook = GlassLook()
    val backdrop = if (lightWallpaper) {
        Brush.verticalGradient(listOf(FolioColors.CyanLight, FolioColors.BlueOnDark, Color.White))
    } else {
        Brush.verticalGradient(listOf(FolioColors.SurfaceLowest, FolioColors.SecondaryBackground, FolioColors.BlueDeep))
    }

    CompositionLocalProvider(
        LocalWallpaperTone provides tone,
        LocalDuoPalette provides palette,
        LocalGlassLook provides glassLook,
    ) {
        val ink = palette.ink
        val capsule = palette.glass
        Box(
            Modifier
                .fillMaxSize()
                .background(backdrop)
                .padding(horizontal = FolioSpace.MEDIUM.dp, vertical = FolioSpace.XL.dp),
        ) {
            if (mode == SlabLayoutMode.CLASSIC_BOTTOM_DOCK) {
                // Classic Top Dynamic Island centered around front cutout
                Row(
                    Modifier
                        .align(Alignment.TopCenter)
                        .height(34.dp)
                        .width(172.dp)
                        .clip(CircleShape)
                        .background(Color.Black)
                        .border(1.dp, glassLook.outlineColor, CircleShape)
                        .padding(horizontal = FolioSpace.COMFY.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Icon(Icons.Rounded.MusicNote, null, tint = FolioColors.Green, modifier = Modifier.size(FolioSpace.LARGE.dp))
                    Box(Modifier.size(FolioSpace.LARGE.dp).clip(CircleShape).background(FolioColors.SurfaceLowest))
                    Text("3:12", color = Color.White, fontSize = FolioType.CAPTION.sp, fontWeight = FontWeight.SemiBold) // english-only
                }
            }

            Row(
                Modifier
                    .fillMaxSize()
                    .padding(top = if (mode == SlabLayoutMode.CLASSIC_BOTTOM_DOCK) 52.dp else FolioSpace.LARGE.dp),
            ) {
                // 4-column home grid area
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(end = if (mode == SlabLayoutMode.SIDE_BAR) FolioSpace.COMPACT.dp else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(FolioSpace.LARGE.dp),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(148.dp)
                            .clip(RoundedCornerShape(FolioRadius.PANEL.dp))
                            .background(capsule)
                            .border(1.dp, glassLook.outlineColor, RoundedCornerShape(FolioRadius.PANEL.dp))
                            .padding(FolioSpace.LARGE.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp)) {
                            Text(
                                text = stringResource(R.string.folio),
                                color = ink,
                                fontSize = FolioType.TITLE3.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(mode.labelRes),
                                color = ink.copy(alpha = .72f),
                                fontSize = FolioType.FOOTNOTE.sp,
                            )
                        }
                    }

                    repeat(2) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            repeat(4) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        Modifier
                                            .size(52.dp)
                                            .clip(RoundedCornerShape(FolioRadius.CARD.dp))
                                            .background(capsule)
                                            .border(1.dp, glassLook.outlineColor, RoundedCornerShape(FolioRadius.CARD.dp)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Rounded.Apps, null, tint = ink)
                                    }
                                    Spacer(Modifier.height(FolioSpace.TINY.dp))
                                    Text(
                                        text = stringResource(R.string.apps),
                                        color = ink,
                                        fontSize = FolioType.CAPTION.sp,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    if (mode == SlabLayoutMode.CLASSIC_BOTTOM_DOCK) {
                        // Classic iOS Bottom Dock pill
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(72.dp)
                                .clip(RoundedCornerShape(FolioRadius.RAIL.dp))
                                .background(capsule)
                                .border(1.dp, glassLook.outlineColor, RoundedCornerShape(FolioRadius.RAIL.dp))
                                .padding(horizontal = FolioSpace.LARGE.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            listOf(Icons.Rounded.Call, Icons.AutoMirrored.Rounded.Message, Icons.Rounded.Explore, Icons.Rounded.CameraAlt).forEach { icon ->
                                Box(
                                    Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(FolioRadius.CARD.dp))
                                        .background(Color.White.copy(alpha = .16f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(icon, null, tint = ink)
                                }
                            }
                        }
                    }

                    // Search / Page controls strip
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = FolioSpace.SMALL.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(capsule)
                                .border(1.dp, glassLook.outlineColor, CircleShape)
                                .padding(horizontal = FolioSpace.LARGE.dp, vertical = FolioSpace.SNUG.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp)) {
                                Icon(Icons.Rounded.Search, null, tint = ink, modifier = Modifier.size(FolioSpace.LARGE.dp))
                                Text(stringResource(R.string.search), color = ink, fontSize = FolioType.FOOTNOTE.sp)
                            }
                        }
                    }
                }

                // Side Bar (StatusRail + vertical glass dock with edge buffer)
                if (mode == SlabLayoutMode.SIDE_BAR) {
                    Column(
                        Modifier
                            .width(62.dp)
                            .fillMaxHeight()
                            .padding(end = FolioSpace.TINY.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(FolioSpace.MEDIUM.dp),
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(FolioRadius.RAIL.dp))
                                .background(capsule)
                                .border(1.dp, glassLook.outlineColor, RoundedCornerShape(FolioRadius.RAIL.dp))
                                .padding(vertical = FolioSpace.MEDIUM.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp),
                        ) {
                            Text("12:18", color = ink, fontSize = FolioType.SUBHEAD.sp, fontWeight = FontWeight.SemiBold) // english-only
                            Icon(Icons.Rounded.BatteryFull, null, tint = FolioColors.Green, modifier = Modifier.size(FolioSpace.LARGE.dp))
                        }

                        Column(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(FolioRadius.RAIL.dp))
                                .background(capsule)
                                .border(1.dp, glassLook.outlineColor, RoundedCornerShape(FolioRadius.RAIL.dp))
                                .padding(vertical = FolioSpace.MEDIUM.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            listOf(Icons.Rounded.Call, Icons.AutoMirrored.Rounded.Message, Icons.Rounded.Explore, Icons.Rounded.CameraAlt).forEach { icon ->
                                Box(
                                    Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(FolioRadius.CARD.dp))
                                        .background(Color.White.copy(alpha = .14f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(icon, null, tint = ink)
                                }
                            }
                        }

                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(capsule)
                                .border(1.dp, glassLook.outlineColor, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Home, null, tint = ink)
                        }
                    }
                }
            }
        }
    }
}
