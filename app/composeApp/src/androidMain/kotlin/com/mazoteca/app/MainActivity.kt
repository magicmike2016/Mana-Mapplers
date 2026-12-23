package com.mazoteca.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.mazoteca.app.data.AuthBridge
import com.mazoteca.app.data.PickBridge
import com.mazoteca.app.data.AndroidCtx

class MainActivity : ComponentActivity() {
    private val google = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { AuthBridge.done(if (it.resultCode == RESULT_OK) it.data else null) }
    private val file = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        val f = PickBridge.wait; PickBridge.wait = null
        f?.invoke(u?.let { runCatching { contentResolver.openInputStream(it)?.use { s -> s.readBytes().decodeToString() } }.getOrNull() })
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AndroidCtx.app = applicationContext
        AndroidCtx.activity = this
        AuthBridge.launch = { google.launch(IntentSenderRequest.Builder(it).build()) }
        PickBridge.launch = { file.launch(arrayOf("text/*", "application/json", "application/csv", "application/vnd.ms-excel", "application/octet-stream")) }
        setContent { App() }
    }
    override fun onDestroy() { if (AndroidCtx.activity === this) { AndroidCtx.activity = null; AuthBridge.launch = null; PickBridge.launch = null }; super.onDestroy() }
}
