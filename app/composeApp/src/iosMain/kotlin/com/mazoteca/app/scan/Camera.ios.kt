package com.mazoteca.app.scan

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.*
import platform.AVFoundation.*
import platform.CoreGraphics.CGRectMake
import platform.CoreMedia.*
import platform.CoreVideo.*
import platform.Foundation.*
import platform.ImageIO.kCGImagePropertyOrientationRight
import platform.QuartzCore.CATransaction
import platform.UIKit.*
import platform.Vision.*
import platform.darwin.*
import platform.posix.QOS_CLASS_UTILITY
import kotlin.concurrent.Volatile

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun CameraReader(modifier: Modifier, torch: Boolean, guide: Guide, active: Boolean, onState: (CamState) -> Unit, read: (List<OcrLine>) -> Reading, onReading: (Reading) -> Unit) {
    val state by rememberUpdatedState(onState); val rd by rememberUpdatedState(read); val done by rememberUpdatedState(onReading)
    var ok by remember { mutableStateOf(AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) == AVAuthorizationStatusAuthorized) }
    LaunchedEffect(Unit) {
        if (ok) state(CamState.On) else AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { g -> dispatch_async(dispatch_get_main_queue()) { ok = g; state(if (g) CamState.On else CamState.Denied) } }
    }
    if (!ok) return
    val cam = remember { IosCamera({ rd(it) }) { done(it) } }
    SideEffect { cam.guide = guide; cam.active = active }
    UIKitView(factory = { cam.view }, modifier = modifier)
    LaunchedEffect(Unit) { if (!cam.start()) state(CamState.NoCamera) }
    LaunchedEffect(torch) { cam.torch(torch) }
    DisposableEffect(Unit) { onDispose { cam.stop() } }
}

@OptIn(ExperimentalForeignApi::class)
private class PreviewUIView(val preview: AVCaptureVideoPreviewLayer, val onSize: (Double, Double) -> Unit) : UIView(CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    init { layer.addSublayer(preview); clipsToBounds = true; backgroundColor = UIColor.blackColor }
    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin(); CATransaction.setDisableActions(true); preview.setFrame(bounds); CATransaction.commit()
        bounds.useContents { onSize(size.width, size.height) }
    }
}

@OptIn(ExperimentalForeignApi::class)
private class IosCamera(private val read: (List<OcrLine>) -> Reading, private val onReading: (Reading) -> Unit) : NSObject(), AVCaptureVideoDataOutputSampleBufferDelegateProtocol {
    private val session = AVCaptureSession()
    private val device = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
    // Prioridad menor que la imagen de la cámara: si el teléfono anda ocupado, espera la lectura y no la vista
    private val queue = dispatch_queue_create("mazoteca.escaner", dispatch_queue_attr_make_with_qos_class(null, QOS_CLASS_UTILITY, 0))
    private val control = dispatch_queue_create("mazoteca.camara", null)
    @Volatile var guide = Guide(.1f, .1f, .9f, .6f)
    @Volatile var active = true
    @Volatile private var viewW = 0.0
    @Volatile private var viewH = 0.0
    private var next = 0.0
    val view = PreviewUIView(AVCaptureVideoPreviewLayer(session = session).apply { videoGravity = AVLayerVideoGravityResizeAspectFill }) { w, h -> viewW = w; viewH = h }

    fun start(): Boolean {
        val d = device ?: return false
        val input = AVCaptureDeviceInput.deviceInputWithDevice(d, null) ?: return false
        if (session.inputs.isEmpty()) {
            session.beginConfiguration()
            if (session.canSetSessionPreset(AVCaptureSessionPreset1920x1080)) session.sessionPreset = AVCaptureSessionPreset1920x1080
            if (!session.canAddInput(input)) { session.commitConfiguration(); return false }
            session.addInput(input)
            val out = AVCaptureVideoDataOutput().apply { alwaysDiscardsLateVideoFrames = true; setSampleBufferDelegate(this@IosCamera, queue) }
            if (session.canAddOutput(out)) session.addOutput(out)
            session.commitConfiguration()
            if (d.lockForConfiguration(null)) {
                if (d.isFocusModeSupported(AVCaptureFocusModeContinuousAutoFocus)) d.focusMode = AVCaptureFocusModeContinuousAutoFocus
                if (d.isAutoFocusRangeRestrictionSupported()) d.autoFocusRangeRestriction = AVCaptureAutoFocusRangeRestrictionNear
                d.videoZoomFactor = closeUpZoom(d)
                d.unlockForConfiguration()
            }
        }
        dispatch_async(control) { session.startRunning() }
        return true
    }

    /** Muchos iPhone no enfocan a menos de 15 o 20 cm. Con algo de zoom la carta llena el marco desde donde sí enfocan. */
    private fun closeUpZoom(d: AVCaptureDevice): Double {
        val min = d.minimumFocusDistance.toDouble(); if (min <= 0) return 1.0
        val long = 2 * min * kotlin.math.tan(d.activeFormat.videoFieldOfView.toDouble() / 2 * kotlin.math.PI / 180)
        val seen = long * .46 // lo que se ve a lo ancho en una pantalla parada
        return (seen / 80.0).coerceIn(1.0, minOf(2.0, d.maxAvailableVideoZoomFactor)) // carta de 63 mm más el margen del marco
    }

    fun stop() { active = false; dispatch_async(control) { session.stopRunning() } }

    fun torch(on: Boolean) {
        val d = device ?: return
        if (d.hasTorch && d.lockForConfiguration(null)) { d.torchMode = if (on) AVCaptureTorchModeOn else AVCaptureTorchModeOff; d.unlockForConfiguration() }
    }

    private class Zone(val x: Double, val y: Double, val w: Double, val h: Double) {
        val req = VNRecognizeTextRequest(completionHandler = null).apply { recognitionLevel = VNRequestTextRecognitionLevelAccurate; usesLanguageCorrection = false; minimumTextHeight = 0f; regionOfInterest = CGRectMake(x, y, w, h) }
    }

    override fun captureOutput(output: AVCaptureOutput, didOutputSampleBuffer: CMSampleBufferRef?, fromConnection: AVCaptureConnection) {
        if (!active || NSProcessInfo.processInfo.systemUptime < next) return
        val buf = didOutputSampleBuffer ?: return
        val px = CMSampleBufferGetImageBuffer(buf) ?: return
        val vw = viewW; val vh = viewH; if (vw <= 0 || vh <= 0) return
        // La cámara entrega la imagen acostada; parada mide alto x ancho
        val iw = CVPixelBufferGetHeight(px).toDouble(); val ih = CVPixelBufferGetWidth(px).toDouble()
        // La vista previa llena la pantalla y recorta los lados: se pasa de lo que se ve a la imagen completa
        val k = maxOf(vw / iw, vh / ih); val dx = (iw * k - vw) / 2; val dy = (ih * k - vh) / 2
        val g = guide; val ch = g.b - g.t; val mx = (g.r - g.l) * .05f
        // Solo se leen los dos renglones que importan: nombre (arriba) y edición (abajo)
        fun zone(top: Float, bottom: Float): Zone {
            val l = (((g.l - mx) * vw + dx) / k / iw).coerceIn(0.0, 1.0); val r = (((g.r + mx) * vw + dx) / k / iw).coerceIn(0.0, 1.0)
            val t = ((top * vh + dy) / k / ih).coerceIn(0.0, 1.0); val b = ((bottom * vh + dy) / k / ih).coerceIn(0.0, 1.0)
            return Zone(l, 1 - b, r - l, b - t)
        }
        val zones = listOf(zone(g.t - ch * .05f, g.t + ch * .19f), zone(g.t + ch * .82f, g.b + ch * .07f))
        autoreleasepool {
            VNImageRequestHandler(cVPixelBuffer = px, orientation = kCGImagePropertyOrientationRight, options = emptyMap<Any?, Any?>()).performRequests(zones.map { it.req }, null)
            val lines = zones.flatMap { z -> z.req.results.orEmpty().filterIsInstance<VNRecognizedTextObservation>().mapNotNull { o ->
                val t = (o.topCandidates(1u).firstOrNull() as? VNRecognizedText)?.string ?: return@mapNotNull null
                o.boundingBox.useContents { // de 0 a 1 dentro de la zona, con el origen abajo
                    val x = z.x + origin.x * z.w; val y = 1 - (z.y + (origin.y + size.height) * z.h)
                    OcrLine(t, ((x * iw * k - dx) / vw).toFloat(), ((y * ih * k - dy) / vh).toFloat(), (size.width * z.w * iw * k / vw).toFloat(), (size.height * z.h * ih * k / vh).toFloat())
                }
            } }
            val r = read(lines)
            dispatch_async(dispatch_get_main_queue()) { if (active) onReading(r) }
        }
        next = NSProcessInfo.processInfo.systemUptime + READ_GAP_MS / 1000.0
    }
}

actual fun openAppSettings() {
    NSURL.URLWithString(UIApplicationOpenSettingsURLString)?.let { UIApplication.sharedApplication.openURL(it, emptyMap<Any?, Any>(), null) }
}
