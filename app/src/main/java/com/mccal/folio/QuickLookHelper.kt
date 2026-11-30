package com.mccal.folio

import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Process
import java.net.URI
import java.net.URISyntaxException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Fix #13: bind Quick Look only to active Spotlight providers.
 * LocalFile wired only when a MediaStore/local file provider is active.
 */
sealed interface QuickLookItem {
    val title: String

    data class App(
        override val title: String,
        val packageName: String,
        val versionName: String?,
        val shortcuts: List<QuickLookShortcut> = emptyList(),
    ) : QuickLookItem

    data class WebLink(
        override val title: String,
        val url: String,
    ) : QuickLookItem

    data class Contact(
        override val title: String,
        val phone: String?,
        val email: String?,
        val lookupUri: Uri?,
    ) : QuickLookItem

    data class TextResult(
        override val title: String,
        val body: String,
    ) : QuickLookItem
}

data class QuickLookShortcut(
    val id: String,
    val label: String,
)

object QuickLookHelper {

    /**
     * Pure-JVM friendly host extraction: java.net.URI, no android.net.Uri mocking needed.
     * Returns host (or trimmed fallback) plus https flag.
     */
    fun safeDisplayHost(rawUrl: String): Pair<String, Boolean> {
        val trimmed = rawUrl.trim()
        val parsed = try {
            URI(trimmed)
        } catch (_: URISyntaxException) {
            null
        }
        val host = parsed?.host?.takeIf { it.isNotBlank() } ?: trimmed.take(48)
        val isHttps = parsed != null && parsed.scheme.equals("https", ignoreCase = true)
        return host to isHttps
    }

    fun truncatePreviewText(raw: String, maxChars: Int = 600): String {
        val cleaned = raw.trim()
        return if (cleaned.length <= maxChars) cleaned else cleaned.take(maxChars - 1) + "\u2026"
    }

    /** Permission-safe shortcuts: hasShortcutHostPermission() + runCatching, never throws SecurityException. */
    suspend fun loadAppShortcutsSafely(
        context: Context,
        packageName: String,
        maxCount: Int = 4,
    ): List<QuickLookShortcut> = withContext(Dispatchers.IO) {
        runCatching {
            val launcherApps = context.getSystemService(LauncherApps::class.java)
                ?: return@runCatching emptyList()
            if (!launcherApps.hasShortcutHostPermission()) return@runCatching emptyList()
            val query = LauncherApps.ShortcutQuery().apply {
                setPackage(packageName)
                setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                )
            }
            launcherApps.getShortcuts(query, Process.myUserHandle())
                .orEmpty()
                .take(maxCount)
                .map { info ->
                    QuickLookShortcut(
                        id = info.id,
                        label = (info.shortLabel ?: info.longLabel ?: info.id).toString(),
                    )
                }
        }.getOrDefault(emptyList())
    }

    /** Memory-safe downsample: bounds pass, then power-of-two sampling, runCatching around decode. */
    suspend fun loadDownsampledThumbnail(
        context: Context,
        uri: Uri,
        targetPx: Int = 512,
    ): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (w <= 0 || h <= 0) return@runCatching null
            var sample = 1
            while (maxOf(w, h) / (sample * 2) >= targetPx) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }.getOrNull()
    }
}
