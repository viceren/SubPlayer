package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayQueueTest {

  private fun q(
    items: List<String>,
    index: Int,
    repeat: RepeatMode = RepeatMode.OFF,
    shuffle: Boolean = false,
    order: List<Int> = emptyList(),
  ) = QueueState(items, index, repeat, shuffle, order)

  @Test
  fun `next advances and stops at the end without repeat`() {
    val s = q(listOf("a", "b", "c"), 0)
    assertEquals(1, nextIndex(s))
    assertEquals(-1, nextIndex(s.copy(index = 2)))
  }

  @Test
  fun `next wraps with repeat all`() {
    val s = q(listOf("a", "b", "c"), 2, repeat = RepeatMode.ALL)
    assertEquals(0, nextIndex(s))
  }

  @Test
  fun `previous walks back and wraps with repeat`() {
    val s = q(listOf("a", "b", "c"), 1)
    assertEquals(0, previousIndex(s))
    assertEquals(-1, previousIndex(s.copy(index = 0)))
    assertEquals(2, previousIndex(s.copy(index = 0, repeat = RepeatMode.ALL)))
  }

  @Test
  fun `repeat one replays the same index on completion`() {
    val s = q(listOf("a", "b"), 1, repeat = RepeatMode.ONE)
    assertEquals(1, indexAfterCompletion(s))
  }

  @Test
  fun `empty queue always yields -1`() {
    val s = QueueState()
    assertEquals(-1, nextIndex(s))
    assertEquals(-1, previousIndex(s))
    assertEquals(-1, indexAfterCompletion(s))
    assertTrue(s.isEmpty)
  }

  @Test
  fun `shuffle order starts with the current item`() {
    val order = shuffleOrder(5, 2)
    assertEquals(5, order.size)
    assertEquals(2, order[0])
    assertEquals((0..4).toSet(), order.toSet())
  }

  @Test
  fun `shuffle next follows the order then wraps with repeat all`() {
    val s = q(listOf("a", "b", "c"), 1, repeat = RepeatMode.OFF, shuffle = true, order = listOf(1, 2, 0))
    assertEquals(2, nextIndex(s))
    assertEquals(-1, nextIndex(s.copy(index = 0)))
    assertEquals(1, nextIndex(s.copy(index = 0, repeat = RepeatMode.ALL)))
  }

  @Test
  fun `startQueue clamps the start index and builds order`() {
    val s = startQueue(listOf("a", "b", "c"), start = 99, shuffle = true)
    assertEquals(2, s.index)
    assertEquals(2, s.order.first())
    assertTrue(startQueue(emptyList(), 0).isEmpty)
  }

  @Test
  fun `enqueue drops duplicates`() {
    assertEquals(
      listOf("a", "b", "c"),
      enqueue(listOf("a", "b"), listOf("b", "c", "a")),
    )
  }

  @Test
  fun `removeFromQueue keeps the cursor valid`() {
    val s = q(listOf("a", "b", "c"), 1)
    val after = removeFromQueue(s, "b")
    assertEquals(listOf("a", "c"), after.items)
    assertEquals(1, after.index) // clamped to last index
    assertEquals("c", after.current)

    val before = removeFromQueue(q(listOf("a", "b", "c"), 2), "a")
    assertEquals(listOf("b", "c"), before.items)
    assertEquals(1, before.index)
    assertEquals("c", before.current)

    assertTrue(removeFromQueue(q(listOf("a"), 0), "a").isEmpty)
    assertEquals(s, removeFromQueue(s, "zzz"))
  }

  @Test
  fun `moveInQueue reorders and follows the moved item`() {
    val s = q(listOf("a", "b", "c"), 0)
    val moved = moveInQueue(s, from = 0, to = 2)
    assertEquals(listOf("b", "c", "a"), moved.items)
    assertEquals(2, moved.index)
    assertEquals("a", moved.current)
  }

  @Test
  fun `moveInQueue keeps cursor on the same item when shuffling others`() {
    val s = q(listOf("a", "b", "c", "d"), 2)
    val moved = moveInQueue(s, from = 0, to = 3)
    assertEquals(listOf("b", "c", "d", "a"), moved.items)
    assertEquals("c", moved.current)
  }

  @Test
  fun `moveInQueue ignores invalid input`() {
    val s = q(listOf("a", "b"), 0)
    assertEquals(s, moveInQueue(s, 0, 0))
    assertEquals(s, moveInQueue(s, -1, 1))
    assertEquals(s, moveInQueue(s, 0, 9))
  }
}
