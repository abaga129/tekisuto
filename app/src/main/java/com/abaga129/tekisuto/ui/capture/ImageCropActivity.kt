package com.abaga129.tekisuto.ui.capture

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.ui.BaseActivity
import com.abaga129.tekisuto.ui.lookup.LookupActivity
import com.yalantis.ucrop.UCrop
import java.io.File

/** Lets the user crop (and adjust) a screenshot, then opens the crop in the lookup screen. */
class ImageCropActivity : BaseActivity() {

    private val crop = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val output = result.data?.let(UCrop::getOutput)?.path
        if (result.resultCode == RESULT_OK && output != null) {
            // The lookup joins this task, so only this screen may close, not the task.
            startActivity(LookupActivity.intent(this, File(output)))
            finish()
            return@registerForActivityResult
        }
        if (result.resultCode == UCrop.RESULT_ERROR) Toast.makeText(this, R.string.crop_failed, Toast.LENGTH_SHORT).show()
        // Cancelled: close the task the floating button opened for the crop.
        finishAndRemoveTask()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_image_crop)
        if (savedInstanceState != null) return

        val source = intent.getStringExtra(EXTRA_PATH)?.let(::File)
        if (source == null || !source.exists()) {
            Toast.makeText(this, R.string.crop_failed, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val destination = File(source.parentFile, "cropped_${System.currentTimeMillis()}.jpg")
        val options = UCrop.Options().apply {
            setCompressionQuality(90)
            setFreeStyleCropEnabled(true)
            setShowCropGrid(true)
            setBrightnessEnabled(true)
            setContrastEnabled(true)
            setSaturationEnabled(true)
            setSharpnessEnabled(true)
            setToolbarTitle(getString(R.string.crop_image))
            setStatusBarColor(ContextCompat.getColor(this@ImageCropActivity, R.color.purple_700))
            setToolbarColor(ContextCompat.getColor(this@ImageCropActivity, R.color.purple_500))
            setActiveControlsWidgetColor(ContextCompat.getColor(this@ImageCropActivity, R.color.purple_500))
            setToolbarWidgetColor(ContextCompat.getColor(this@ImageCropActivity, android.R.color.white))
        }
        crop.launch(UCrop.of(Uri.fromFile(source), Uri.fromFile(destination)).withOptions(options).getIntent(this))
    }

    companion object {
        private const val EXTRA_PATH = "screenshot_path"

        fun intent(context: Context, screenshot: File): Intent =
            Intent(context, ImageCropActivity::class.java).putExtra(EXTRA_PATH, screenshot.absolutePath)
    }
}
