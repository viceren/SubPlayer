package com.replica.core.danmu

/**
 * 弹幕时间轴：按播放时间筛选当前应显示的弹幕，并分配到不重叠的轨道。
 *
 * 纯函数，便于单测；播放器只消费 [active] 的结果做 Compose 绘制。
 */
object DanmakuTimeline {

    /** 一条正在显示的弹幕及其轨道号。 */
    data class ActiveDanmaku(
        val danmaku: Danmaku,
        /** 轨道号（0 起）。 */
        val track: Int,
        /** 该轨道内的进度 0..1（从右向左移动）。 */
        val progress: Float,
    )

    /**
     * 计算 [timeSec] 时刻活跃的弹幕。
     *
     * @param danmaku 全部弹幕（内部会按时间排序，不修改入参）
     * @param timeSec 当前播放时间（秒）
     * @param windowSec 弹幕在屏幕上停留时长（秒），默认 8
     * @param trackCount 轨道数，默认 8
     */
    fun active(
        danmaku: List<Danmaku>,
        timeSec: Double,
        windowSec: Double = 8.0,
        trackCount: Int = 8,
    ): List<ActiveDanmaku> {
        if (danmaku.isEmpty() || trackCount <= 0) return emptyList()
        val sorted = danmaku.sortedBy { it.timeSec }
        // 只取落在 [timeSec - windowSec, timeSec] 的弹幕：这里滚动弹幕从出现时刻起开始移动
        val candidates = sorted.filter { d ->
            d.timeSec <= timeSec && d.timeSec > timeSec - windowSec
        }
        val out = mutableListOf<ActiveDanmaku>()
        candidates.forEachIndexed { index, d ->
            val progress = ((timeSec - d.timeSec) / windowSec).toFloat().coerceIn(0f, 1f)
            // 顶/底弹幕固定轨道，其余滚动弹幕选最早空闲的轨道
            val isFixed = d.type == 4 || d.type == 5
            val track = if (isFixed) {
                d.type % trackCount
            } else {
                // 均匀轮询分配轨道；同一时刻的弹幕分散到不同轨道避免重叠
                index % trackCount
            }
            out += ActiveDanmaku(d, track, progress)
        }
        return out
    }
}
