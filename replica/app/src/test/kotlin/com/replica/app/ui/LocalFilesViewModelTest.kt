package com.replica.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalFilesViewModelTest {

    private val folders = listOf(
        UiFolder("Camera", "/storage/emulated/0/DCIM", emptyList()),
        UiFolder("Movies", "/storage/emulated/0/Movies", emptyList()),
        UiFolder("Download", "/storage/emulated/0/Download", emptyList()),
    )

    @Test
    fun `empty query returns all`() {
        assertEquals(folders, filterFolders(folders, ""))
        assertEquals(folders, filterFolders(folders, "   "))
    }

    @Test
    fun `filter by name case insensitive`() {
        assertEquals(listOf(folders[0]), filterFolders(folders, "camera"))
        assertEquals(listOf(folders[1]), filterFolders(folders, "MOV"))
    }

    @Test
    fun `filter by path`() {
        assertEquals(3, filterFolders(folders, "/storage/emulated/0").size)
        assertEquals(1, filterFolders(folders, "DCIM").size)
    }

    @Test
    fun `no match returns empty`() {
        assertEquals(emptyList<UiFolder>(), filterFolders(folders, "nonexistent"))
    }
}
