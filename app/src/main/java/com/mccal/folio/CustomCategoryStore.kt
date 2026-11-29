package com.mccal.folio

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class CustomAppCategory(
    val id: String,
    val name: String,
    val order: Int = 0,
)

/**
 * Full user customization overlay on top of Duolio's automatic App Library categorization:
 *  - [customCategories]: User-created category folders (unique IDs prefixed `"custom_"`).
 *  - [renamedDefaults]: Optional custom display names for built-in [LibraryCategory] folders (key = enum name).
 *  - [hiddenDefaults]: Built-in category enum names deleted/hidden by the user; their apps
 *    automatically fall back to [LibraryCategory.OTHER] unless explicitly assigned elsewhere.
 *  - [appAssignments]: Explicit per-app folder assignment (`appId` -> categoryKey, where categoryKey
 *    is either a `LibraryCategory.name` OR a `CustomAppCategory.id`).
 */
@Immutable
data class AppCategoryConfig(
    val customCategories: List<CustomAppCategory> = emptyList(),
    val renamedDefaults: Map<String, String> = emptyMap(),
    val hiddenDefaults: Set<String> = emptySet(),
    val appAssignments: Map<String, String> = emptyMap(),
) {
    val isEmpty: Boolean
        get() = customCategories.isEmpty() && renamedDefaults.isEmpty() && hiddenDefaults.isEmpty() && appAssignments.isEmpty()
}

@Immutable
data class ResolvedCategoryGroup(
    val key: String,
    val title: String,
    val isCustom: Boolean,
    val apps: List<AppEntry>,
)

internal object CustomCategoryLogic {
    fun createCategory(
        config: AppCategoryConfig,
        rawName: String,
        id: String = "custom_${System.currentTimeMillis()}",
    ): AppCategoryConfig {
        val clean = rawName.trim().take(32)
        if (clean.isEmpty()) return config
        val nextOrder = (config.customCategories.maxOfOrNull { it.order } ?: -1) + 1
        return config.copy(customCategories = config.customCategories + CustomAppCategory(id, clean, nextOrder))
    }

    fun renameCategory(
        config: AppCategoryConfig,
        categoryKey: String,
        newRawName: String,
    ): AppCategoryConfig {
        val clean = newRawName.trim().take(32)
        if (clean.isEmpty()) return config
        val isCustom = config.customCategories.any { it.id == categoryKey }
        return if (isCustom) {
            config.copy(
                customCategories = config.customCategories.map {
                    if (it.id == categoryKey) it.copy(name = clean) else it
                },
            )
        } else {
            config.copy(renamedDefaults = config.renamedDefaults + (categoryKey to clean))
        }
    }

    /**
     * Deletes a custom folder (removing its assignments so apps safely revert to auto/Other)
     * OR hides a built-in default folder (preserving `OTHER` so no app is ever orphaned!).
     */
    fun deleteCategory(config: AppCategoryConfig, categoryKey: String): AppCategoryConfig {
        if (categoryKey == LibraryCategory.OTHER.name) return config
        val isCustom = config.customCategories.any { it.id == categoryKey }
        val cleanedAssignments = config.appAssignments.filterValues { it != categoryKey }
        return if (isCustom) {
            config.copy(
                customCategories = config.customCategories.filterNot { it.id == categoryKey },
                appAssignments = cleanedAssignments,
            )
        } else {
            config.copy(
                hiddenDefaults = config.hiddenDefaults + categoryKey,
                renamedDefaults = config.renamedDefaults - categoryKey,
                appAssignments = cleanedAssignments,
            )
        }
    }

    fun assignApp(
        config: AppCategoryConfig,
        appId: String,
        targetCategoryKey: String,
    ): AppCategoryConfig {
        val unhidden = config.hiddenDefaults - targetCategoryKey
        return config.copy(
            hiddenDefaults = unhidden,
            appAssignments = config.appAssignments + (appId to targetCategoryKey),
        )
    }

    fun unassignApp(config: AppCategoryConfig, appId: String): AppCategoryConfig =
        config.copy(appAssignments = config.appAssignments - appId)

    /**
     * Resolves the final grouped category buckets `(categoryKey, displayTitle, apps)` in display order.
     * Guarantees EVERY visible app appears in EXACTLY ONE category (zero orphaned or duplicate apps).
     */
    fun resolveGroups(
        apps: List<AppEntry>,
        config: AppCategoryConfig,
        autoCategoryOf: (AppEntry) -> LibraryCategory,
        defaultTitleOf: (LibraryCategory) -> String,
    ): List<ResolvedCategoryGroup> {
        val validCustomIds = config.customCategories.map { it.id }.toSet()
        val buckets = linkedMapOf<String, MutableList<AppEntry>>()

        config.customCategories.sortedBy { it.order }.forEach { buckets[it.id] = mutableListOf() }
        LibraryCategory.entries
            .filter { it != LibraryCategory.SUGGESTIONS && it.name !in config.hiddenDefaults }
            .forEach { buckets.putIfAbsent(it.name, mutableListOf()) }
        buckets.putIfAbsent(LibraryCategory.OTHER.name, mutableListOf())

        for (app in apps) {
            val overrideKey = config.appAssignments[app.id]
            val targetKey = when {
                overrideKey != null && (
                    overrideKey in validCustomIds ||
                        (LibraryCategory.entries.any { it.name == overrideKey } && overrideKey !in config.hiddenDefaults)
                    ) -> overrideKey
                else -> {
                    val auto = autoCategoryOf(app)
                    if (auto.name in config.hiddenDefaults) LibraryCategory.OTHER.name else auto.name
                }
            }
            buckets.getOrPut(targetKey) { mutableListOf() }.add(app)
        }

        val customById = config.customCategories.associateBy { it.id }
        return buckets.entries.mapNotNull { (key, list) ->
            if (list.isEmpty()) return@mapNotNull null
            val custom = customById[key]
            val title = custom?.name
                ?: config.renamedDefaults[key]
                ?: LibraryCategory.entries.firstOrNull { it.name == key }?.let(defaultTitleOf)
                ?: key
            ResolvedCategoryGroup(
                key = key,
                title = title,
                isCustom = custom != null,
                apps = list.sortedBy { it.label.lowercase() },
            )
        }
    }

    fun toJson(config: AppCategoryConfig): JSONObject = JSONObject().apply {
        put(
            "custom",
            JSONArray().apply {
                config.customCategories.forEach { c ->
                    put(JSONObject().put("id", c.id).put("name", c.name).put("order", c.order))
                }
            },
        )
        put("renamed", JSONObject().apply { config.renamedDefaults.forEach { (k, v) -> put(k, v) } })
        put("hidden", JSONArray().apply { config.hiddenDefaults.forEach { put(it) } })
        put("assign", JSONObject().apply { config.appAssignments.forEach { (k, v) -> put(k, v) } })
    }

    fun fromJson(obj: JSONObject?): AppCategoryConfig {
        if (obj == null) return AppCategoryConfig()
        val custom = buildList {
            val arr = obj.optJSONArray("custom")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = item.optString("name").takeIf { it.isNotBlank() } ?: continue
                    add(CustomAppCategory(id, name, item.optInt("order", i)))
                }
            }
        }
        val renamed = buildMap {
            val r = obj.optJSONObject("renamed")
            r?.keys()?.forEach { k -> r.optString(k).takeIf { it.isNotBlank() }?.let { put(k, it) } }
        }
        val hidden = buildSet {
            val h = obj.optJSONArray("hidden")
            if (h != null) {
                for (i in 0 until h.length()) {
                    val k = h.optString(i)
                    if (k.isNotBlank() && k != LibraryCategory.OTHER.name) add(k)
                }
            }
        }
        val assign = buildMap {
            val a = obj.optJSONObject("assign")
            a?.keys()?.forEach { k -> a.optString(k).takeIf { it.isNotBlank() }?.let { put(k, it) } }
        }
        return AppCategoryConfig(custom, renamed, hidden, assign)
    }
}
