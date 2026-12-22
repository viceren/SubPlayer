package com.replica.app.ui.livecaption

import android.content.Context

/** 实时字幕设置（目标翻译语言；null/"orig" 表示不翻译）。 */
object LiveCaptionPrefs {
    private const val NAME = "subplayer_live_caption"
    private const val KEY_TRANSLATE_TO = "translate_to"
    private const val KEY_AUDIO_SOURCE = "audio_source"

    /** 音频来源："mic"=麦克风（环境声），"app"=应用音频（屏幕共享捕获）。 */
    fun audioSource(context: Context): String =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .getString(KEY_AUDIO_SOURCE, "mic") ?: "mic"

    fun setAudioSource(context: Context, source: String) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_AUDIO_SOURCE, source).apply()
    }

    fun translateTo(context: Context): String =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .getString(KEY_TRANSLATE_TO, "orig") ?: "orig"

    fun setTranslateTo(context: Context, to: String) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_TRANSLATE_TO, to).apply()
    }

    /** 语言选项（对齐原版「翻译」选择器的常用目标）。 */
    val TARGETS = listOf("orig" to "原语言", "zh" to "中文", "en" to "英文", "ja" to "日文")
}
