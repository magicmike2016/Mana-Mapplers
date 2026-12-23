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

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun CameraReader(modifier: Modifier, torch: Boolean, onState: (CamState) -> Unit, onLines: (List<OcrLine>) -> Unit) {
    val state by rememberUpdatedState(onState); val lines by rememberUpdatedState(onLines)
    var ok by remember { mutableStateOf(AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) == AVAuthorizationStatusAuthorized) }
    LaunchedEffect(Unit) {
        if (ok) state(CamState.On) else AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { g -> dispatch_async(dispatch_get_main_queue()) { ok = g; state(if (g) CamState.On else CamState.Denied) } }
    }
    if (!ok) return
    val cam = remember { IosCamera { lines(it) } }
    UIKitView(factory = { cam.view }, modifier = modifier)
    LaunchedEffect(Unit) { if (!cam.start()) state(CamState.NoCamera) }
    LaunchedEffect(torch) { cam.torch(torch) }
    DisposableEffect(Unit) { onDispose { cam.stop() } }
}

@OptIn(ExperimentalForeignApi::class)
private class PreviewUIView(val preview: AVCaptureVideoPreviewLayer) : UIView(CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    init { layer.addSublayer(preview); clipsToBounds = true; backgroundColor = UIColor.blackColor }
    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin(); CATransaction.setDisableActions(true); preview.setFrame(bounds); CATransaction.commit()
    }
}

@OptIn(ExperimentalForeignApi::class)
private class IosCamera(private val onLines: (List<OcrLine>) -> Unit) : NSObject(), AVCaptureVideoDataOutputSampleBufferDelegateProtocol {
    private val session = AVCaptureSession()
    private val device = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
    private val queue = dispatch_queue_create("mazoteca.escaner", null)
    val view = PreviewUIView(AVCaptureVideoPreviewLayer(session = session).apply { videoGravity = AVLayerVideoGravityResizeAspectFill })
    private var viewW = 0.0
    private var viewH = 0.0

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
            if (d.lockForConfiguration(null)) { if (d.isFocusModeSupported(AVCaptureFocusModeContinuousAutoFocus)) d.focusMode = AVCaptureFocusModeContinuousAutoFocus; d.unlockForConfiguration() }
        }
        dispatch_async(queue) { session.startRunning() }
        return true
    }

    fun stop() { dispatch_async(queue) { session.stopRunning() } }

    fun torch(on: Boolean) {
        val d = device ?: return
        if (d.hasTorch && d.lockForConfiguration(null)) { d.torchMode = if (on) AVCaptureTorchModeOn else AVCaptureTorchModeOff; d.unlockForConfiguration() }
    }

    override fun captureOutput(output: AVCaptureOutput, didOutputSampleBuffer: CMSampleBufferRef?, fromConnection: AVCaptureConnection) {
        val buf = didOutputSampleBuffer ?: return
        val px = CMSampleBufferGetImageBuffer(buf) ?: return
        // La cámara entrega la imagen acostada; parada mide alto x ancho
        val iw = CVPixelBufferGetHeight(px).toDouble(); val ih = CVPixelBufferGetWidth(px).toDouble()
        val req = VNRecognizeTextRequest(completionHandler = null).apply { recognitionLevel = VNRequestTextRecognitionLevelAccurate; usesLanguageCorrection = false; minimumTextHeight = 0.008f }
        autoreleasepool {
            VNImageRequestHandler(cVPixelBuffer = px, orientation = kCGImagePropertyOrientationRight, options = emptyMap<Any?, Any?>()).performRequests(listOf(req), null)
            val vw = viewW; val vh = viewH
            val out = if (vw <= 0 || vh <= 0) emptyList() else {
                // La vista previa llena la pantalla y recorta los lados: se pasa a coordenadas de lo que se ve
                val k = maxOf(vw / iw, vh / ih); val dx = (iw * k - vw) / 2; val dy = (ih * k - vh) / 2
                req.results.orEmpty().filterIsInstance<VNRecognizedTextObservation>().mapNotNull { o ->
                    val t = (o.topCandidates(1u).firstOrNull() as? VNRecognizedText)?.string ?: return@mapNotNull null
                    o.boundingBox.useContents { OcrLine(t, ((origin.x * iw * k - dx) / vw).toFloat(), (((1 - origin.y - size.height) * ih * k - dy) / vh).toFloat(), (size.width * iw * k / vw).toFloat(), (size.height * ih * k / vh).toFloat()) }
                }
            }
            dispatch_async(dispatch_get_main_queue()) { view.bounds.useContents { viewW = size.width; viewH = size.height }; onLines(out) }
        }
    }
}

actual fun openAppSettings() {
    NSURL.URLWithString(UIApplicationOpenSettingsURLString)?.let { UIApplication.sharedApplication.openURL(it, emptyMap<Any?, Any>(), null) }
}
