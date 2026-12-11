package com.subplayer.app.data

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Task queue around [DirectDownloader]: serial execution, pause/resume/cancel, progress
 * as a StateFlow for the UI, and restart-surviving job ids.
 *
 * Recording is intentionally minimal (prefs + files on disk): a download finishing is
 * what matters, and the OS may kill the process at any time.
 */
class DownloadManager(
  context: Context,
  private val downloader: DirectDownloader = DirectDownloader(),
  private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
  companion object {
    private const val TAG = "DownloadManager"
    private const val PREFS = "subplayer_downloads"
    private const val KEY_PREFIX = "task_"
    private const val KEY_COUNTER = "counter"
  }

  private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
  private val rootDir: File = File(context.getExternalFilesDir(null), "downloads").apply { mkdirs() }
  private val jobs = ConcurrentHashMap<String, Job>()
  /** Serves partially downloaded files over HTTP so playback can start early. */
  private val streamProxy = LocalStreamProxy()

  private val _tasks = MutableStateFlow(loadTasks())
  val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

  /** Next stable id; persisted so a restart cannot reuse an id. */
  private fun nextId(): Long =
    (prefs.getLong(KEY_COUNTER, 0L) + 1).also {
      prefs.edit { putLong(KEY_COUNTER, it) }
    }

  private fun update(task: DownloadTask) {
    val updated = _tasks.value.map { if (it.id == task.id) task else it }
    _tasks.value = updated
    persistTask(task)
  }

  private fun persistTask(task: DownloadTask) {
    prefs.edit {
      putString(
        KEY_PREFIX + task.id,
        "${task.url}\u0001${task.fileName}\u0001${task.totalBytes}\u0001" +
          "${task.downloadedBytes}\u0001${task.status.name}\u0001${task.isM3u8}",
      )
    }
  }

  private fun loadTasks(): List<DownloadTask> {
    val out = mutableListOf<DownloadTask>()
    prefs.all.forEach { (key, value) ->
      if (!key.startsWith(KEY_PREFIX) || value !is String) return@forEach
      val parts = value.split('\u0001')
      if (parts.size < 6) return@forEach
      val id = key.removePrefix(KEY_PREFIX).toLongOrNull() ?: return@forEach
      // Anything not finished came back from an unfinished session; restart it as paused
      // so the user decides when to resume.
      val status = runCatching { DownloadStatus.valueOf(parts[4]) }.getOrDefault(DownloadStatus.PAUSED)
      out += DownloadTask(
        id = id.toString(),
        url = parts[0],
        fileName = parts[1],
        totalBytes = parts[2].toLongOrNull() ?: 0L,
        downloadedBytes = parts[3].toLongOrNull() ?: 0L,
        status = if (status == DownloadStatus.COMPLETED) status else DownloadStatus.PAUSED,
        isM3u8 = parts[5].toBoolean(),
      )
    }
    return out
  }

  /** Enqueue a download; starts immediately unless [startPaused]. */
  fun enqueue(url: String, fileName: String, startPaused: Boolean = false): DownloadTask {
    val task = DownloadTask(
      id = nextId().toString(),
      url = url,
      fileName = fileName,
      status = if (startPaused) DownloadStatus.PAUSED else DownloadStatus.PENDING,
      isM3u8 = fileName.endsWith(".m3u8", ignoreCase = true) ||
        url.substringBefore('?').endsWith(".m3u8", ignoreCase = true),
    )
    persistTask(task)
    _tasks.value = _tasks.value + task
    streamProxy.registerSource(
      taskId = task.id,
      file = fileFor(task),
      totalBytes = 0L,
      isActive = { currentStatus(task.id) == DownloadStatus.DOWNLOADING },
    )
    if (!startPaused) start(task)
    return task
  }

  fun start(id: String) {
    val task = _tasks.value.firstOrNull { it.id == id } ?: return
    if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.COMPLETED) return
    start(task)
  }

  private fun start(task: DownloadTask) {
    if (jobs[task.id]?.isActive == true) return
    val job = scope.launch {
      var current = task.copy(status = DownloadStatus.DOWNLOADING)
      val id = current.id
      update(current)
      try {
        val target = File(rootDir, current.fileName)
        val result = downloader.download(
          url = current.url,
          target = target,
          onProgress = { progress ->
            val merged = current.copy(
              downloadedBytes = progress.downloadedBytes,
              totalBytes = if (progress.totalBytes > 0) progress.totalBytes else current.totalBytes,
            )
            current = merged
            update(merged)
          },
        )
        result.onSuccess {
          val done = current.copy(status = DownloadStatus.COMPLETED)
          update(done)
        }.onFailure { t ->
          Log.w(TAG, "download $id failed: ${t.message}")
          val failed = current.copy(status = DownloadStatus.FAILED)
          update(failed)
        }
      } finally {
        jobs.remove(id)
      }
    }
    jobs[task.id] = job
  }

  fun pause(id: String) {
    val task = _tasks.value.firstOrNull { it.id == id } ?: return
    jobs.remove(id)?.cancel()
    update(task.copy(status = DownloadStatus.PAUSED))
  }

  fun cancel(id: String) {
    streamProxy.unregisterSource(id)
    jobs.remove(id)?.cancel()
    // Keep the `.part` file so a re-enqueue resumes; drop the task row itself.
    prefs.edit { remove(KEY_PREFIX + id) }
    _tasks.value = _tasks.value.filterNot { it.id == id }
  }

  fun retry(id: String) = start(id)

  fun clearFinished() {
    _tasks.value
      .filter { it.status == DownloadStatus.COMPLETED }
      .forEach { task ->
        prefs.edit { remove(KEY_PREFIX + task.id) }
      }
    _tasks.value = _tasks.value.filterNot { it.status == DownloadStatus.COMPLETED }
  }

  fun fileFor(task: DownloadTask): File = File(rootDir, task.fileName)

  /** Current status of a task, or null when it is gone. */
  fun currentStatus(id: String): DownloadStatus? =
    _tasks.value.firstOrNull { it.id == id }?.status

  /**
   * Local playback URL for [task]. Completed tasks resolve to the file itself; running or
   * paused ones stream through [LocalStreamProxy] so playback can start before the
   * download finishes.
   */
  fun playbackUrl(task: DownloadTask): String {
    val file = fileFor(task)
    return if (task.status == DownloadStatus.COMPLETED) {
      android.net.Uri.fromFile(file).toString()
    } else {
      streamProxy.urlFor(task.id)
    }
  }

  /** True when [task] is streaming through the proxy (still downloading or paused). */
  fun isStreaming(task: DownloadTask): Boolean = task.status != DownloadStatus.COMPLETED

  fun shutdownProxy() = streamProxy.unregisterAll()


  /** Stop all in-flight work; called from the player teardown. */
  fun shutdown() {
    jobs.values.forEach { it.cancel() }
    jobs.clear()
    scope.coroutineContext.cancelChildren()
  }

  /** Local-path download URL for a network-hosted file, or [originalUrl] if it is already HTTP. */
  suspend fun localUrl(originalUrl: String, resolve: suspend (String) -> String?): String =
    withContext(Dispatchers.IO) {
      resolve(originalUrl) ?: originalUrl
    }
}