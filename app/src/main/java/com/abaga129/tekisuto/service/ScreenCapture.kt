package com.abaga129.tekisuto.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.view.Display
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executor
import kotlin.coroutines.resume

/** Screenshots through the accessibility service, as mutable software bitmaps. */
class ScreenCapture(private val service: AccessibilityService) {

    /** Returns null if the system refused (for example, a secure window is showing). */
    suspend fun capture(): Bitmap? = suspendCancellableCoroutine { continuation ->
        val executor = Executor { it.run() }
        service.takeScreenshot(
            Display.DEFAULT_DISPLAY,
            executor,
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    val bitmap = result.hardwareBuffer.use { buffer ->
                        // Hardware bitmaps can't be read by ML Kit or drawn into, so copy to software.
                        Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)?.let { hardware ->
                            hardware.copy(Bitmap.Config.ARGB_8888, false).also { hardware.recycle() }
                        }
                    }
                    continuation.resume(bitmap)
                }

                override fun onFailure(errorCode: Int) {
                    continuation.resume(null)
                }
            },
        )
    }
}
