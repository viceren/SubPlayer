package com.subplayer.app.data

import android.os.Build
import android.os.Environment
import java.io.File

/**
 * Sidecar subtitle discovery: for `/storage/emulated/0/DCIM/Camera/A.mp4` look for
 * `A.srt`, `A.ass`, `A.vtt`, or a language-suffixed variant such as `A.zh.srt`.
 *
 * Needs "All files access" because .srt/.ass are not media files and scoped
 * storage forbids reading them with READ_MEDIA_VIDEO alone.
 */
object SidecarSubtitles {

  private val EXTENSIONS = listOf("srt", "ass", "ssa", "vtt")

  fun hasAllFilesAccess(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      Environment.isExternalStorageManager()
    } else {
      // Pre-Android 11: READ_EXTERNAL_STORAGE granted at install time covered the files.
      true
    }

  fun findFor(video: VideoItem, storageRoot: String = "/storage/emulated/0/"): File? {
    if (!hasAllFilesAccess()) return null
    val relative = video.relativePath.trim('/')
    val path = if (relative.isEmpty()) storageRoot + video.name else "$storageRoot$relative/${video.name}"
    val file = File(path)
    val dir = file.parentFile ?: return null
    val base = file.nameWithoutExtension

    // Exact stem match wins.
    for (extension in EXTENSIONS) {
      val candidate = File(dir, "$base.$extension")
      if (candidate.isFile && candidate.canRead()) return candidate
    }

    // Then language-suffixed siblings (A.zh.srt, A.en.ass, ...), shortest name first.
    val siblings = dir.listFiles { child ->
      child.isFile &&
        child.name.startsWith("$base.") &&
        EXTENSIONS.any { child.extension.equals(it, ignoreCase = true) }
    } ?: return null

    return siblings
      .filter { it.canRead() }
      .sortedBy { it.name.length }
      .firstOrNull()
  }
}
