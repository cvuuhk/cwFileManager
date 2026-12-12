package com.chiwen.filemanager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.chiwen.filemanager.ui.CwFileManagerApp
import com.chiwen.filemanager.ui.theme.ChiwenTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ChiwenTheme {
                CwFileManagerApp()
            }
        }
    }
}
