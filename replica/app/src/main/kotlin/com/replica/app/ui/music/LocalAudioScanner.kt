package com.replica.app.ui.music

import android.content.Context
import android.provider.MediaStore
import com.replica.core.common.AppDispatchers
import com.replica.core.common.AppLog
import kotlinx.coroutines.withContext
import java.util.Locale

/** 本地音频文件（音乐列表的一行）。 */
data class UiAudioFile(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val uri: String,
)

/** 本地音乐扫描：MediaStore.Audio，只读元数据。 */
class LocalAudioScanner(
    private val context: Context,
    private val dispatchers: AppDispatchers,
) {
    suspend fun scanAll(): List<UiAudioFile> = withContext(dispatchers.io) {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATA,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val result = mutableListOf<UiAudioFile>()
        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                "${MediaStore.Audio.Media.TITLE} ASC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
                while (cursor.moveToNext()) {
                    val path = cursor.getString(dataCol) ?: continue
                    val id = cursor.getLong(idCol)
                    result += UiAudioFile(
                        id = id,
                        title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                            ?: path.substringAfterLast('/'),
                        artist = cursor.getString(artistCol)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                            ?: "未知艺术家",
                        album = cursor.getString(albumCol)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                            ?: "未知专辑",
                        durationMs = cursor.getLong(durCol),
                        sizeBytes = cursor.getLong(sizeCol),
                        uri = path,
                    )
                }
            }
        }.onFailure { AppLog.w(TAG, "音频扫描失败", it) }
        result
    }

    companion object {
        private const val TAG = "LocalAudioScanner"
    }
}

/** 纯函数：毫秒时长 → m:ss（音乐列表徽标）。 */
internal fun formatAudioDuration(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}
