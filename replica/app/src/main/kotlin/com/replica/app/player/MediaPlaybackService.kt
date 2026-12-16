package com.replica.app.player

import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.media3.session.MediaSession
import androidx.media3.exoplayer.ExoPlayer
import com.replica.core.common.AppLog

/**
 * 媒体播放前台服务外壳。真正的 ExoPlayer/mpv 双引擎在原生集成后展开
 * （复刻文档第 6、11 节）；当前只保证服务与 MediaSession 生命周期正确，
 * 且**非导出**——原版在这里是无权限导出，本复刻按第 15 节收紧。
 */
class MediaPlaybackService : Service() {

    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        session = MediaSession.Builder(this, PlayerHolder.player).build()
        AppLog.d(TAG, "media session created")
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        session?.let {
            if (!it.player.playWhenReady) stopSelf()
        }
    }

    override fun onDestroy() {
        session?.run {
            PlayerHolder.releasePlayer()
            release()
        }
        session = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private companion object {
        const val TAG = "MediaPlaybackService"
    }
}

/** 播放器持有者：先接 ExoPlayer，mpv 内核作为第二渲染路径。 */
object PlayerHolder {
    @Volatile
    private var appContext: android.content.Context? = null

    fun install(context: android.content.Context) {
        appContext = context.applicationContext
    }

    val player: ExoPlayer by lazy {
        val context = requireNotNull(appContext) { "PlayerHolder.install(context) 未调用" }
        ExoPlayer.Builder(context)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    fun releasePlayer() {
        if (appContext != null) {
            runCatching { player.release() }
        }
    }
}
