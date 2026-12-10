package com.subplayer.app.data

/**
 * Play queue + repeat/shuffle handling (NeoPlayer report §12.2: `PlayList` / `PlayQueue`).
 *
 * Kept as pure functions over index arithmetic so the tricky wrap-around behaviour
 * (repeat all, repeat one, shuffle-bag) is unit-testable without a player.
 */
enum class RepeatMode { OFF, ALL, ONE }

/** Immutable queue state: the item ids plus the cursor. */
data class QueueState(
  val items: List<String> = emptyList(),
  val index: Int = -1,
  val repeat: RepeatMode = RepeatMode.OFF,
  val shuffle: Boolean = false,
  /** Playback order when [shuffle] is on; regenerated per cycle. */
  val order: List<Int> = emptyList(),
) {
  val current: String? get() = items.getOrNull(index)
  val isEmpty: Boolean get() = items.isEmpty()
}

/** Position of [index] inside the shuffle [order], or -1. */
private fun orderPosition(state: QueueState): Int =
  state.order.indexOf(state.index)

/** Next index for the "play/next" action, honouring repeat + shuffle. */
fun nextIndex(state: QueueState): Int {
  if (state.isEmpty) return -1
  if (state.shuffle && state.order.isNotEmpty()) {
    val pos = orderPosition(state)
    if (pos >= 0 && pos + 1 < state.order.size) return state.order[pos + 1]
    return if (state.repeat == RepeatMode.ALL) state.order.first() else -1
  }
  if (state.index + 1 < state.items.size) return state.index + 1
  return when (state.repeat) {
    RepeatMode.ALL, RepeatMode.ONE -> 0
    RepeatMode.OFF -> -1
  }
}

/** Previous index, mirroring [nextIndex]. */
fun previousIndex(state: QueueState): Int {
  if (state.isEmpty) return -1
  if (state.shuffle && state.order.isNotEmpty()) {
    val pos = orderPosition(state)
    if (pos > 0) return state.order[pos - 1]
    return if (state.repeat == RepeatMode.ALL) state.order.last() else -1
  }
  if (state.index > 0) return state.index - 1
  return when (state.repeat) {
    RepeatMode.ALL, RepeatMode.ONE -> state.items.lastIndex
    RepeatMode.OFF -> -1
  }
}

/**
 * Index to play after the current item naturally finished.
 * Repeat-ONE replays the same item; everything else behaves like [nextIndex].
 */
fun indexAfterCompletion(state: QueueState): Int =
  if (state.repeat == RepeatMode.ONE && state.index >= 0) state.index
  else nextIndex(state)

/** Start playing [items] at [start]; builds a shuffle order when requested. */
fun startQueue(
  items: List<String>,
  start: Int,
  repeat: RepeatMode = RepeatMode.OFF,
  shuffle: Boolean = false,
): QueueState {
  if (items.isEmpty()) return QueueState()
  val safeStart = start.coerceIn(0, items.lastIndex)
  val order = if (shuffle) shuffleOrder(items.size, safeStart) else emptyList()
  return QueueState(items, safeStart, repeat, shuffle, order)
}

/**
 * Fisher–Yates style order that starts with [first] so the currently playing item
 * does not repeat immediately.
 */
fun shuffleOrder(size: Int, first: Int): List<Int> {
  if (size <= 0) return emptyList()
  val rest = (0 until size).filter { it != first }.shuffled()
  return listOf(first.coerceIn(0, size - 1)) + rest
}

/** Append items, dropping duplicates by id while preserving order. */
fun enqueue(existing: List<String>, added: List<String>): List<String> {
  val out = existing.toMutableList()
  val seen = existing.toMutableSet()
  for (id in added) {
    if (seen.add(id)) out += id
  }
  return out
}

/** Remove [id] from the queue and keep the cursor on a valid item. */
fun removeFromQueue(state: QueueState, id: String): QueueState {
  val pos = state.items.indexOf(id)
  if (pos < 0) return state
  val items = state.items.toMutableList().apply { removeAt(pos) }
  if (items.isEmpty()) return QueueState(repeat = state.repeat, shuffle = state.shuffle)
  val newIndex = when {
    pos < state.index -> state.index - 1
    pos == state.index -> state.index.coerceAtMost(items.lastIndex)
    else -> state.index
  }
  val order = if (state.shuffle) {
    state.order.filter { it != pos }.map { if (it > pos) it - 1 else it }
  } else emptyList()
  return state.copy(items = items, index = newIndex.coerceIn(0, items.lastIndex), order = order)
}

/** Move the item at [from] to [to], keeping the cursor on the same item. */
fun moveInQueue(state: QueueState, from: Int, to: Int): QueueState {
  if (from !in state.items.indices || to !in state.items.indices || from == to) return state
  val items = state.items.toMutableList()
  val moved = items.removeAt(from)
  items.add(to, moved)
  val newIndex = when {
    state.index == from -> to
    from < state.index && to >= state.index -> state.index - 1
    from > state.index && to <= state.index -> state.index + 1
    else -> state.index
  }
  // An explicit reorder invalidates the shuffle order.
  return state.copy(items = items, index = newIndex.coerceIn(0, items.lastIndex), order = emptyList())
}
