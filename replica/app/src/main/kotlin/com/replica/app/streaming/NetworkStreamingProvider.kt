package com.replica.app.streaming

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.replica.core.common.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * 网络文件流出口（复刻文档 7.3）。
 *
 * 契约：
 * - URI = content://<authority>/<registrationId>/<remote/path>
 * - 未导出的 provider + grantUriPermissions，安全边界靠"谁能拿到这个 URI"
 * - 用管道把字节从网络客户端泵给读取方，不整文件落盘
 */
class NetworkStreamingProvider : ContentProvider() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 流注册表：调用方通过 [register] 登记一个可读来源。 */
    interface MediaSource {
        fun open(): java.io.InputStream
        fun length(): Long
        fun mimeType(): String?
    }

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val segments = uri.pathSegments
        if (segments.size < 2) return null
        val registrationId = segments[0].toLongOrNull() ?: return null
        val remotePath = Uri.decode(segments.drop(1).joinToString("/"))

        val source = registeredSources[registrationId] ?: run {
            AppLog.w(TAG, "unknown registration $registrationId")
            return null
        }

        val pipe = ParcelFileDescriptor.createPipe()
        val writeEnd = pipe[1]
        scope.launch {
            try {
                writeEnd.use { writable ->
                    val out = ParcelFileDescriptor.AutoCloseOutputStream(writable)
                    source.open().use { input -> input.copyTo(out) }
                    out.flush()
                }
            } catch (e: Exception) {
                AppLog.w(TAG, "streaming failed for $remotePath", e)
            }
        }
        return pipe[0]
    }

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri, values: ContentValues?, selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        private const val TAG = "NetworkStreamingProvider"

        private val registeredSources = mutableMapOf<Long, MediaSource>()

        /** 登记一个数据源并返回可用于 `content://` 的 registration id。 */
        fun register(source: MediaSource): Long {
            val id = System.currentTimeMillis()
            registeredSources[id] = source
            return id
        }

        fun unregister(id: Long) {
            registeredSources.remove(id)
        }

        fun uriFor(registrationId: Long, remotePath: String, authority: String): Uri =
            Uri.Builder()
                .scheme("content")
                .authority(authority)
                .appendPath(registrationId.toString())
                .appendPath(remotePath.trimStart('/'))
                .build()

        /** 供调用方构造一个本地文件源（本地播放/测试用）。 */
        fun fileSource(file: File, mime: String?): MediaSource = object : MediaSource {
            override fun open() = file.inputStream()
            override fun length() = file.length()
            override fun mimeType() = mime
        }

    }
}
