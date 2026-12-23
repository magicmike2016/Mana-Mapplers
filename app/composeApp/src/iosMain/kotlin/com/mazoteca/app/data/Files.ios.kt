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
}

actual fun nowMs(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()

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

private object Picker : NSObject(), UIDocumentPickerDelegateProtocol {
    var wait: ((String?) -> Unit)? = null
    @OptIn(ExperimentalForeignApi::class)
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        val u = didPickDocumentsAtURLs.firstOrNull() as? NSURL
        val t = u?.let { NSString.stringWithContentsOfURL(it, NSUTF8StringEncoding, null) ?: NSString.stringWithContentsOfURL(it, NSISOLatin1StringEncoding, null) }
        wait?.invoke(t); wait = null
    }
    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) { wait?.invoke(null); wait = null }
}
actual fun pickTextFile(onText: (String?) -> Unit) {
    val root = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return onText(null)
    Picker.wait = onText
    root.presentViewController(UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeText, UTTypeCommaSeparatedText, UTTypeJSON, UTTypeData), asCopy = true).apply { delegate = Picker }, true, null)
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
