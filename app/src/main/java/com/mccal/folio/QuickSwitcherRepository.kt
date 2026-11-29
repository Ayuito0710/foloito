package com.mccal.folio

import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import com.folioplus.fork.root.RootSystemBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
internal data class QuickSwitchItem(
    val app: AppEntry,
    val lastUsedEpochMs: Long,
    val source: Source,
) {
    enum class Source { USAGE_STATS, ROOT_RECENTS, DUOLIO_HISTORY }
}

/**
 * Real multi-source recent-app engine (#Step 7 Pillar 6). Zero mock data:
 * Tier 1: Rooted AOSP `dumpsys activity recents` (cached 3.5s, strictly when root is already granted)
 * Tier 2: Android `UsageStatsManager` (when Usage Access is granted)
 * Tier 3: Duolio's local `RecentApps` launch history
 */
internal object QuickSwitcherRepository {
    private const val LOOKBACK_MS = 24L * 60L * 60L * 1000L
    private const val ROOT_CACHE_TTL_MS = 3_500L

    @Volatile private var cachedRootOrder: List<String> = emptyList()
    @Volatile private var cachedRootAtMs: Long = 0L

    suspend fun loadRecentApps(
        context: Context,
        installedApps: List<AppEntry>,
        hiddenAppIds: Set<String>,
        maxCount: Int = 8,
    ): List<QuickSwitchItem> = withContext(Dispatchers.IO) {
        val ownPkg = context.packageName
        val eligible = installedApps.filter { it.id !in hiddenAppIds && it.packageName != ownPkg }
        val byId = eligible.associateBy { it.id }
        val byPkg = eligible.groupBy { it.packageName }.mapValues { (_, list) ->
            list.firstOrNull { !it.isWork && !it.isShortcut } ?: list.first()
        }

        val merged = linkedMapOf<String, QuickSwitchItem>()

        // Tier 1: Optional Rooted AOSP real task stack order
        val rootPkgs = readRootRecentPackagesCached(context)
        val now = System.currentTimeMillis()
        rootPkgs.forEachIndexed { index, pkg ->
            val app = byPkg[pkg] ?: return@forEachIndexed
            if (app.id !in merged) {
                merged[app.id] = QuickSwitchItem(
                    app = app,
                    lastUsedEpochMs = now - (index * 1_000L),
                    source = QuickSwitchItem.Source.ROOT_RECENTS,
                )
            }
        }

        // Tier 2: Android UsageStatsManager
        val usageMap = queryUsageStatsRecent(context)
        usageMap.entries
            .sortedByDescending { it.value }
            .forEach { (pkg, lastUsed) ->
                val app = byPkg[pkg] ?: return@forEach
                val existing = merged[app.id]
                if (existing == null) {
                    merged[app.id] = QuickSwitchItem(app, lastUsed, QuickSwitchItem.Source.USAGE_STATS)
                } else if (existing.source == QuickSwitchItem.Source.ROOT_RECENTS && lastUsed > 0L) {
                    merged[app.id] = existing.copy(lastUsedEpochMs = lastUsed)
                }
            }

        // Tier 3: Duolio's zero-permission local RecentApps history fallback
        val localRecentIds = RecentApps.load(context)
        localRecentIds.forEach { appId ->
            val app = byId[appId] ?: return@forEach
            if (app.id !in merged) {
                merged[app.id] = QuickSwitchItem(
                    app = app,
                    lastUsedEpochMs = 0L,
                    source = QuickSwitchItem.Source.DUOLIO_HISTORY,
                )
            }
        }

        merged.values.take(maxCount)
    }

    private fun queryUsageStatsRecent(context: Context): Map<String, Long> = runCatching {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyMap()
        val end = System.currentTimeMillis()
        val start = end - LOOKBACK_MS
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end).orEmpty()
        buildMap {
            for (s in stats) {
                if (s.lastTimeUsed <= 0L || s.packageName.isNullOrBlank()) continue
                val prev = this[s.packageName] ?: 0L
                if (s.lastTimeUsed > prev) put(s.packageName, s.lastTimeUsed)
            }
        }
    }.getOrDefault(emptyMap())

    /** Pure parser helper for `dumpsys activity recents` lines. */
    internal fun parseDumpsysRecentPackages(stdout: String, maxCount: Int = 12): List<String> {
        val regex = Regex("""realActivity=([a-zA-Z0-9_.]+)/""")
        val out = LinkedHashSet<String>()
        for (line in stdout.lineSequence()) {
            val match = regex.find(line) ?: continue
            val pkg = match.groupValues[1]
            if (pkg.isNotBlank() && !pkg.startsWith("com.android.systemui")) {
                out.add(pkg)
                if (out.size >= maxCount) break
            }
        }
        return out.toList()
    }

    private fun readRootRecentPackagesCached(context: Context): List<String> {
        val nowMono = SystemClock.elapsedRealtime()
        if (nowMono - cachedRootAtMs < ROOT_CACHE_TTL_MS) return cachedRootOrder
        val result = runCatching {
            if (!RootSystemBridge.isRootReadyNow(context) || !RootSystemBridge.engine.canAttemptRoot(context)) {
                return emptyList()
            }
            val execResult = RootSystemBridge.engine.execRawSync(
                command = "dumpsys activity recents | grep -m 16 'realActivity='",
                timeoutMs = 1500L,
            )
            if (execResult.success) parseDumpsysRecentPackages(execResult.stdout) else emptyList()
        }.getOrDefault(emptyList())
        cachedRootOrder = result
        cachedRootAtMs = nowMono
        return result
    }

    internal fun formatRelativeAge(lastUsedEpochMs: Long, nowEpochMs: Long): RelativeAge {
        if (lastUsedEpochMs <= 0L) return RelativeAge.Recent
        val diffSec = ((nowEpochMs - lastUsedEpochMs).coerceAtLeast(0L)) / 1000L
        return when {
            diffSec < 60L -> RelativeAge.JustNow
            diffSec < 3600L -> RelativeAge.Minutes((diffSec / 60L).toInt())
            diffSec < 86_400L -> RelativeAge.Hours((diffSec / 3600L).toInt())
            else -> RelativeAge.Recent
        }
    }

    internal sealed interface RelativeAge {
        data object JustNow : RelativeAge
        data class Minutes(val count: Int) : RelativeAge
        data class Hours(val count: Int) : RelativeAge
        data object Recent : RelativeAge
    }
}
