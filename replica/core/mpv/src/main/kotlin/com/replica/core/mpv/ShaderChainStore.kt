package com.replica.core.mpv

import android.content.Context
import com.replica.core.common.AppLog
import java.io.File
import java.io.FileOutputStream

/**
 * 一条效果链预设（Anime4K v4.0.1，MIT；shader 随包内置在 assets/shaders/）。
 *
 * 链顺序严格对齐 Anime4K 官方 Low-end(Fast) 模板（移动端适用）：
 * - Mode A：Clamp → Restore_CNN_M → Upscale_x2_M → AutoDownscalePre_x2 → AutoDownscalePre_x4 → Upscale_x2_S
 * - Mode B：把 Restore_CNN_M 换成 Restore_CNN_Soft_M（更柔和）
 * - Mode C：用 Upscale_Denoise_CNN_x2_M 替代 Restore+Upscale（降噪优先）
 */
data class ShaderChain(
    val id: String,
    val label: String,
    val description: String,
    val shaders: List<String>,
    /**
     * mpv 原生选项（在 shader 之前注入，可被开发者选项的自定义选项覆盖）。
     * 用于不依赖 shader 的效果，如 HDR tone mapping（vo=gpu 也支持）。
     */
    val options: Map<String, String> = emptyMap(),
)

object ShaderChains {

    const val ASSETS_PREFIX = "shaders/" // assets 内的相对目录

    private val CLAMP = "Anime4K_Clamp_Highlights.glsl"
    private val RESTORE_M = "Anime4K_Restore_CNN_M.glsl"
    private val RESTORE_SOFT_M = "Anime4K_Restore_CNN_Soft_M.glsl"
    private val UPSCALE_M = "Anime4K_Upscale_CNN_x2_M.glsl"
    private val UPSCALE_S = "Anime4K_Upscale_CNN_x2_S.glsl"
    private val DOWNSCALE_PRE_2 = "Anime4K_AutoDownscalePre_x2.glsl"
    private val DOWNSCALE_PRE_4 = "Anime4K_AutoDownscalePre_x4.glsl"
    private val DENOISE_UPSCALE_M = "Anime4K_Upscale_Denoise_CNN_x2_M.glsl"

    /** 全部内置 shader 文件（校验/assets 完整性用）。 */
    val allShaderFiles: List<String> = listOf(
        CLAMP, RESTORE_M, RESTORE_SOFT_M, UPSCALE_M, UPSCALE_S,
        DOWNSCALE_PRE_2, DOWNSCALE_PRE_4, DENOISE_UPSCALE_M,
    )

    val OFF = ShaderChain(
        id = "off",
        label = "关闭",
        description = "不加载任何 shader（原始画质）",
        shaders = emptyList(),
    )

    val MODE_A = ShaderChain(
        id = "anime4k-mode-a",
        label = "Anime4K Mode A（Fast）",
        description = "锐化 + 放大，适合 1080p 动画",
        shaders = listOf(CLAMP, RESTORE_M, UPSCALE_M, DOWNSCALE_PRE_2, DOWNSCALE_PRE_4, UPSCALE_S),
    )

    val MODE_B = ShaderChain(
        id = "anime4k-mode-b",
        label = "Anime4K Mode B（Fast）",
        description = "柔和放大，适合线条较细的动画",
        shaders = listOf(CLAMP, RESTORE_SOFT_M, UPSCALE_M, DOWNSCALE_PRE_2, DOWNSCALE_PRE_4, UPSCALE_S),
    )

    val MODE_C = ShaderChain(
        id = "anime4k-mode-c",
        label = "Anime4K Mode C（Fast）",
        description = "降噪优先，适合低清/压缩源",
        shaders = listOf(CLAMP, DENOISE_UPSCALE_M, DOWNSCALE_PRE_2, DOWNSCALE_PRE_4, UPSCALE_S),
    )

    /**
     * HDR tone mapping：不加载 shader，用 mpv 原生 `tone-mapping`（reinhard）把
     * HDR10(PQ) 高光压到 SDR 显示范围。
     * `hdr-compute-peak=no`：当前 libmpv 的 `vo=gpu`（GLES）无 compute shader/SSBO，
     * 动态峰值检测会被 mpv 自动禁用（实测日志），显式关闭避免无谓尝试。
     * 注意：仅对 HDR 视频源生效；SDR 源无变化。
     */
    val HDR_TONE_MAP = ShaderChain(
        id = "hdr-tone-map",
        label = "HDR 色调映射（SDR 显示）",
        description = "HDR10 高光压缩到 SDR（mpv 原生静态 tone-mapping，无需 compute shader）",
        shaders = emptyList(),
        options = mapOf(
            "tone-mapping" to "reinhard",
            "hdr-compute-peak" to "no",
        ),
    )

    val all: List<ShaderChain> = listOf(OFF, MODE_A, MODE_B, MODE_C, HDR_TONE_MAP)

    fun byId(id: String?): ShaderChain = all.firstOrNull { it.id == id } ?: OFF

    /** 纯函数：把 shader 文件列表转成 mpv 的 glsl-shaders 路径列表（assets:// 前缀）。 */
    fun toMpvPaths(chain: ShaderChain): String =
        chain.shaders.joinToString(":") { "assets://$ASSETS_PREFIX$it" }

    /**
     * 纯函数：把 shader 文件名列表转成 mpv 的 glsl-shaders 路径列表（真实文件路径）。
     * 路径列表用 `:` 分隔（Android/Linux path list 语义）。
     */
    fun toFilePaths(baseDir: File, chain: ShaderChain): String =
        chain.shaders.joinToString(":") { File(baseDir, it).absolutePath }
}

/**
 * 效果链存储：当前选中的预设 id 存 SharedPreferences（只存 id，不存整条链）。
 * mpv 启动时按选中预设注入 `--glsl-shaders`（libmpv 通过 assets:// 读取内置 shader）。
 */
class ShaderChainStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun selectedId(): String = prefs.getString(KEY_SELECTED, ShaderChains.OFF.id) ?: ShaderChains.OFF.id

    fun selected(): ShaderChain = ShaderChains.byId(selectedId())

    /** 当前链附带的 mpv 原生选项；关闭链返回空。 */
    fun mpvOptions(): Map<String, String> = selected().options

    fun select(id: String) {
        val chain = ShaderChains.byId(id)
        prefs.edit().putString(KEY_SELECTED, chain.id).apply()
        AppLog.i(TAG, "shader chain selected: ${chain.id} (${chain.shaders.size} shaders)")
    }

    /**
     * 准备 shader 文件：把 assets/shaders/ 复制到 app 私有目录 `files/shaders/`，
     * 返回真实绝对路径列表供 mpv 的 `--glsl-shaders` 使用。
     *
     * 必须用真实路径而不是 `assets://`：libmpv-android 在此版本下把 `assets://shaders/x.glsl`
     * 解析成了 `//shaders/x.glsl` 导致打开失败（真机 logcat 证实）。
     */
    fun mpvGlslShaders(): String? {
        val chain = selected()
        if (chain.shaders.isEmpty()) return null
        val dir = File(appContext.filesDir, "shaders").apply { mkdirs() }
        for (name in chain.shaders) {
            val target = File(dir, name)
            if (target.exists() && target.length() > 0L) continue
            runCatching {
                appContext.assets.open("${ShaderChains.ASSETS_PREFIX}$name").use { input ->
                    FileOutputStream(target).use { out -> input.copyTo(out) }
                }
            }.onFailure {
                AppLog.w(TAG, "copy shader $name failed", it)
                return null
            }
        }
        return ShaderChains.toFilePaths(dir, chain)
    }

    private companion object {
        const val TAG = "ShaderChainStore"
        const val PREFS_NAME = "subplayer_shader_chain"
        const val KEY_SELECTED = "selected"
    }
}
