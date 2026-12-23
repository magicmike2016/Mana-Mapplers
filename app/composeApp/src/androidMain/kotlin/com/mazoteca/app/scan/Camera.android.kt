package com.mazoteca.app.scan

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Matrix
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.mazoteca.app.data.AndroidCtx
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/** La lectura va en su propio hilo para no trabar la pantalla. */
private val ocr: Executor by lazy { Executors.newSingleThreadExecutor() }

/** Deja pasar pocas imágenes por segundo, y ninguna mientras hay una carta en pantalla. */
private class Paced(private val a: MlKitAnalyzer, private val on: () -> Boolean) : ImageAnalysis.Analyzer {
    private var last = 0L
    override fun analyze(image: ImageProxy) {
        val now = SystemClock.elapsedRealtime()
        if (!on() || now - last < READ_GAP_MS) image.close() else { last = now; a.analyze(image) }
    }
    override fun getDefaultTargetResolution() = a.defaultTargetResolution
    override fun getTargetCoordinateSystem() = a.targetCoordinateSystem
    override fun updateTransform(matrix: Matrix?) = a.updateTransform(matrix)
}

@Composable
actual fun CameraReader(modifier: Modifier, torch: Boolean, guide: Guide, active: Boolean, onState: (CamState) -> Unit, read: (List<OcrLine>) -> Reading, onReading: (Reading) -> Unit) {
    val ctx = LocalContext.current; val owner = LocalLifecycleOwner.current
    fun granted() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var ok by remember { mutableStateOf(granted()) }
    val state by rememberUpdatedState(onState); val rd by rememberUpdatedState(read); val done by rememberUpdatedState(onReading); val on by rememberUpdatedState(active)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok = it; state(if (it) CamState.On else CamState.Denied) }
    LaunchedEffect(Unit) { if (ok) state(CamState.On) else ask.launch(Manifest.permission.CAMERA) }
    // al volver de Ajustes con el permiso ya dado
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (!ok && granted()) { ok = true; state(CamState.On) } }
    if (!ok) return

    val recognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    val controller = remember { LifecycleCameraController(ctx) }
    AndroidView(modifier = modifier, factory = { c ->
        PreviewView(c).also { v ->
            v.scaleType = PreviewView.ScaleType.FILL_CENTER
            controller.cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            controller.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            // El renglón de la edición es muy chico: se necesita buena resolución
            controller.imageAnalysisResolutionSelector = ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
            val main = ContextCompat.getMainExecutor(c)
            controller.setImageAnalysisAnalyzer(ocr, Paced(MlKitAnalyzer(listOf(recognizer), CameraController.COORDINATE_SYSTEM_VIEW_REFERENCED, ocr) { r ->
                val w = v.width.toFloat(); val h = v.height.toFloat()
                if (w > 0 && h > 0) rd(r.getValue(recognizer)?.textBlocks.orEmpty().flatMap { it.lines }.mapNotNull { l ->
                    l.boundingBox?.let { b -> OcrLine(l.text, b.left / w, b.top / h, b.width() / w, b.height() / h) }
                }).let { main.execute { done(it) } }
            }) { on })
            try { controller.bindToLifecycle(owner) } catch (e: Exception) { state(CamState.NoCamera) }
            controller.initializationFuture.addListener({ if (runCatching { controller.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(false).not()) state(CamState.NoCamera) }, main)
            v.controller = controller
        }
    })
    LaunchedEffect(torch) { runCatching { controller.enableTorch(torch) } }
    DisposableEffect(Unit) { onDispose { controller.clearImageAnalysisAnalyzer(); controller.unbind(); recognizer.close() } }
}

actual fun openAppSettings() {
    AndroidCtx.activity?.let { it.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", it.packageName, null))) }
}
