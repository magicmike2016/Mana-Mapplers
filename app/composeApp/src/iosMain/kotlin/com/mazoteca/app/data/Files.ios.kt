package com.mazoteca.app.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.*
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication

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
    UIApplication.sharedApplication.keyWindow?.rootViewController?.presentViewController(vc, true, null)
}

actual fun shareText(title: String, text: String) = present(listOf(text))

@OptIn(ExperimentalForeignApi::class)
actual fun shareFile(fileName: String, mime: String, text: String) {
    val path = NSTemporaryDirectory() + fileName
    @Suppress("CAST_NEVER_SUCCEEDS")
    (text as NSString).writeToFile(path, true, NSUTF8StringEncoding, null)
    present(listOf(NSURL.fileURLWithPath(path)))
}
