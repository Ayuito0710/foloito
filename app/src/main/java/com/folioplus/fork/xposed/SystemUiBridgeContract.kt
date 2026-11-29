package com.folioplus.fork.xposed

/** LSPosed / Xposed SystemUI module activation status (Step 3 boundary). */
internal enum class SystemUiBridgeStatus {
    INACTIVE,
    OUTDATED,
    ACTIVE,
}

/**
 * Contract for Step 3 embedded Xposed SystemUI status bar visibility bridge.
 * Launcher behavior must remain fully functional when LSPosed is inactive.
 */
internal interface SystemUiBridge {
    fun bridgeStatus(): SystemUiBridgeStatus
}
