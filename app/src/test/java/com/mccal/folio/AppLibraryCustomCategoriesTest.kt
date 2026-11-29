package com.mccal.folio

import android.content.ComponentName
import android.graphics.Bitmap
import android.os.Process
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppLibraryCustomCategoriesTest {

    private val dummyIcon by lazy { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) }

    private fun app(pkg: String, label: String): AppEntry = AppEntry(
        id = pkg,
        label = label,
        component = ComponentName(pkg, "$pkg.MainActivity"),
        icon = dummyIcon,
        user = Process.myUserHandle(),
    )

    @Test
    fun `custom category CRUD rename delete and app assignment never orphan apps`() {
        val apps = listOf(
            app("com.example.chat", "Chat"),
            app("com.example.work", "Docs"),
            app("com.example.game", "Chess"),
        )
        var config = AppCategoryConfig()
        config = CustomCategoryLogic.createCategory(config, "AI Tools", id = "custom_ai")
        config = CustomCategoryLogic.assignApp(config, "com.example.chat", "custom_ai")
        config = CustomCategoryLogic.renameCategory(config, LibraryCategory.GAMES.name, "Arcade")
        config = CustomCategoryLogic.deleteCategory(config, LibraryCategory.PRODUCTIVITY.name)

        val groups = CustomCategoryLogic.resolveGroups(
            apps = apps,
            config = config,
            autoCategoryOf = {
                when (it.id) {
                    "com.example.chat" -> LibraryCategory.SOCIAL
                    "com.example.work" -> LibraryCategory.PRODUCTIVITY
                    else -> LibraryCategory.GAMES
                }
            },
            defaultTitleOf = { it.name.lowercase().replaceFirstChar(Char::uppercase) },
        )

        val allIds = groups.flatMap { g -> g.apps.map { it.id } }
        assertEquals(apps.size, allIds.size)
        assertEquals(apps.map { it.id }.toSet(), allIds.toSet())
        assertTrue(groups.any { it.key == "custom_ai" && it.isCustom && it.apps.map { a -> a.id } == listOf("com.example.chat") })
        assertTrue(groups.any { it.key == LibraryCategory.GAMES.name && it.title == "Arcade" })
        // Deleted built-in Productivity routes its app cleanly into OTHER
        assertTrue(groups.any { it.key == LibraryCategory.OTHER.name && it.apps.any { a -> a.id == "com.example.work" } })

        // Deleting custom category safely unassigns apps back to built-in/Other
        val afterDelete = CustomCategoryLogic.deleteCategory(config, "custom_ai")
        assertFalse(afterDelete.appAssignments.containsKey("com.example.chat"))
    }

    @Test
    fun `launchpad pagination slices clean pages for portrait and expanded grids`() {
        val items = (1..25).toList()
        val pages = paginateLaunchpadApps(items, columns = 4, rows = 6)
        assertEquals(2, pages.size)
        assertEquals(24, pages[0].size)
        assertEquals(1, pages[1].size)
    }

    @Test
    fun `custom category config roundtrips through json cleanly`() {
        val config = AppCategoryConfig(
            customCategories = listOf(CustomAppCategory("custom_1", "Dev", 0)),
            renamedDefaults = mapOf(LibraryCategory.SOCIAL.name to "Community"),
            hiddenDefaults = setOf(LibraryCategory.SHOPPING.name),
            appAssignments = mapOf("com.example.chat" to "custom_1"),
        )
        val restored = CustomCategoryLogic.fromJson(CustomCategoryLogic.toJson(config))
        assertEquals(config, restored)
    }
}
