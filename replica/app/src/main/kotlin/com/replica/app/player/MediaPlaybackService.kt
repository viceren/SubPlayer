package com.replica.app.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.replica.app.MainActivity
import com.replica.core.common.AppLog
import com.replica.core.data.local.dao.PlaybackDao
import org.koin.android.ext.android.inject

/**
 * 媒体播放前台服务：Media3 的 [MediaSessionService]。
 *
 * 用 MediaSessionService 而不是裸 Service，是因为 MediaController 需要通过
 * `onBind` 拿到会话 binder；服务自身负责前台通知与生命周期。
 * 服务非导出（manifest），符合复刻文档第 15 节的收紧策略。
 */
class MediaPlaybackService : MediaSessionService() {

    private val playbackDao: PlaybackDao by inject()
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        // 恢复上次选的解码档位：必须在第一次取 PlayerHolder.player 之前设置，
        // 否则播放器会先用 AUTO 建好，之后切档要重建一次（多一次起播抖动）。
        val saved = runCatching {
            kotlinx.coroutines.runBlocking { playbackDao.preference(PlayerHolder.KEY_DECODER)?.stringValue }
        }.getOrNull()
        PlayerHolder.setInitialDecoder(DecoderPreference.fromKey(saved))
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
            .setCallback(PlayerSessionCallback())
            .build()
        session?.let { addSession(it) }
        // 切档会重建 ExoPlayer：把会话上的播放器换成新的，已连接的控制器自动跟上
        PlayerHolder.onPlayerSwapped = { fresh ->
            session?.setPlayer(fresh)
        }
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

    /** 会话回调：处理「切换解码档位」的自定义命令。 */
    private inner class PlayerSessionCallback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            // 默认会话命令 + 我们的切档自定义命令
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                .buildUpon()
                .add(PlayerCommands.DECODER_COMMAND)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: androidx.media3.session.SessionCommand,
            args: android.os.Bundle,
        ): com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.SessionResult> {
            if (customCommand.customAction == PlayerCommands.ACTION_SET_DECODER) {
                val key = args.getString(PlayerCommands.ARG_DECODER_KEY)
                val pref = DecoderPreference.fromKey(key)
                // 服务内切档：重建 ExoPlayer 并换到会话上，保持已连接的控制器
                val swapped = PlayerHolder.switchDecoder(pref)
                AppLog.i(TAG, "decoder preference -> ${pref.key} (swapped=$swapped)")
                return com.google.common.util.concurrent.Futures.immediateFuture(
                    androidx.media3.session.SessionResult(
                        androidx.media3.session.SessionResult.RESULT_SUCCESS,
                        android.os.Bundle().apply { putBoolean(PlayerCommands.ARG_SWAPPED, swapped) },
                    ),
                )
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }
    }

    private companion object {
        const val TAG = "MediaPlaybackService"
    }
}

/** 播放器持有者：ExoPlayer 实例归服务所有，UI 通过 MediaController 发命令。 */
object PlayerHolder {
    const val KEY_DECODER = "player_decoder_preference"

    @Volatile
    private var appContext: android.content.Context? = null

    /** 当前解码档位；切换后会重建 ExoPlayer（见 [switchDecoder]）。 */
    @Volatile
    var decoderPreference: DecoderPreference = DecoderPreference.AUTO
        private set

    @Volatile
    private var current: ExoPlayer? = null

    /** 由 Service 在切档后调用：把播放器实例换成新建的那个。 */
    var onPlayerSwapped: ((ExoPlayer) -> Unit)? = null

    fun install(context: android.content.Context) {
        appContext = context.applicationContext
    }

    /** 在首次取 [player] 之前设定初始档位（服务 onCreate 时从持久化恢复）。 */
    fun setInitialDecoder(preference: DecoderPreference) {
        if (current == null) decoderPreference = preference
    }

    val player: ExoPlayer
        get() = current ?: synchronized(this) {
            current ?: build(decoderPreference).also { current = it }
        }

    /** 仅用于服务在切换档位后替换会话上的播放器。 */
    fun replacePlayer(newPlayer: ExoPlayer): ExoPlayer? {
        val old = current
        current = newPlayer
        return old
    }

    /**
     * 切换解码档位：用新档位重建 ExoPlayer，把当前播放项/位置/速度继承过去。
     * 返回 false 表示没装 context 或重建失败（调用方保留旧播放器，不中断播放）。
     */
    fun switchDecoder(preference: DecoderPreference): Boolean {
        decoderPreference = preference
        val old = current ?: return false
        return runCatching {
            val fresh = build(preference)
            // 继承：当前媒体项、播放位置、倍速、循环、音量、播放/暂停态
            val item = old.currentMediaItem
            val index = old.currentMediaItemIndex
            val pos = old.currentPosition
            val wasPlaying = old.playWhenReady
            if (item != null) {
                fresh.setMediaItem(item, pos)
                fresh.prepare()
            }
            fresh.playbackParameters = old.playbackParameters
            fresh.repeatMode = old.repeatMode
            fresh.volume = old.volume
            fresh.playWhenReady = wasPlaying
            val previous = replacePlayer(fresh)
            onPlayerSwapped?.invoke(fresh)
            runCatching { previous?.release() }
            true
        }.onFailure { AppLog.w("PlayerHolder", "switchDecoder failed", it) }.getOrDefault(false)
    }

    private fun build(preference: DecoderPreference): ExoPlayer {
        val context = requireNotNull(appContext) { "PlayerHolder.install(context) 未调用" }
        val codecSelector = if (preference == DecoderPreference.AUTO) {
            MediaCodecSelector.DEFAULT
        } else {
            PreferringMediaCodecSelector(preference)
        }
        val renderers = DefaultRenderersFactory(context)
            .setMediaCodecSelector(codecSelector)
            .setEnableDecoderFallback(true)
        return ExoPlayer.Builder(context)
            .setRenderersFactory(renderers)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }
}

/** 会话自定义命令定义：切解码档位。 */
object PlayerCommands {
    const val ACTION_SET_DECODER = "com.replica.app.action.SET_DECODER"
    const val ARG_DECODER_KEY = "decoder_key"
    const val ARG_SWAPPED = "swapped"

    val DECODER_COMMAND = androidx.media3.session.SessionCommand(ACTION_SET_DECODER, android.os.Bundle())
}
