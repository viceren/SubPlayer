package com.subplayer.app.playback

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build

import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.ui.PlayerNotificationManager
import com.subplayer.app.R

/**
 * Background audio service: keeps the ExoPlayer alive and exposes a MediaSession
 * so system/lock-screen/notification controls work.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaSessionService() {

  private var mediaSession: MediaSession? = null
  private var notificationManager: PlayerNotificationManager? = null

  override fun onCreate() {
    super.onCreate()
    createChannel()

    val player = ExoPlayer.Builder(this).build()
    mediaSession = MediaSession.Builder(this, player)
      .setId("subplayer_audio")
      .build()

    notificationManager = PlayerNotificationManager.Builder(
      this,
      NOTIFICATION_ID,
      CHANNEL_ID,
    )
      .setChannelNameResourceId(R.string.playback_channel_name)
      .setChannelDescriptionResourceId(R.string.playback_channel_desc)
      .setMediaDescriptionAdapter(object : PlayerNotificationManager.MediaDescriptionAdapter {
        override fun getCurrentContentTitle(player: Player): CharSequence =
          player.currentMediaItem?.mediaMetadata?.title ?: "SubPlayer"

        override fun createCurrentContentIntent(player: Player): android.app.PendingIntent? {
          val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return null
          return android.app.PendingIntent.getActivity(
            this@PlaybackService,
            0,
            intent,
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
          )
        }

        override fun getCurrentContentText(player: Player): CharSequence? =
          player.currentMediaItem?.mediaMetadata?.artist

        override fun getCurrentLargeIcon(
          player: Player,
          callback: PlayerNotificationManager.BitmapCallback,
        ): android.graphics.Bitmap? = null
      })
      .setNotificationListener(object : PlayerNotificationManager.NotificationListener {
        override fun onNotificationPosted(notificationId: Int, notification: android.app.Notification, ongoing: Boolean) {
          if (ongoing) {
            startForeground(notificationId, notification)
          } else {
            // Android 13+ requires POST_NOTIFICATIONS for non-foreground notifications;
            // the foreground one is exempt. Without the permission the notify() call
            // would throw, so check before posting.
            val canPost = android.os.Build.VERSION.SDK_INT < 33 ||
              androidx.core.content.ContextCompat.checkSelfPermission(
                this@PlaybackService,
                android.Manifest.permission.POST_NOTIFICATIONS,
              ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (canPost) {
              androidx.core.app.NotificationManagerCompat.from(this@PlaybackService)
                .notify(notificationId, notification)
            }
          }
        }
      })
      .build()
      .apply {
        setPlayer(player)
        setUseNextAction(true)
        setUsePreviousAction(true)
        setUseStopAction(true)
        setSmallIcon(R.drawable.ic_launcher)
      }
  }

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

  override fun onDestroy() {
    notificationManager?.setPlayer(null)
    notificationManager = null
    mediaSession?.run {
      player.release()
      release()
    }
    mediaSession = null
    super.onDestroy()
  }

  private fun createChannel() {
    // minSdk is 26 (O), so NotificationChannel always exists.
    val channel = NotificationChannel(
      CHANNEL_ID,
      getString(R.string.playback_channel_name),
      NotificationManager.IMPORTANCE_LOW,
    ).apply {
      description = getString(R.string.playback_channel_desc)
      setShowBadge(false)
    }
    val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    manager.createNotificationChannel(channel)
  }

  companion object {
    private const val CHANNEL_ID = "subplayer_playback"
    private const val NOTIFICATION_ID = 1001
  }
}
