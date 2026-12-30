package com.mazoteca.app.scan

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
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
import java.util.concurrent.atomic.AtomicBoolean

/** Un hilo sigue el contorno en cada cuadro y otro lee el texto, para que el contorno no se atore mientras se lee. */
private val watch: Executor by lazy { Executors.newSingleThreadExecutor() }
private val ocr: Executor by lazy { Executors.newSingleThreadExecutor() }

private class CardReader(private val text: TextRecognizer, private val on: () -> Boolean, private val eye: () -> Eye, private val moved: (Quad?) -> Unit, private val got: (Reading) -> Unit) : ImageAnalysis.Analyzer {
    private var gray = ByteArray(0)
    private val busy = AtomicBoolean(false)
    override fun analyze(image: ImageProxy) {
        if (!on()) { image.close(); return }
        val e = eye(); if (!e.due()) { image.close(); return }
        val job = try {
            val p = image.planes[0]; val b = p.buffer; b.rewind(); if (gray.size < b.remaining()) gray = ByteArray(b.remaining()); b.get(gray, 0, b.remaining())
            // cropRect es justo lo que se ve en la vista previa
            val c = image.cropRect; val rot = image.imageInfo.rotationDegrees
            val still = e.look(shrink(gray, p.rowStride, c.left, c.top, c.width(), c.height(), rot)); val q = e.quad; moved(q)
            if (still && busy.compareAndSet(false, true)) try { makeStrips(gray, p.rowStride, c.left, c.top, c.width(), c.height(), rot, e.zones(q != null), q ?: Quad.ALL) to (q != null) } catch (x: Exception) { busy.set(false); null } else null
        } catch (x: Exception) { null } finally { image.close() }
        if (job == null) return
        ocr.execute {
            try {
                val (s, framed) = job; val r = Tasks.await(text.process(InputImage.fromByteArray(s.nv21, s.w, s.h, 0, InputImage.IMAGE_FORMAT_NV21)), 3, TimeUnit.SECONDS)
                if (on()) got(e.read(r.textBlocks.flatMap { it.lines }.mapNotNull { l -> l.boundingBox?.let { s.line(l.text, it.left, it.top, it.right, it.bottom) } }, framed))
            } catch (x: Exception) { } finally { busy.set(false) }
        }
    }
}

/** Muchas cámaras no enfocan a menos de 10 o 15 cm. Con algo de zoom la carta llena el marco desde donde sí enfocan. */
private fun closeUpZoom(c: Context): Float = runCatching {
    val m = c.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    val k = m.cameraIdList.map { m.getCameraCharacteristics(it) }.first { it.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK }
    val near = 1000f / (k.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f); if (near.isInfinite()) return 1f
    val size = k.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)!!; val f = k.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)!!.first()
    val seen = near * maxOf(size.width, size.height) / f * .46f // milímetros que se ven a lo ancho
    (seen / 100f).coerceIn(1f, 2f) // la carta ocupa algo más de la mitad del ancho
}.getOrDefault(1f)

@Composable
actual fun CameraReader(modifier: Modifier, torch: Boolean, active: Boolean, eye: Eye, onState: (CamState) -> Unit, onQuad: (Quad?) -> Unit, onReading: (Reading) -> Unit) {
    val ctx = LocalContext.current; val owner = LocalLifecycleOwner.current
    fun granted() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var ok by remember { mutableStateOf(granted()) }
    val state by rememberUpdatedState(onState); val see by rememberUpdatedState(eye); val out by rememberUpdatedState(onQuad); val done by rememberUpdatedState(onReading); val on by rememberUpdatedState(active)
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
            controller.setImageAnalysisAnalyzer(watch, CardReader(recognizer, { on }, { see }, { q -> main.execute { out(q) } }) { r -> main.execute { done(r) } })
            try { controller.bindToLifecycle(owner) } catch (e: Exception) { state(CamState.NoCamera) }
            controller.initializationFuture.addListener({ if (runCatching { controller.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(false).not()) state(CamState.NoCamera) else runCatching { controller.setZoomRatio(zoom) } }, main)
            v.controller = controller
        }
    })
    // en pausa por más de unos segundos, la cámara se apaga de verdad
    var off by remember { mutableStateOf(false) }
    LaunchedEffect(active) { if (!active) { kotlinx.coroutines.delay(8000); controller.unbind(); off = true } else if (off) { off = false; runCatching { controller.bindToLifecycle(owner); kotlinx.coroutines.delay(400); controller.setZoomRatio(zoom); controller.enableTorch(torch) } } }
    LaunchedEffect(torch) { runCatching { controller.enableTorch(torch) } }
    DisposableEffect(Unit) { onDispose { controller.clearImageAnalysisAnalyzer(); controller.unbind(); recognizer.close() } }
}

actual fun openAppSettings() {
    AndroidCtx.activity?.let { it.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", it.packageName, null))) }
}
