package com.mazoteca.app.data

import kotlinx.cinterop.*
import platform.Foundation.*
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.popoverPresentationController
import platform.UniformTypeIdentifiers.*
import platform.darwin.NSObject

@OptIn(ExperimentalForeignApi::class)
private fun dir(): String {
    val urls = NSFileManager.defaultManager.URLsForDirectory(NSApplicationSupportDirectory, NSUserDomainMask)
    val url = (urls.first() as NSURL).URLByAppendingPathComponent("Mazoteca")!!
    NSFileManager.defaultManager.createDirectoryAtURL(url, true, null, null)
    return url.path!!
}

@OptIn(ExperimentalForeignApi::class)
actual object Files {
    actual fun read(name: String): String? = NSString.stringWithContentsOfFile("${dir()}/$name", NSUTF8StringEncoding, null)
    actual fun write(name: String, text: String) {
        @Suppress("CAST_NEVER_SUCCEEDS")
        (text as NSString).writeToFile("${dir()}/$name", true, NSUTF8StringEncoding, null)
    }
    actual fun readBytes(name: String): ByteArray? = NSData.dataWithContentsOfFile("${dir()}/$name")?.toBytes()
    actual fun writeBytes(name: String, b: ByteArray) { b.data().writeToFile("${dir()}/$name", true) }
}

actual fun nowMs(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()
actual fun zoneOffsetMs(at: Long): Long = NSTimeZone.localTimeZone.secondsFromGMTForDate(NSDate.dateWithTimeIntervalSince1970(at / 1000.0)) * 1000L

private fun present(items: List<Any>) {
    val vc = UIActivityViewController(items, null)
    val root = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return
    vc.popoverPresentationController?.sourceView = root.view // en iPad es obligatorio
    root.presentViewController(vc, true, null)
}

actual fun shareText(title: String, text: String) = present(listOf(text))

@OptIn(ExperimentalForeignApi::class)
actual fun shareFile(fileName: String, mime: String, text: String) {
    val path = NSTemporaryDirectory() + fileName
    @Suppress("CAST_NEVER_SUCCEEDS")
    (text as NSString).writeToFile(path, true, NSUTF8StringEncoding, null)
    present(listOf(NSURL.fileURLWithPath(path)))
}

/** Clase y no object: el compilador de iPhone no acepta un object que hereda de NSObject. */
private class Picker(private var wait: ((String?) -> Unit)?) : NSObject(), UIDocumentPickerDelegateProtocol {
    @OptIn(ExperimentalForeignApi::class)
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        val u = didPickDocumentsAtURLs.firstOrNull() as? NSURL
        val t = u?.let { NSString.stringWithContentsOfURL(it, NSUTF8StringEncoding, null) ?: NSString.stringWithContentsOfURL(it, NSISOLatin1StringEncoding, null) }
        done(t)
    }
    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) { done(null) }
    private fun done(t: String?) { val f = wait; wait = null; picker = null; f?.invoke(t) }
}
/** iOS no retiene al delegado; se guarda aquí mientras el selector está abierto. */
private var picker: Picker? = null

actual fun pickTextFile(onText: (String?) -> Unit) {
    val root = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return onText(null)
    val p = Picker(onText); picker = p
    root.presentViewController(UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeText, UTTypeCommaSeparatedText, UTTypeJSON, UTTypeData), asCopy = true).apply { delegate = p }, true, null)
}

/* deflate sin encabezado, igual que la web (es lo que Apple llama Zlib) */
@OptIn(ExperimentalForeignApi::class)
private fun NSData.toBytes(): ByteArray = ByteArray(length.toInt()).also { b -> if (b.isNotEmpty()) b.usePinned { platform.posix.memcpy(it.addressOf(0), bytes, length) } }
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun ByteArray.data(): NSData = if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.convert()) }
@OptIn(ExperimentalForeignApi::class)
actual fun deflate(b: ByteArray): ByteArray = b.data().compressedDataUsingAlgorithm(NSDataCompressionAlgorithmZlib, null)?.toBytes() ?: ByteArray(0)
@OptIn(ExperimentalForeignApi::class)
actual fun inflate(b: ByteArray, max: Int): ByteArray? = b.data().decompressedDataUsingAlgorithm(NSDataCompressionAlgorithmZlib, null)?.takeIf { it.length.toLong() <= max }?.toBytes()
