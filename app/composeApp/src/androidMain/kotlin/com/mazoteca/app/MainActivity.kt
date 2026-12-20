package com.mazoteca.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.mazoteca.app.data.AndroidCtx

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AndroidCtx.app = applicationContext
        AndroidCtx.activity = this
        setContent { App() }
    }
    override fun onDestroy() { if (AndroidCtx.activity === this) AndroidCtx.activity = null; super.onDestroy() }
}
