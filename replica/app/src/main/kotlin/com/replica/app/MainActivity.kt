package com.replica.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.replica.app.ui.MainScreen
import com.replica.app.ui.theme.SubPlayerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SubPlayerTheme {
                MainScreen(
                    onOpenFolder = { /* 目录浏览：下一里程碑 */ },
                    onAddConnection = { /* 网络连接向导：下一里程碑 */ },
                    onPlay = { /* 播放器：待 libmpv 接入 */ },
                )
            }
        }
    }
}
