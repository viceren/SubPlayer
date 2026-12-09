package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackPrefsMergeTest {

  @Test
  fun `keeps further-along position per uri`() {
    val current = mapOf(
      "uri:1" to (1_000L to 60_000L),
      "uri:2" to (50_000L to 60_000L),
    )
    val incoming = mapOf(
      "uri:1" to (30_000L to 60_000L), // farther -> wins
      "uri:2" to (10_000L to 60_000L), // shorter -> ignored
      "uri:3" to (5_000L to 30_000L),  // new -> added
    )
    val merged = mergePositions(current, incoming)

    assertEquals(30_000L, merged["uri:1"]!!.first)
    assertEquals(50_000L, merged["uri:2"]!!.first)
    assertEquals(5_000L, merged["uri:3"]!!.first)
    assertEquals(3, merged.size)
  }

  @Test
  fun `empty incoming leaves current unchanged`() {
    val current = mapOf("a" to (1L to 2L))
    assertEquals(current, mergePositions(current, emptyMap()))
  }

  @Test
  fun `empty current takes incoming`() {
    val incoming = mapOf("a" to (1L to 2L))
    assertEquals(incoming, mergePositions(emptyMap(), incoming))
  }
}
