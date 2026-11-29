package com.mccal.folio

import android.app.Application
import android.content.ContextWrapper
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DuolioIdentityAndReleaseTest {

    private fun repoRoot(): File =
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }

    @Test
    fun softwareUpdatePollingDisabledForStandaloneDuolio() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertFalse(SoftwareUpdate.supported(app))

        val duolioReleaseContext = object : ContextWrapper(app) {
            override fun getPackageName(): String = "com.duolio.launcher"
        }
        assertFalse("Upstream update checks must be disabled for com.duolio.launcher", SoftwareUpdate.supported(duolioReleaseContext))
    }

    @Test
    fun buttonsRoomProviderUsesIsolatedDuolioMimeTypeAndAuthority() {
        val provider = ButtonsRoomProvider()
        val uri = Uri.parse("content://com.duolio.launcher.buttons/room")
        assertEquals("vnd.android.cursor.item/vnd.com.duolio.launcher.room", provider.getType(uri))
        assertNull(provider.getType(Uri.parse("content://com.duolio.launcher.buttons/other")))
    }

    @Test
    fun manifestAndReleaseMotionTraceEnforceZeroCollisionsAndZeroDebugTelemetry() {
        val root = repoRoot()
        val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("""android:scheme="duolio" android:host="package""""))
        assertTrue(manifest.contains("""android:scheme="duolio" android:host="redeem""""))
        assertTrue(manifest.contains("""android:authorities="${'$'}{applicationId}.buttons""""))
        assertTrue(manifest.contains("""android:authorities="${'$'}{applicationId}.reports""""))
        assertFalse(manifest.contains("com.folioplus.launcher"))
        assertFalse(Regex("""android:taskAffinity="com\.mccal\.folio""").containsMatchIn(manifest))

        val releaseTrace = File(root, "app/src/release/java/com/mccal/folio/DuoMotionTrace.kt").readText()
        assertTrue("Release DuoMotionTrace must disable tracing", releaseTrace.contains("const val enabled = false"))
    }

    @Test
    fun buildReleaseScriptFailsCleanlyWhenDuolioSigningEnvVarsAreAbsent() {
        val root = repoRoot()
        val pb = ProcessBuilder("bash", File(root, "tools/build-release.sh").absolutePath).directory(root)
        val env = pb.environment()
        env.remove("DUOLIO_RELEASE_STORE_FILE")
        env.remove("DUOLIO_RELEASE_STORE_PASSWORD")
        env.remove("DUOLIO_RELEASE_KEY_ALIAS")
        env.remove("DUOLIO_RELEASE_KEY_PASSWORD")
        pb.redirectErrorStream(true)

        val process = pb.start()
        val output = process.inputStream.bufferedReader().readText()
        val code = process.waitFor()
        assertNotEquals("Script must fail non-zero without signing vars", 0, code)
        assertTrue("Error guidance should mention DUOLIO_RELEASE_ vars: $output", output.contains("DUOLIO_RELEASE_"))
    }
}
