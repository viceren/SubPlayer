package com.replica.app.player

import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil

/**
 * 按「硬件解码档位」过滤/重排系统给出的解码器候选列表。
 *
 * Media3 1.5.1 没有直接「指定软/硬解」的参数，唯一入口是 [MediaCodecSelector]：
 * 它的 `getDecoderInfos` 返回解码器候选顺序，ExoPlayer 取第一个可用的。
 * 这里包一层默认选择器（[MediaCodecSelector.DEFAULT]），再按档位重排。
 *
 * 三档语义：
 * - AUTO：原样返回（跟随系统）；
 * - HARDWARE：把 hardwareAccelerated 的排前面（仍保留软解兜底，避免无硬解时黑屏）；
 * - SOFTWARE：把 softwareOnly 的排前面（无软解时软解不存在 → 保持原序）。
 *
 * 实测（Android 14 模拟器）：video/avc 候选为 `c2.goldfish.h264.decoder`（硬解）+
 * `OMX.google.h264.decoder`（软解），可用来验证重排生效。
 */
class PreferringMediaCodecSelector(
    private val preference: DecoderPreference = DecoderPreference.AUTO,
    private val delegate: MediaCodecSelector = MediaCodecSelector.DEFAULT,
) : MediaCodecSelector {

    override fun getDecoderInfos(
        mimeType: String,
        requiresSecureDecoder: Boolean,
        requiresTunnelingDecoder: Boolean,
    ): List<MediaCodecInfo> {
        val all = delegate.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
        if (preference == DecoderPreference.AUTO || all.size <= 1) return all
        return when (preference) {
            DecoderPreference.HARDWARE -> all.filter { it.hardwareAccelerated } + all.filterNot { it.hardwareAccelerated }
            DecoderPreference.SOFTWARE -> all.filter { it.softwareOnly || !it.hardwareAccelerated } +
                all.filter { !(it.softwareOnly || !it.hardwareAccelerated) }
            DecoderPreference.AUTO -> all
        }.distinctBy { it.name }
    }
}

/** 把 [MediaCodecUtil] 的候选元组喂给纯函数 [orderDecodersFor]，便于日志与单测对照。 */
internal fun describeDecoders(infos: List<MediaCodecInfo>): String =
    infos.joinToString(", ") { info ->
        val kind = when {
            info.softwareOnly -> "软"
            info.hardwareAccelerated -> "硬"
            else -> "?"
        }
        "${info.name}($kind)"
    }
