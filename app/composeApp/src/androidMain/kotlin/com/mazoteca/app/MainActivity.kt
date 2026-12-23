package com.mazoteca.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.mazoteca.app.data.AuthBridge
import com.mazoteca.app.data.AndroidCtx

class MainActivity : ComponentActivity() {
    private val google = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { AuthBridge.done(if (it.resultCode == RESULT_OK) it.data else null) }
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AndroidCtx.app = applicationContext
        AndroidCtx.activity = this
        AuthBridge.launch = { google.launch(IntentSenderRequest.Builder(it).build()) }
        setContent { App() }
    }
    override fun onDestroy() { if (AndroidCtx.activity === this) { AndroidCtx.activity = null; AuthBridge.launch = null }; super.onDestroy() }
}
