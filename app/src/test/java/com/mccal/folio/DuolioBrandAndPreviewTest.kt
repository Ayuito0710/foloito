package com.mccal.folio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class DuolioBrandAndPreviewTest {

    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "CHANGELOG.md").exists() }

    @Test
    fun `all locales contain zero Folio user-facing strings and strip OS tags from App Library styles`() {
        val locales = listOf("values", "values-b+ko", "values-b+zh+Hans")
        for (dir in locales) {
            val file = File(root, "app/src/main/res/$dir/strings.xml")
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val strings = doc.getElementsByTagName("string")
            for (i in 0 until strings.length) {
                val el = strings.item(i)
                val name = el.attributes.getNamedItem("name").nodeValue
                val text = el.textContent.orEmpty()
                val visible = text.replace("folio://", "")
                assertFalse("Found 'Folio' in $dir string '$name': $text", visible.contains("Folio", ignoreCase = true))
                if (name == "app_library_style_ios" || name == "app_library_style_launchpad") {
                    assertFalse("Unexpected OS tag in $dir/$name: $text", text.contains("iOS") || text.contains("macOS"))
                }
            }
        }
    }

    @Test
    fun `FolioFiles uses Duolio download folder`() {
        assertEquals("Duolio", FolioFiles.FOLDER)
        assertEquals("Download/Duolio", FolioFiles.displayPath)
        assertTrue(FolioFiles.datedName("duolio-layout").startsWith("duolio-layout-"))
    }

    @Test
    fun `legacy previewDeviceFrame JSON field decodes cleanly without crashing`() {
        val decoded = decodeLauncherState("""{"previewDeviceFrame":"IPHONE_NOTCH","blurAmount":0.35}""", null)
        assertEquals(0.35f, decoded.blurAmount, 0.001f)
    }
}
