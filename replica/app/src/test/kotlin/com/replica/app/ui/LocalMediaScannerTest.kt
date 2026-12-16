package com.replica.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalMediaScannerTest {

    private val root = "/storage/emulated/0"

    @Test
    fun `groups by first level folder and names the containing folder`() {
        val result = bucketFor("$root/DCIM/Camera/VID_20240706.mp4", root)
        assertEquals("$root/DCIM" to "Camera", result)
    }

    @Test
    fun `download folder is its own bucket`() {
        val result = bucketFor("$root/Download/a.mp4", root)
        assertEquals("$root/Download" to "Download", result)
    }

    @Test
    fun `deep nesting still maps to the top level bucket`() {
        val result = bucketFor("$root/Movies/2024/action/a.mkv", root)
        assertEquals("$root/Movies" to "action", result)
    }

    @Test
    fun `loose files land in the storage root bucket`() {
        val result = bucketFor("$root/a.mp4", root)
        assertEquals(root to "内部存储", result)
    }

    @Test
    fun `paths outside the volume are ignored`() {
        assertNull(bucketFor("/data/local/tmp/a.mp4", root))
        assertNull(bucketFor("/storage/self/primary/DCIM/a.mp4", root))
    }

    @Test
    fun `blank inputs are ignored`() {
        assertNull(bucketFor("", root))
        assertNull(bucketFor("$root/DCIM/a.mp4", ""))
    }

    @Test
    fun `two files in the same bucket share the key`() {
        val a = bucketFor("$root/DCIM/Camera/a.mp4", root)!!
        val b = bucketFor("$root/DCIM/Camera/b.mp4", root)!!
        assertEquals(a.first, b.first)
    }

    @Test
    fun `formatBytes uses one decimal for human sizes`() {
        // 换算按 1024（与系统存储显示一致），不是 1000
        assertEquals("1.0 MB", formatBytes(1_100_000))
        assertEquals("164 MB", formatBytes(172_000_000))
        assertEquals("1.0 GB", formatBytes(1_073_741_824))
        assertEquals("0 MB", formatBytes(0))
    }
}
