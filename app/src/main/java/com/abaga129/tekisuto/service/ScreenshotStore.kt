package com.abaga129.tekisuto.service

import android.content.Context
import android.graphics.Bitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Saves screenshots for the crop screen, the lookup screen and Anki cards. Keeps the newest few. */
@Singleton
class ScreenshotStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val dir get() = File(context.cacheDir, "screenshots").apply { mkdirs() }

    suspend fun save(bitmap: Bitmap, prefix: String = "screenshot"): File = withContext(Dispatchers.IO) {
        val file = File(dir, "${prefix}_${System.currentTimeMillis()}.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        prune()
        file
    }

    private fun prune() {
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(KEEP)?.forEach { it.delete() }
    }

    private companion object {
        const val KEEP = 20
    }
}
