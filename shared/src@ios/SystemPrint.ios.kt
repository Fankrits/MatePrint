@file:OptIn(ExperimentalForeignApi::class)

package com.fankrits.mateprint

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIApplication
import platform.UIKit.UIPrintInfo
import platform.UIKit.UIPrintInfoOutputType
import platform.UIKit.UIPrintInteractionController
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// AirPrint: iOS finds the printers, asks for copies, sides and paper, and talks to the printer in whatever language it speaks.
actual fun platformSystemPrint(): SystemPrint? = SystemPrint { job, pdf ->
    withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val controller = UIPrintInteractionController.sharedPrintController
            controller.printInfo = UIPrintInfo.printInfo().apply {
                jobName = job.doc.name
                outputType = UIPrintInfoOutputType.UIPrintInfoOutputGeneral
            }
            controller.printingItem = pdf.toNSData()
            val done = { _: UIPrintInteractionController?, completed: Boolean, error: platform.Foundation.NSError? ->
                when {
                    error != null -> cont.resumeWithException(IllegalStateException(error.localizedDescription))
                    completed -> cont.resume(tr("Sent to the printer"))
                    else -> cont.resume(tr("Cancelled"))
                }
            }
            // iPad needs something to anchor to; iPhone ignores it.
            @Suppress("DEPRECATION")
            val view = UIApplication.sharedApplication.keyWindow?.rootViewController?.view
            if (view == null) controller.presentAnimated(true, done)
            else {
                val (w, h) = view.bounds.useContents { size.width to size.height }
                controller.presentFromRect(CGRectMake(w / 2, h / 2, 1.0, 1.0), inView = view, animated = true, completionHandler = done)
            }
        }
    }
}
