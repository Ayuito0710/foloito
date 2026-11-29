package com.folioplus.fork.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mccal.folio.FeatureGate
import com.mccal.folio.MarketAccess
import com.mccal.folio.SoftwareUpdate
import com.mccal.folio.SupporterRenewal
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Verifies Step 0 Folio+ fork identity, unlocked gates, and decoupled upstream updater. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ForkFoundationTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test fun `fork constants match configured Folio+ identity`() {
        assertEquals("Duolio", ForkConfig.FORK_APP_NAME)
        assertEquals("com.duolio.launcher", ForkConfig.FORK_APPLICATION_ID)
        assertTrue(ForkConfig.UNLOCK_ALL_SUPPORTER_FEATURES)
        assertTrue(ForkConfig.DISABLE_UPSTREAM_SELF_UPDATE)
    }

    @Test fun `all supporter and market feature gates open cleanly`() {
        FeatureGate.entries.forEach { gate ->
            assertTrue("Expected ${gate.name} to be unlocked in Folio+", gate.isOpen(context))
        }
        assertTrue("Expected MarketAccess to be unlocked in Folio+", MarketAccess.isOpen(context))
    }

    @Test fun `upstream self updater and renewal stay disabled without network calls`() = runBlocking {
        assertFalse(SoftwareUpdate.supported(context))
        assertFalse(SoftwareUpdate.betaSourceReady(context))
        assertFalse(SupporterRenewal.check(context))
        assertNull(SoftwareUpdate.betaTeaser(context))
    }
}
