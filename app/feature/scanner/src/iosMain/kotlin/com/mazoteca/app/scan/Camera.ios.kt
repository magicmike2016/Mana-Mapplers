package com.mazoteca.app.scan

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.*
import platform.AVFoundation.*
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.CoreImage.*
import platform.CoreMedia.*
import platform.CoreVideo.*
import platform.Foundation.*
import platform.QuartzCore.CATransaction
import platform.UIKit.*
import platform.Vision.*
import platform.darwin.*
import platform.posix.QOS_CLASS_USER_INITIATED
import platform.posix.memcpy
import com.mazoteca.app.data.nowMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile

@OptIn(ExperimentalForeignApi::class, kotlin.native.runtime.NativeRuntimeApi::class)
@Composable
actual fun CameraReader(modifier: Modifier, torch: Boolean, active: Boolean, eye: Eye, onState: (CamState) -> Unit, onQuad: (Quad?) -> Unit, onReading: (Reading) -> Unit) {
    val state by rememberUpdatedState(onState); val see by rememberUpdatedState(eye); val out by rememberUpdatedState(onQuad); val done by rememberUpdatedState(onReading)
    var ok by remember { mutableStateOf(AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) == AVAuthorizationStatusAuthorized) }
    LaunchedEffect(Unit) {
        if (ok) state(CamState.On) else AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { g -> dispatch_async(dispatch_get_main_queue()) { ok = g; state(if (g) CamState.On else CamState.Denied) } }
    }
    if (!ok) return
    val cam = remember { IosCamera({ see }, { out(it) }) { done(it) } }
    SideEffect { cam.active = active }
    UIKitView(factory = { cam.view }, modifier = modifier)
    LaunchedEffect(Unit) { if (!cam.start()) state(CamState.NoCamera) }
    // Si la cámara deja de mandar cuadros, se quita el contorno para que no parezca congelado y se libera memoria para que siga
    LaunchedEffect(active) { if (active) { cam.frameAt = nowMs() + 1500; while (true) { delay(250); if (nowMs() - cam.frameAt > 500) { out(null); withContext(Dispatchers.Default) { kotlin.native.runtime.GC.collect() }; cam.frameAt = nowMs() + 500 } } } }
    // en pausa por más de unos segundos, la cámara se apaga de verdad; caliente, manda menos cuadros
    LaunchedEffect(active) { if (!active) { delay(8000); cam.power(false) } else { cam.power(true); if (torch) { delay(500); cam.torch(true) }; while (true) { cam.rate(heat()); delay(5000) } } }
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
private class IosCamera(private val eye: () -> Eye, private val onQuad: (Quad?) -> Unit, private val onReading: (Reading) -> Unit) : NSObject(), AVCaptureVideoDataOutputSampleBufferDelegateProtocol {
    private val session = AVCaptureSession()
    private val device = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
    // Prioridad alta pero menor que la de la pantalla: si el teléfono anda ocupado, espera la lectura y no la vista
    private val queue = dispatch_queue_create("mazoteca.escaner", dispatch_queue_attr_make_with_qos_class(null, QOS_CLASS_USER_INITIATED, 0))
    // Una cola sigue el contorno en cada cuadro y otra lee, para que el contorno no se atore mientras se lee
    private val reader = dispatch_queue_create("mazoteca.lectura", dispatch_queue_attr_make_with_qos_class(null, QOS_CLASS_USER_INITIATED, 0))
    private val ci = CIContext()
    @Volatile private var busy = false
    /** Cuándo llegó el último cuadro. */
    @Volatile var frameAt = 0L
    private var own: CVPixelBufferRef? = null
    private val control = dispatch_queue_create("mazoteca.camara", null)
    @Volatile var active = true
    @Volatile private var viewW = 0.0
    @Volatile private var viewH = 0.0
    val view = PreviewUIView(AVCaptureVideoPreviewLayer(session = session).apply { videoGravity = AVLayerVideoGravityResizeAspectFill }) { w, h -> viewW = w; viewH = h }

    fun start(): Boolean {
        val d = device ?: return false
        val input = AVCaptureDeviceInput.deviceInputWithDevice(d, null) ?: return false
        if (session.inputs.isEmpty()) {
            session.beginConfiguration()
            // En 4K el renglón de la edición, que mide 1 mm, sale con el doble de detalle; solo se procesan las franjas
            if (session.canSetSessionPreset(AVCaptureSessionPreset3840x2160)) session.sessionPreset = AVCaptureSessionPreset3840x2160
            else if (session.canSetSessionPreset(AVCaptureSessionPreset1920x1080)) session.sessionPreset = AVCaptureSessionPreset1920x1080
            if (!session.canAddInput(input)) { session.commitConfiguration(); return false }
            session.addInput(input)
            val out = AVCaptureVideoDataOutput().apply { alwaysDiscardsLateVideoFrames = true; setSampleBufferDelegate(this@IosCamera, queue) }
            if (session.canAddOutput(out)) session.addOutput(out)
            session.commitConfiguration()
            if (d.lockForConfiguration(null)) {
                if (d.isFocusModeSupported(AVCaptureFocusModeContinuousAutoFocus)) d.focusMode = AVCaptureFocusModeContinuousAutoFocus
                if (d.isAutoFocusRangeRestrictionSupported()) d.autoFocusRangeRestriction = AVCaptureAutoFocusRangeRestrictionNear
                d.videoZoomFactor = closeUpZoom(d)
                // enfoca y mide la luz donde va la carta, no en el centro de la pantalla (la imagen viene acostada)
                val at = CGPointMake(.42, .5)
                if (d.isFocusPointOfInterestSupported()) { d.focusPointOfInterest = at; if (d.isFocusModeSupported(AVCaptureFocusModeContinuousAutoFocus)) d.focusMode = AVCaptureFocusModeContinuousAutoFocus }
                if (d.isExposurePointOfInterestSupported()) { d.exposurePointOfInterest = at; if (d.isExposureModeSupported(AVCaptureExposureModeContinuousAutoExposure)) d.exposureMode = AVCaptureExposureModeContinuousAutoExposure }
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
        return (seen / 100.0).coerceIn(1.0, minOf(2.0, d.maxAvailableVideoZoomFactor)) // la carta ocupa algo más de la mitad del ancho
    }

    private var slow = 0
    fun rate(hot: Int) { val h = minOf(hot, 1); if (h == slow) return; val d = device ?: return; if (d.lockForConfiguration(null)) { val t = if (h > 0) CMTimeMake(1, 20) else kCMTimeInvalid.readValue(); // sin límite, el iPhone baja solo los cuadros con poca luz
            d.activeVideoMinFrameDuration = t; d.activeVideoMaxFrameDuration = t; d.unlockForConfiguration(); slow = h } }
    @Volatile private var closed = false
    fun power(on: Boolean) { dispatch_async(control) { if (!closed && on != session.running) { if (on) session.startRunning() else session.stopRunning() } } }
    fun stop() { closed = true; active = false; dispatch_async(control) { session.stopRunning(); dispatch_async(queue) { own?.let { CVPixelBufferRelease(it) }; own = null } } }

    fun torch(on: Boolean) {
        val d = device ?: return
        if (d.hasTorch && d.lockForConfiguration(null)) { d.torchMode = if (on) AVCaptureTorchModeOn else AVCaptureTorchModeOff; d.unlockForConfiguration() }
    }

    /** Una franja ya recortada y enderezada. */
    private class Piece(val z: Zone, val image: CGImageRef)

    override fun captureOutput(output: AVCaptureOutput, didOutputSampleBuffer: CMSampleBufferRef?, fromConnection: AVCaptureConnection) {
        frameAt = maxOf(frameAt, nowMs())
        if (!active) return
        val e = eye(); if (!e.due()) return
        val px = CMSampleBufferGetImageBuffer(didOutputSampleBuffer ?: return) ?: return
        val vw = viewW; val vh = viewH; if (vw <= 0 || vh <= 0) return
        // La cámara entrega la imagen acostada; parada mide alto x ancho
        val iw = CVPixelBufferGetHeight(px).toDouble(); val ih = CVPixelBufferGetWidth(px).toDouble()
        // La vista previa llena la pantalla y recorta los lados: de 0 a 1 en pantalla a píxeles de la imagen parada
        val k = maxOf(vw / iw, vh / ih); val dx = (iw - vw / k) / 2; val dy = (ih - vh / k) / 2; val sx = vw / k; val sy = vh / k
        val still = e.look(small(px, dx, dy, sx, sy, iw.toInt()) ?: return); val q = e.quad
        dispatch_async(dispatch_get_main_queue()) { if (active) onQuad(q) }
        if (!still || busy) return
        val mine = copy(px) ?: return
        busy = true; val framed = q != null; val warp = Warp((q ?: Quad.ALL).points)
        val pieces = ArrayList<Piece>()
        autoreleasepool {
            val full = CIImage.imageWithCVPixelBuffer(mine)
            for (z in e.zones(framed)) {
                // Core Image cuenta desde abajo: en la imagen acostada, x es lo de arriba a abajo y y lo de izquierda a derecha
                fun at(u: Float, v: Float): CIVector { val p = warp.at(u, v); return CIVector.vectorWithX((dy + p.y * sy).coerceIn(0.0, ih), Y = (dx + p.x * sx).coerceIn(0.0, iw)) }
                val f = CIFilter.filterWithName("CIPerspectiveCorrection") ?: continue
                f.setValue(full, forKey = "inputImage"); f.setValue(at(z.l, z.t), forKey = "inputTopLeft"); f.setValue(at(z.r, z.t), forKey = "inputTopRight"); f.setValue(at(z.r, z.b), forKey = "inputBottomRight"); f.setValue(at(z.l, z.b), forKey = "inputBottomLeft")
                val o = f.outputImage ?: continue; ci.createCGImage(o, fromRect = o.extent)?.let { pieces += Piece(z, it) }
            }
        }
        if (pieces.isEmpty()) { busy = false; return }
        dispatch_async(reader) {
            autoreleasepool {
                val lines = pieces.flatMap { p ->
                    val req = VNRecognizeTextRequest(completionHandler = null).apply { recognitionLevel = VNRequestTextRecognitionLevelAccurate; usesLanguageCorrection = false; minimumTextHeight = 0f }
                    VNImageRequestHandler(cGImage = p.image, options = emptyMap<Any?, Any?>()).performRequests(listOf(req), null); CGImageRelease(p.image); val z = p.z
                    req.results.orEmpty().filterIsInstance<VNRecognizedTextObservation>().mapNotNull { o ->
                        val t = (o.topCandidates(1u).firstOrNull() as? VNRecognizedText)?.string ?: return@mapNotNull null
                        o.boundingBox.useContents { OcrLine(t, z.l + origin.x.toFloat() * (z.r - z.l), z.t + (1 - origin.y - size.height).toFloat() * (z.b - z.t), size.width.toFloat() * (z.r - z.l), size.height.toFloat() * (z.b - z.t)) }
                    }
                }
                val r = e.read(lines, framed); busy = false
                dispatch_async(dispatch_get_main_queue()) { if (active) onReading(r) }
            }
        }
    }

    /**
     * Copia el cuadro a memoria propia, siempre la misma. La cámara tiene pocos cuadros y deja de mandar si no se los devuelven;
     * CIImage retiene el suyo hasta que Kotlin limpia la memoria, que puede tardar segundos, así que nunca debe recibir uno de la cámara.
     */
    private fun copy(px: CVImageBufferRef): CVPixelBufferRef? {
        val w = CVPixelBufferGetWidth(px); val h = CVPixelBufferGetHeight(px); val f = CVPixelBufferGetPixelFormatType(px)
        var b = own
        if (b == null || CVPixelBufferGetWidth(b) != w || CVPixelBufferGetHeight(b) != h || CVPixelBufferGetPixelFormatType(b) != f) {
            b?.let { CVPixelBufferRelease(it) }; own = null
            b = memScoped { val o = alloc<CVPixelBufferRefVar>(); if (CVPixelBufferCreate(null, w, h, f, null, o.ptr) != kCVReturnSuccess) null else o.value } ?: return null
            own = b
        }
        if (CVPixelBufferLockBaseAddress(px, kCVPixelBufferLock_ReadOnly) != kCVReturnSuccess) return null
        if (CVPixelBufferLockBaseAddress(b, 0u) != kCVReturnSuccess) { CVPixelBufferUnlockBaseAddress(px, kCVPixelBufferLock_ReadOnly); return null }
        try {
            fun plane(from: COpaquePointer?, a: ULong, to: COpaquePointer?, z: ULong, rows: Int): Boolean {
                val s = from?.reinterpret<UByteVar>() ?: return false; val d = to?.reinterpret<UByteVar>() ?: return false
                if (a == z) memcpy(d, s, a * rows.toULong()) else for (y in 0 until rows) memcpy(d + y * z.toLong(), s + y * a.toLong(), minOf(a, z))
                return true
            }
            val ok = if (!CVPixelBufferIsPlanar(px)) plane(CVPixelBufferGetBaseAddress(px), CVPixelBufferGetBytesPerRow(px), CVPixelBufferGetBaseAddress(b), CVPixelBufferGetBytesPerRow(b), h.toInt())
                else (0 until CVPixelBufferGetPlaneCount(px).toInt()).all { val i = it.toULong(); plane(CVPixelBufferGetBaseAddressOfPlane(px, i), CVPixelBufferGetBytesPerRowOfPlane(px, i), CVPixelBufferGetBaseAddressOfPlane(b, i), CVPixelBufferGetBytesPerRowOfPlane(b, i), CVPixelBufferGetHeightOfPlane(px, i).toInt()) }
            if (!ok) return null
            CVBufferPropagateAttachments(px, b); return b
        } finally { CVPixelBufferUnlockBaseAddress(b, 0u); CVPixelBufferUnlockBaseAddress(px, kCVPixelBufferLock_ReadOnly) }
    }

    /** Copia chica en gris de lo que se ve, ya parada. */
    private fun small(px: CVImageBufferRef, dx: Double, dy: Double, sx: Double, sy: Double, rows: Int): Gray? {
        CVPixelBufferLockBaseAddress(px, kCVPixelBufferLock_ReadOnly)
        try {
            val planar = CVPixelBufferIsPlanar(px)
            val base = (if (planar) CVPixelBufferGetBaseAddressOfPlane(px, 0u) else CVPixelBufferGetBaseAddress(px))?.reinterpret<UByteVar>() ?: return null
            val stride = (if (planar) CVPixelBufferGetBytesPerRowOfPlane(px, 0u) else CVPixelBufferGetBytesPerRow(px)).toInt(); val step = if (planar) 1 else 4; val off = if (planar) 0 else 1
            val cols = CVPixelBufferGetWidth(px).toInt(); val w = 144; val h = (w * sy / sx).toInt(); val g = Gray(w, h); val s = sx / w; val half = (s / 2).toInt()
            for (j in 0 until h) for (i in 0 until w) {
                // parada (u, v) es acostada (v, alto - 1 - u); se promedian cuatro puntos para quitar grano
                val v = (dy + j * s).toInt(); val u = (dx + i * s).toInt(); var sum = 0
                for (m in 0..1) for (n in 0..1) { val x = (v + m * half).coerceIn(0, cols - 1); val y = (rows - 1 - u - n * half).coerceIn(0, rows - 1); sum += base[y * stride + x * step + off].toInt() }
                g.px[j * w + i] = (sum / 4).toByte()
            }
            return g
        } finally { CVPixelBufferUnlockBaseAddress(px, kCVPixelBufferLock_ReadOnly) }
    }
}

actual fun openAppSettings() {
    NSURL.URLWithString(UIApplicationOpenSettingsURLString)?.let { UIApplication.sharedApplication.openURL(it, emptyMap<Any?, Any>(), null) }
}
