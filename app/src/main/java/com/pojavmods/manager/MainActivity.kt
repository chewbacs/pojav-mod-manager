package com.pojavmods.manager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.pojavmods.manager.ui.App
import com.pojavmods.manager.ui.BlockTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(0xFF1E1F20.toInt()),
            navigationBarStyle = SystemBarStyle.dark(0xFF151617.toInt()),
        )
        super.onCreate(savedInstanceState)
        com.pojavmods.manager.data.UpdateCheckWorker.schedule(applicationContext)
        setContent { BlockTheme { App() } }
    }
}
