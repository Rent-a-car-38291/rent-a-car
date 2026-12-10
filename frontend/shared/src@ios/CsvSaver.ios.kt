package com.avans.rentacar.files

import androidx.compose.runtime.Composable
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.writeToURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication

// shortcut: not built or tried on an iPhone yet (CI has no Mac); check it on a Mac before relying on it.
@OptIn(ExperimentalForeignApi::class)
private val ShareSheetCsvSaver = CsvSaver { fileName, csv ->
    val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + fileName)
    NSString.create(string = csv).writeToURL(url, atomically = true, encoding = NSUTF8StringEncoding, error = null)
    val sheet = UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
    var top = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (top?.presentedViewController != null) top = top.presentedViewController
    sheet.popoverPresentationController?.sourceView = top?.view
    top?.presentViewController(sheet, animated = true, completion = null)
}

@Composable
actual fun rememberCsvSaver(): CsvSaver = ShareSheetCsvSaver
