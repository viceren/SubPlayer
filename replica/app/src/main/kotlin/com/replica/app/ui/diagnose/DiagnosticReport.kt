package com.replica.app.ui.diagnose

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.replica.app.BuildConfig
import com.replica.core.common.AppLog
import java.io.File
import java.util.Locale

/** 诊断报告数据（只读展示 + 复制为文本）。 */
data class DiagnosticReport(
    val appVersion: String,
    val androidVersion: String,
    val sdkLevel: Int,
    val device: String,
    val manufacturer: String,
    val model: String,
    val abis: List<String>,
    val totalMemoryMb: Long,
    val storageFreeMb: Long,
    val storageTotalMb: Long,
    val logTail: String,
    val generatedAt: String,
) {
    /** 渲染为可复制的纯文本。 */
    fun toText(): String = buildString {
        appendLine("== SubPlayer 诊断报告 ==")
        appendLine("生成时间: $generatedAt")
        appendLine("应用版本: $appVersion")
        appendLine("Android: $androidVersion (SDK $sdkLevel)")
        appendLine("设备: $manufacturer $model ($device)")
        appendLine("ABI: ${abis.joinToString(", ")}")
        appendLine("内存: ${totalMemoryMb} MB")
        appendLine("存储可用: ${storageFreeMb} MB / ${storageTotalMb} MB")
        appendLine()
        appendLine("-- 最近日志 --")
        append(logTail.ifBlank { "(无日志)" })
    }
}

/** 诊断信息读取：系统属性 + 存储 + 本应用 logcat 摘要。 */
object DiagnosticReader {

    fun build(context: Context): DiagnosticReport {
        val runtime = Runtime.getRuntime()
        val totalMemoryMb = runtime.totalMemory() / 1024 / 1024
        val (freeMb, totalMb) = storageOf(context)
        return DiagnosticReport(
            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            androidVersion = Build.VERSION.RELEASE,
            sdkLevel = Build.VERSION.SDK_INT,
            device = Build.DEVICE,
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            abis = abis(),
            totalMemoryMb = totalMemoryMb,
            storageFreeMb = freeMb,
            storageTotalMb = totalMb,
            logTail = logTail(context, 200),
            generatedAt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                .format(java.util.Date()),
        )
    }

    private fun abis(): List<String> = if (Build.VERSION.SDK_INT >= 21) {
        Build.SUPPORTED_ABIS.toList()
    } else {
        listOf(Build.CPU_ABI)
    }

    private fun storageOf(context: Context): Pair<Long, Long> = runCatching {
        val dir = Environment.getDataDirectory()
        val stat = StatFs(dir.absolutePath)
        val blockSize = stat.blockSizeLong
        (stat.availableBlocksLong * blockSize / 1024 / 1024) to
            (stat.blockCountLong * blockSize / 1024 / 1024)
    }.getOrDefault(0L to 0L)

    /** 读取本进程 logcat 中与本应用相关的最近日志。 */
    private fun logTail(context: Context, maxLines: Int): String = runCatching {
        val pid = android.os.Process.myPid()
        val process = Runtime.getRuntime().exec(
            arrayOf("logcat", "-d", "-v", "time", "--pid=$pid", "-t", maxLines.toString()),
        )
        process.inputStream.bufferedReader().readText().trim()
    }.getOrElse {
        AppLog.w(TAG, "读取 logcat 失败", it)
        ""
    }

    private const val TAG = "DiagnosticReader"
}
