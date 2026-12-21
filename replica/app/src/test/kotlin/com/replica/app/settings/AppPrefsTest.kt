package com.replica.app.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class AppPrefsTest {

    @Test
    fun `wallpaper background colors`() {
        assertEquals(0xFFF6F8FC, AppPrefs.wallpaperBackgroundColor("default"))
        assertEquals(0xFFFFF6EC, AppPrefs.wallpaperBackgroundColor("warm"))
        assertEquals(0xFFEEF4FF, AppPrefs.wallpaperBackgroundColor("cool"))
        assertEquals(0xFFEFF8F3, AppPrefs.wallpaperBackgroundColor("mint"))
    }

    @Test
    fun `unknown wallpaper falls back to default`() {
        assertEquals(0xFFF6F8FC, AppPrefs.wallpaperBackgroundColor("unknown"))
    }

    @Test
    fun `filter hidden folders by exact path`() {
        val folders = listOf(
            com.replica.app.ui.UiFolder("A", "/storage/emulated/0/A", emptyList()),
            com.replica.app.ui.UiFolder("B", "/storage/emulated/0/B", emptyList()),
        )
        assertEquals(listOf(folders[1]), AppPrefs.filterHiddenFolders(folders, setOf("/storage/emulated/0/A")))
        assertEquals(folders, AppPrefs.filterHiddenFolders(folders, emptySet()))
    }
}
