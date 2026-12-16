package com.replica.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.replica.app.ui.HomeScreen
import com.replica.app.ui.theme.SubPlayerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SubPlayerTheme {
                HomeScreen()
            }
        }
    }
}
