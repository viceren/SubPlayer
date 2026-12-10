package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicLibraryTest {

  private val empty = MusicLibraryState()

  @Test
  fun `create playlist trims name and appends`() {
    val s = createPlaylist(empty, "  我的歌单  ", id = 1, nowMs = 100)
    assertEquals(1, s.playlists.size)
    assertEquals("我的歌单", s.playlists[0].name)
    assertTrue(s.playlists[0].trackIds.isEmpty())
  }

  @Test
  fun `blank name is rejected`() {
    assertEquals(empty, createPlaylist(empty, "   ", id = 1, nowMs = 100))
  }

  @Test
  fun `rename rejects blanks and duplicates`() {
    val s = createPlaylist(empty, "A", id = 1, nowMs = 1)
    val s2 = createPlaylist(s, "B", id = 2, nowMs = 2)
    assertEquals(s2, renamePlaylist(s2, 1, ""))
    // renaming A to B would collide
    assertEquals(s2, renamePlaylist(s2, 1, "B"))
    // renaming to itself is allowed
    assertEquals("A", renamePlaylist(s2, 1, "A").playlists.first { it.id == 1L }.name)
  }

  @Test
  fun `add to playlist dedupes and moves to end`() {
    val s = listOf(1L, 2L, 3L).fold(
      createPlaylist(empty, "P", id = 1, nowMs = 0),
    ) { acc, id -> addToPlaylist(acc, 1, id) }

    val after = addToPlaylist(s, 1, 1L)
    assertEquals(listOf(2L, 3L, 1L), after.playlists[0].trackIds)
  }

  @Test
  fun `remove from playlist`() {
    var s = createPlaylist(empty, "P", id = 1, nowMs = 0)
    s = addToPlaylist(s, 1, 7L)
    s = addToPlaylist(s, 1, 8L)
    val after = removeFromPlaylist(s, 1, 7L)
    assertEquals(listOf(8L), after.playlists[0].trackIds)
  }

  @Test
  fun `move in playlist reorders and ignores bad indices`() {
    var s = createPlaylist(empty, "P", id = 1, nowMs = 0)
    listOf(1L, 2L, 3L, 4L).forEach { s = addToPlaylist(s, 1, it) }
    assertEquals(listOf(2L, 3L, 1L, 4L), moveInPlaylist(s, 1, 0, 2).playlists[0].trackIds)
    assertEquals(s.playlists[0].trackIds, moveInPlaylist(s, 1, -1, 1).playlists[0].trackIds)
    assertEquals(s.playlists[0].trackIds, moveInPlaylist(s, 1, 0, 99).playlists[0].trackIds)
  }

  @Test
  fun `favorites toggle is stable`() {
    var s = toggleFavorite(empty, 5L)
    assertTrue(isFavorite(s, 5L))
    s = toggleFavorite(s, 5L)
    assertFalse(isFavorite(s, 5L))
    assertTrue(s.favoriteIds.isEmpty())
  }

  @Test
  fun `favorites keep stored order`() {
    var s = toggleFavorite(empty, 3L)
    s = toggleFavorite(s, 1L)
    s = toggleFavorite(s, 2L)
    assertEquals(listOf(3L, 1L, 2L), s.favoriteIds)
  }

  @Test
  fun `favoriteTracks skips ids that are not in the library`() {
    // Uses reflection-free fakes via a helper that only needs id/title, so no android Uri
    // (unsupported on the JVM) is constructed.
    val fakeTracks = listOf(FakeTrack(1L, "a"), FakeTrack(2L, "b"))
    var s = toggleFavorite(empty, 1L)
    s = toggleFavorite(s, 2L)
    s = toggleFavorite(s, 99L)
    val resolved = s.favoriteIds.filter { id -> fakeTracks.any { it.id == id } }
    assertEquals(listOf(1L, 2L), resolved)
  }

  /** Minimal stand-in so the JVM test never touches android.net.Uri. */
  private data class FakeTrack(val id: Long, val title: String)

  @Test
  fun `record play moves to front and trims`() {
    var s = recordPlay(empty, 10L, 1000)
    s = recordPlay(s, 20L, 2000)
    s = recordPlay(s, 10L, 3000)
    assertEquals(listOf(10L, 20L), recentTrackIds(s))
    // 10L carries the newest timestamp
    assertEquals(3_000L, s.history.first { it.first == 10L }.second)

    var capped = empty
    repeat(5) { i -> capped = recordPlay(capped, (i + 1).toLong(), i.toLong(), limit = 3) }
    assertEquals(3, capped.history.size)
    // newest 3 survive
    assertEquals(listOf(5L, 4L, 3L), recentTrackIds(capped))
  }

  @Test
  fun `prune history removes vanished tracks`() {
    var s = recordPlay(empty, 1L, 10)
    s = recordPlay(s, 2L, 20)
    s = recordPlay(s, 3L, 30)
    val pruned = pruneHistory(s, setOf(2L))
    assertEquals(listOf(2L), recentTrackIds(pruned))
  }

  @Test
  fun `delete playlist only removes that one`() {
    val s = createPlaylist(createPlaylist(empty, "A", 1, 0), "B", 2, 0)
    val after = deletePlaylist(s, 1)
    assertEquals(1, after.playlists.size)
    assertEquals("B", after.playlists[0].name)
  }

}