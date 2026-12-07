package com.whisperbubble

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.whisperbubble.ui.MainScreen
import com.whisperbubble.ui.theme.WhisperBubbleTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as WhisperBubbleApp
        setContent {
            WhisperBubbleTheme {
                MainScreen(app = app)
            }
        }
    }
}
