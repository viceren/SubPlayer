package com.subplayer.app.playback

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * AI 实时字幕：用 Android 系统语音识别服务（无需内置模型）。
 *
 * 麦克风捕获 → SpeechRecognizer 流式识别 → 结果推给播放器当字幕显示。
 * 依赖设备上有语音识别服务（GMS/厂商）；没有服务时启动失败会被捕获。
 */
class AiSubtitleEngine(context: Context) {

  private val appContext = context.applicationContext
  private val recognizer: SpeechRecognizer? = runCatching {
    SpeechRecognizer.createSpeechRecognizer(appContext)
  }.onFailure { Log.e(TAG, "create recognizer failed", it) }.getOrNull()

  private val _isListening = MutableStateFlow(false)
  val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

  private val _text = MutableStateFlow("")
  val text: StateFlow<String> = _text.asStateFlow()

  private val listener = object : RecognitionListener {
    override fun onReadyForSpeech(params: Bundle?) = Unit

    override fun onBeginningOfSpeech() {
      _isListening.value = true
    }

    override fun onRmsChanged(rmsdB: Float) = Unit

    override fun onBufferReceived(buffer: ByteArray?) = Unit

    override fun onEndOfSpeech() {
      _isListening.value = false
    }

    override fun onError(error: Int) {
      Log.w(TAG, "recognition error: $error")
      _isListening.value = false
    }

    override fun onResults(results: Bundle?) {
      val text = results
        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        ?.firstOrNull()
        ?: ""
      _text.value = text
      _isListening.value = false
    }

    override fun onPartialResults(partialResults: Bundle?) {
      val text = partialResults
        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        ?.firstOrNull()
        ?: ""
      if (text.isNotBlank()) _text.value = text
    }

    override fun onEvent(eventType: Int, params: Bundle?) = Unit
  }

  init {
    recognizer?.setRecognitionListener(listener)
  }

  fun start() {
    if (recognizer == null) return
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
      putExtra(
        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
      )
      putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
      putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
    }
    runCatching { recognizer?.startListening(intent) }
      .onFailure { Log.e(TAG, "start listening failed", it) }
  }

  fun stop() {
    runCatching { recognizer?.stopListening() }
    runCatching { recognizer?.cancel() }
    _isListening.value = false
    _text.value = ""
  }

  fun release() {
    stop()
    runCatching { recognizer?.destroy() }
    runCatching { recognizer?.setRecognitionListener(null) }
  }

  private companion object {
    const val TAG = "AiSubtitleEngine"
  }
}
