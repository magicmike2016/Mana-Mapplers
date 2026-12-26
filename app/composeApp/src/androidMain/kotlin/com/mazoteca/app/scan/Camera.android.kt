package com.mazoteca.app.scan

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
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
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.mazoteca.app.data.AndroidCtx
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** La lectura va en su propio hilo para no trabar la pantalla. */
private val ocr: Executor by lazy { Executors.newSingleThreadExecutor() }

/** Recorta y amplía las franjas de cada cuadro y las lee. Mientras lee uno, los demás se descartan. */
private class StripReader(private val text: TextRecognizer, private val on: () -> Boolean, private val plan: () -> List<Zone>, private val got: (List<OcrLine>) -> Unit) : ImageAnalysis.Analyzer {
    private var gray = ByteArray(0)
    private var next = 0L
    override fun analyze(image: ImageProxy) {
        if (!on() || SystemClock.elapsedRealtime() < next) { image.close(); return }
        val s = try {
            val p = image.planes[0]; val b = p.buffer; b.rewind(); if (gray.size < b.remaining()) gray = ByteArray(b.remaining()); b.get(gray, 0, b.remaining())
            // cropRect es justo lo que se ve en la vista previa
            val c = image.cropRect; makeStrips(gray, p.rowStride, c.left, c.top, c.width(), c.height(), image.imageInfo.rotationDegrees, plan())
        } catch (e: Exception) { null } finally { image.close() }
        if (s == null) return
        // este hilo es solo del escáner: esperar aquí evita que se junten lecturas
        val r = runCatching { Tasks.await(text.process(InputImage.fromByteArray(s.nv21, s.w, s.h, 0, InputImage.IMAGE_FORMAT_NV21)), 3, TimeUnit.SECONDS) }.getOrNull()
        next = SystemClock.elapsedRealtime() + READ_GAP_MS
        if (r != null && on()) got(r.textBlocks.flatMap { it.lines }.mapNotNull { l -> l.boundingBox?.let { s.line(l.text, it.left, it.top, it.right, it.bottom) } })
    }
}

/** Muchas cámaras no enfocan a menos de 10 o 15 cm. Con algo de zoom la carta llena el marco desde donde sí enfocan. */
private fun closeUpZoom(c: Context): Float = runCatching {
    val m = c.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    val k = m.cameraIdList.map { m.getCameraCharacteristics(it) }.first { it.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK }
    val near = 1000f / (k.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f); if (near.isInfinite()) return 1f
    val size = k.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)!!; val f = k.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)!!.first()
    val seen = near * maxOf(size.width, size.height) / f * .46f // milímetros que se ven a lo ancho
    (seen / 80f).coerceIn(1f, 2f)
}.getOrDefault(1f)

@Composable
actual fun CameraReader(modifier: Modifier, torch: Boolean, guide: Guide, active: Boolean, zones: () -> List<Zone>, onState: (CamState) -> Unit, read: (List<OcrLine>) -> Reading, onReading: (Reading) -> Unit) {
    val ctx = LocalContext.current; val owner = LocalLifecycleOwner.current
    fun granted() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var ok by remember { mutableStateOf(granted()) }
    val state by rememberUpdatedState(onState); val rd by rememberUpdatedState(read); val done by rememberUpdatedState(onReading); val on by rememberUpdatedState(active); val plan by rememberUpdatedState(zones)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok = it; state(if (it) CamState.On else CamState.Denied) }
    LaunchedEffect(Unit) { if (ok) state(CamState.On) else ask.launch(Manifest.permission.CAMERA) }
    // al volver de Ajustes con el permiso ya dado
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (!ok && granted()) { ok = true; state(CamState.On) } }
    if (!ok) return

    val recognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    val controller = remember { LifecycleCameraController(ctx) }; val zoom = remember { closeUpZoom(ctx) }
    AndroidView(modifier = modifier, factory = { c ->
        PreviewView(c).also { v ->
            v.scaleType = PreviewView.ScaleType.FILL_CENTER
            controller.cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            controller.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            // El renglón de la edición es muy chico: se necesita buena resolución
            controller.imageAnalysisResolutionSelector = ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(Size(2560, 1440), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
            val main = ContextCompat.getMainExecutor(c)
            controller.setImageAnalysisAnalyzer(ocr, StripReader(recognizer, { on }, { plan() }) { l -> val r = rd(l); main.execute { done(r) } })
            try { controller.bindToLifecycle(owner) } catch (e: Exception) { state(CamState.NoCamera) }
            controller.initializationFuture.addListener({ if (runCatching { controller.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(false).not()) state(CamState.NoCamera) else runCatching { controller.setZoomRatio(zoom) } }, main)
            v.controller = controller
        }
    })
    LaunchedEffect(torch) { runCatching { controller.enableTorch(torch) } }
    DisposableEffect(Unit) { onDispose { controller.clearImageAnalysisAnalyzer(); controller.unbind(); recognizer.close() } }
}

actual fun openAppSettings() {
    AndroidCtx.activity?.let { it.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", it.packageName, null))) }
}
