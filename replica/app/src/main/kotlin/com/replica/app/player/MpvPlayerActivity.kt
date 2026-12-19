package com.replica.app.player

import android.os.Bundle
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.replica.app.ui.formatClock
import com.replica.app.ui.player.NeoSeekBar
import com.replica.app.ui.theme.SubPlayerTheme
import com.replica.core.mpv.MpvSession

/**
 * 原生 mpv 内核试播页：SurfaceView 直接交给 libmpv 渲染（GPU/mediacodec），
 * 不走 Media3/ExoPlayer，用于验证 native 内核真实可用。
 *
 * 入参：`mpv_path`（本地文件绝对路径或 http URL）、`mpv_title`。
 */
class MpvPlayerActivity : ComponentActivity() {

    private var session: MpvSession? = null
    private var started = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(EXTRA_PATH)
        val title = intent.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() }
            ?: path?.substringAfterLast('/') ?: "mpv"
        if (path.isNullOrBlank()) {
            finish()
            return
        }
        val mpvSession = MpvSession(this)
        session = mpvSession
        setContent {
            SubPlayerTheme {
                val state by mpvSession.state.collectAsState()
                MpvPlayerScreen(
                    title = title,
                    state = state,
                    onSurfaceAvailable = { surface ->
                        if (!started) {
                            started = true
                            mpvSession.start(surface, path)
                        } else {
                            mpvSession.updateSurface(surface)
                        }
                    },
                    onSurfaceDestroyed = { mpvSession.updateSurface(null) },
                    onTogglePlay = {
                        if (state.eof) mpvSession.replay(path) else mpvSession.togglePause()
                    },
                    onSeek = mpvSession::seekTo,
                    onBack = { finish() },
                )
            }
        }
        window.decorView.post { enterImmersive() }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) runCatching { enterImmersive() }
    }

    /** 退到后台时暂停 mpv，避免音频继续播放；回到前台可手动继续。 */
    override fun onStop() {
        super.onStop()
        val s = session ?: return
        if (s.state.value.ready && !s.state.value.paused && !s.state.value.eof) s.togglePause()
    }

    private fun enterImmersive() {
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                window.setDecorFitsSystemWindows(false)
                val controller = window.insetsController ?: return
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsets.Type.systemBars())
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = (
                    android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                        android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
                        android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                        android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                        android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                        android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    )
            }
        }
    }

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PATH = "mpv_path"
        const val EXTRA_TITLE = "mpv_title"
    }
}

@Composable
private fun MpvPlayerScreen(
    title: String,
    state: MpvSession.State,
    onSurfaceAvailable: (Surface) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Double) -> Unit,
    onBack: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        MpvVideoSurface(
            onSurfaceAvailable = onSurfaceAvailable,
            onSurfaceDestroyed = onSurfaceDestroyed,
            modifier = Modifier.fillMaxSize(),
        )

        // 顶部：返回 + 片名 + mpv 标识
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 4.dp, end = 12.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = "返回", tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Text(
                text = title,
                color = Color(0xFFCBD7F5),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "mpv 内核",
                color = Color(0xFF93A8F8),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        val error = state.error
        if (error != null) {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("mpv 启动失败", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.size(8.dp))
                Text(error, color = Color(0xFFCBD7F5), fontSize = 13.sp)
            }
        } else if (!state.ready) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(10.dp))
                Text("正在启动 mpv 内核…", color = Color(0xFFCBD7F5), fontSize = 13.sp)
            }
        }

        // 底部控制区
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color(0xCC000000))
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatClock((state.positionSec * 1000).toLong()), color = Color.White, fontSize = 13.sp)
                Spacer(Modifier.width(10.dp))
                NeoSeekBar(
                    positionMs = (state.positionSec * 1000).toLong(),
                    durationMs = (state.durationSec * 1000).toLong(),
                    onSeekTo = { ms -> onSeek(ms / 1000.0) },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                Text(formatClock((state.durationSec * 1000).toLong()), color = Color.White, fontSize = 13.sp)
            }
            Spacer(Modifier.size(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(Color(0x33FFFFFF), RoundedCornerShape(50))
                        .clickable { onTogglePlay() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (state.paused || state.eof) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = if (state.paused || state.eof) "播放" else "暂停",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp),
                    )
                }
            }
            Spacer(Modifier.size(4.dp))
            Text(
                text = buildString {
                    append("原生 mpv")
                    state.mpvVersion?.let { append(" · ").append(it) }
                    state.videoCodec?.let { append(" · 视频 ").append(it) }
                    if (state.width > 0 && state.height > 0) append(" · ").append(state.width).append('x').append(state.height)
                    if (state.eof) append(" · 播放结束")
                },
                color = Color(0xFFCBD7F5),
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun MpvVideoSurface(
    onSurfaceAvailable: (Surface) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            // 用 TextureView（SurfaceTexture 合成进窗口）而不是 SurfaceView：
            // 模拟器实测 SurfaceView 下 mpv 已出帧（VO 日志 Texture/FBO 正常）但画面不可见；
            // TextureView 走普通 View 合成，稳定可见。
            TextureView(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var surface: Surface? = null

                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                        val s = Surface(st)
                        surface = s
                        onSurfaceAvailable(s)
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit

                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        onSurfaceDestroyed()
                        runCatching { surface?.release() }
                        surface = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        },
    )
}
