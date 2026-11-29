package com.folioplus.fork.root

/** Privilege availability state for optional root controls (Step 3 boundary). */
internal enum class RootPrivilegeStatus {
    UNCHECKED,
    UNAVAILABLE,
    DENIED,
    GRANTED,
}

/**
 * Capability boundary for Step 3 root system toggles, power menu actions,
 * and per-app freeze/unfreeze management. Must fail gracefully when root is absent.
 */
internal interface RootControlBridge {
    fun status(): RootPrivilegeStatus
}
