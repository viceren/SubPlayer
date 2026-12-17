package com.replica.app.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.exoplayer.ExoPlayer
import com.replica.app.MainActivity
import com.replica.core.common.AppLog

/**
 * 媒体播放前台服务：Media3 的 [MediaSessionService]。
 *
 * 用 MediaSessionService 而不是裸 Service，是因为 MediaController 需要通过
 * `onBind` 拿到会话 binder；服务自身负责前台通知与生命周期。
 * 服务非导出（manifest），符合复刻文档第 15 节的收紧策略。
 */
class MediaPlaybackService : MediaSessionService() {

    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = PlayerHolder.player
        session = MediaSession.Builder(this, player)
            .setSessionActivity(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
        session?.let { addSession(it) }
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                AppLog.d(TAG, "isPlaying=$isPlaying")
            }
        })
        AppLog.i(TAG, "media session created")
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private companion object {
        const val TAG = "MediaPlaybackService"
    }
}

/** 播放器持有者：ExoPlayer 实例归服务所有，UI 通过 MediaController 发命令。 */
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
}