package com.folioplus.fork.core

/**
 * Compile-time/step-gated feature flags for Folio+ roadmap features (Steps 1-5).
 * Only currently unlocked step flags are enabled so future step code paths stay gated.
 */
internal object ForkFeatureFlags {
    const val SLAB_ERGONOMICS_POLISH: Boolean = true
    const val TOP_TRIGGER_CUSTOM_ZONE: Boolean = true
    const val CONTROL_CENTER_OVERHAUL: Boolean = true
    const val ROOT_SYSTEM_BRIDGE: Boolean = true
    const val SIDEBAR_CONTINUOUS_SCROLL_AND_CAPSULE: Boolean = true
    const val SPOTLIGHT_BYOK_AI: Boolean = true
    const val SPOTLIGHT_INLINE_UTILITIES: Boolean = false
    const val SPOTLIGHT_DIRECT_COMMANDS: Boolean = false
    const val XPOSED_SYSTEMUI_BRIDGE: Boolean = false
    const val ROOT_APP_FREEZER: Boolean = false
    const val ECO_GLASS_MODE: Boolean = false
    const val PER_APP_ICON_FONT_OVERRIDE: Boolean = false
}
