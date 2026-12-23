package com.replica.app.ui.livecaption

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioAttributes
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import com.replica.core.ai.StreamingAsrEngine
import com.replica.core.ai.VadSegmenter
import com.replica.core.ai.AiTranslationRequest
import com.replica.core.ai.OpenAiCompatibleProvider
import com.replica.core.subtitle.ApiKeyStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * 实时字幕前台服务：麦克风采集 → 流式 ASR → 悬浮窗显示（在其他应用上层）。
 *
 * 对齐原版「实时字幕」核心效果：边听边出字，无需联网、无需 API key。
 * 模型为流式中文 Zipformer（用户从「端侧字幕模型」页下载）；未安装时不启动。
 */
class LiveCaptionService : Service() {

    companion object {
        private const val TAG = "LiveCaptionService"
        private const val CHANNEL_ID = "live_caption"
        private const val NOTIF_ID = 4201
        private const val SAMPLE_RATE = 16000
        private const val CHUNK_FRAMES = 3200 // 200ms
        const val ACTION_START = "com.replica.subplayer.livecaption.START"
        const val ACTION_STOP = "com.replica.subplayer.livecaption.STOP"

        fun start(context: Context, projectionResultCode: Int = 0, projectionData: Intent? = null) {
            val intent = Intent(context, LiveCaptionService::class.java).setAction(ACTION_START)
            if (projectionData != null) {
                intent.putExtra(EXTRA_PROJECTION_CODE, projectionResultCode)
                intent.putExtra(EXTRA_PROJECTION_DATA, projectionData)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(Intent(context, LiveCaptionService::class.java).setAction(ACTION_STOP))
        }

        fun canDrawOverlays(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

        fun hasRecordPermission(context: Context): Boolean =
            context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

        const val EXTRA_PROJECTION_CODE = "projection_code"
        const val EXTRA_PROJECTION_DATA = "projection_data"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var overlay: CaptionOverlay? = null
    private var engine: StreamingAsrEngine? = null
    private var vad: VadSegmenter? = null
    private var lastSpeech = false
    private var recorder: AudioRecord? = null
    private var translator: OpenAiCompatibleProvider? = null
    private var keyStore: ApiKeyStore? = null
    private var mediaProjection: android.media.projection.MediaProjection? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val code = intent?.getIntExtra(EXTRA_PROJECTION_CODE, 0) ?: 0
        val data = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_PROJECTION_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_PROJECTION_DATA)
        }
        if (data != null) {
            runCatching {
                val mgr = getSystemService(android.media.projection.MediaProjectionManager::class.java)
                mediaProjection = mgr.getMediaProjection(code, data)
            }.onFailure { Log.w(TAG, "getMediaProjection failed", it) }
        }
        when (intent?.action) {
            ACTION_STOP -> {
                stopCaption()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                // startForegroundService 后必须尽快调用 startForeground，否则 Android 抛
                // ForegroundServiceDidNotStartInTimeException（屏幕共享回调路径实测）
                startForeground(NOTIF_ID, buildNotification())
                startCaption()
            }
        }
        return START_STICKY
    }

    private fun startCaption() {
        if (overlay != null) return // 已在运行
        if (!hasRecordPermission(this) || !canDrawOverlays(this)) {
            Log.w(TAG, "missing RECORD_AUDIO or overlay permission")
            stopSelf()
            return
        }
        val modelDir = File(filesDir, "asr_models/${com.replica.core.ai.AsrModelCatalog.STREAMING_ZIPFORMER_ZH.id}")
        if (!File(modelDir, "tokens.txt").isFile) {
            Log.w(TAG, "streaming model not installed")
            stopSelf()
            return
        }
        overlay = CaptionOverlay(this).also { it.show() }
        engine = StreamingAsrEngine(modelDir).also { it.start() }
        vad = runCatching { VadSegmenter(assets) }.onFailure {
            Log.w(TAG, "VAD init failed, fallback to model endpoint only", it)
        }.getOrNull()
        // 翻译按需走用户自备 key 的 OpenAI 兼容 provider；无 key 时只显示原语言
        runCatching {
            val koin = org.koin.core.context.GlobalContext.get()
            keyStore = koin.get<ApiKeyStore>()
            translator = koin.get<OpenAiCompatibleProvider>(org.koin.core.qualifier.named("openai"))
        }.onFailure { Log.w(TAG, "translator unavailable", it) }
        scope.launch {
            captureLoop()
        }
    }

    /** 16kHz / mono / 16-bit PCM 采集；每 3200 帧（200ms）喂一次识别。 */
    private suspend fun captureLoop() {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) {
            Log.w(TAG, "getMinBufferSize failed")
            stopCaption()
            return
        }
        val proj = mediaProjection
        val rec = try {
            if (proj != null) {
                // 屏幕共享模式：捕获其他应用的音频输出（对齐原版「屏幕共享 选择需要字幕的应用」）
                val config = android.media.AudioPlaybackCaptureConfiguration.Builder(proj)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()
                AudioRecord.Builder()
                    // AudioSource.AUDIO_PLAYBACK_CAPTURE = -6（SDK 未公开常量）
                    .setAudioSource(-6)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .build(),
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setAudioPlaybackCaptureConfig(config)
                    .build()
            } else {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2,
                )
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "AudioRecord permission denied", e)
            stopCaption()
            return
        } catch (e: UnsupportedOperationException) {
            Log.w(TAG, "audio playback capture unsupported", e)
            stopCaption()
            return
        }
        recorder = rec
        try {
            rec.startRecording()
            val chunk = ShortArray(CHUNK_FRAMES)
            while (kotlinx.coroutines.currentCoroutineContext().isActive) {
                val read = rec.read(chunk, 0, chunk.size)
                if (read <= 0) continue
                val floats = com.replica.core.ai.pcm16ToFloat(chunk, read)
                val endpoint = engine?.accept(floats, SAMPLE_RATE) ?: false
                // VAD 精细分句：从说话转为静音且已有文本时提前切句，不必等模型 2.4s 尾部静音
                val speechNow = vad?.accept(floats) ?: true
                val wasSpeech = lastSpeech
                lastSpeech = speechNow
                val vadEnd = wasSpeech && !speechNow && !engine?.currentText().isNullOrBlank()
                if (endpoint || vadEnd) {
                    val text = engine?.resetOnEndpoint().orEmpty()
                    if (vadEnd) vad?.reset()
                    val shown = translateIfNeeded(text)
                    if (text.isNotBlank()) Log.i(TAG, "caption endpoint (${if (vadEnd) "vad" else "model"}): $text -> $shown")
                    overlay?.setText(shown)
                } else {
                    val partial = engine?.currentText().orEmpty()
                    if (partial.isNotBlank()) Log.d(TAG, "caption partial: $partial")
                    overlay?.setText(partial)
                }
            }
        } finally {
            runCatching { rec.stop() }
            rec.release()
            recorder = null
        }
    }

    private fun stopCaption() {
        scope.cancel()
        engine?.close()
        engine = null
        vad?.close()
        vad = null
        translator = null
        keyStore = null
        mediaProjection?.stop()
        mediaProjection = null
        overlay?.hide()
        overlay = null
    }

    /** 有 key 且目标语言非原语言时翻译；失败回退原文，不中断实时字幕。 */
    private suspend fun translateIfNeeded(text: String): String {
        if (text.isBlank()) return text
        val to = LiveCaptionPrefs.translateTo(this)
        if (to == "orig") return text
        val key = keyStore?.get("openai") ?: return text
        if (key.isBlank()) return text
        val t = translator ?: return text
        return runCatching {
            t.translate(AiTranslationRequest(text = text, from = null, to = to))
        }.getOrDefault(text)
    }

    override fun onDestroy() {
        stopCaption()
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "实时字幕", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val stopIntent = Intent(this, LiveCaptionService::class.java).setAction(ACTION_STOP)
        val pi = android.app.PendingIntent.getService(
            this, 0, stopIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("实时字幕运行中")
            .setContentText("正在聆听并生成字幕（点击停止）")
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
    }

}
