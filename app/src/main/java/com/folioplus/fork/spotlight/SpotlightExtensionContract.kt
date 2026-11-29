package com.folioplus.fork.spotlight

/**
 * Extension boundary for Step 2 Spotlight Command Center modules
 * (BYOK AI streaming, inline unit/currency/math utilities, direct commands & bangs).
 */
internal sealed interface SpotlightExtensionResult {
    data object Unhandled : SpotlightExtensionResult
}

internal interface SpotlightCommandExtension {
    val id: String
    fun supportsQuery(rawQuery: String): Boolean
}
