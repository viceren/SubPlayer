package com.replica.app.player

import kotlin.math.roundToInt

/** HUD 文案：手势时屏幕中央短暂显示的提示（复刻原版的手势反馈）。 */

/** "1.5x" 放大 / "1.0x" 原始大小。 */
internal fun gestureHudText(zoomScale: Float): String =
    "${trimTrailingZero(zoomScale)}x"

/** "60%" 百分比，用于音量与亮度。 */
internal fun percentText(fraction: Float): String =
    "${(fraction.coerceIn(0f, 1f) * 100f).roundToInt()}%"

/** 去掉 .0 尾巴：1.0f → "1"，1.5f → "1.5"，1.25f → "1.25"。 */
internal fun trimTrailingZero(value: Float): String {
    val rounded = (value * 100f).roundToInt() / 100f
    return if (rounded % 1f == 0f) {
        rounded.toInt().toString()
    } else {
        rounded.toString()
    }
}

/**
 * 双指缩放的倍率增量：以两指距离比值计算，夹紧在 [PlaybackGateway.MIN_ZOOM] ~ MAX。
 * 纯函数，便于针对夹紧边界写单测。
 */
internal fun nextZoom(
    currentScale: Float,
    pointerDistance: Float,
    previousDistance: Float,
): Float {
    if (previousDistance <= 0f || pointerDistance <= 0f) return currentScale
    val factor = pointerDistance / previousDistance
    return (currentScale * factor)
        .coerceIn(PlaybackGateway.Companion.MIN_ZOOM, PlaybackGateway.Companion.MAX_ZOOM)
}

/** 竖滑位移 → 目标值：滑到顶部为 1，底部为 0。 */
internal fun dragFractionToTarget(startY: Float, currentY: Float, height: Float): Float {
    if (height <= 0f) return 0.5f
    val travelled = startY - currentY                 // 向上滑为正
    return ((travelled / height) + 0.5f).coerceIn(0f, 1f)
}