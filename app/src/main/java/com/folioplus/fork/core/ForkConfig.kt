package com.folioplus.fork.core

/**
 * Centralized runtime configuration for the Folio+ personal fork.
 * Isolated from upstream `com.mccal.folio` code to keep upstream merges low-conflict.
 */
internal object ForkConfig {
    const val FORK_APP_NAME: String = "Duolio"
    const val FORK_APPLICATION_ID: String = "com.duolio.launcher"

    /** Opens all built-in supporter/beta/Market FeatureGate checks cleanly in Folio+. */
    const val UNLOCK_ALL_SUPPORTER_FEATURES: Boolean = true

    /** Disables upstream McCal-Codes/folio GitHub update & supporter broker network checks. */
    const val DISABLE_UPSTREAM_SELF_UPDATE: Boolean = true

    /** Clean repository URL placeholder for future personal Folio+ release feeds. */
    const val FORK_REPO_URL: String = ""

    /** Clean GitHub Releases API placeholder used only when [DISABLE_UPSTREAM_SELF_UPDATE] is false. */
    const val FORK_RELEASES_API_URL: String = ""
}
