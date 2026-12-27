package com.abaga129.tekisuto.ui.capture

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.ScaleGestureDetector
import android.view.Surface
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.databinding.ActivityCameraCaptureBinding
import com.abaga129.tekisuto.ui.BaseActivity
import com.abaga129.tekisuto.ui.lookup.LookupActivity
import dagger.hilt.android.AndroidEntryPoint
import java.io.File
import java.util.Locale

/** Takes a photo and opens it in the lookup screen, which runs OCR on it. */
@AndroidEntryPoint
class CameraCaptureActivity : BaseActivity() {

    private lateinit var binding: ActivityCameraCaptureBinding
    private var imageCapture: ImageCapture? = null
    private var camera: Camera? = null

    private val requestPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            startCamera()
        } else {
            Toast.makeText(this, R.string.camera_permission_required, Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCameraCaptureBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val pinch = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    zoomBy(detector.scaleFactor)
                    return true
                }
            },
        )
        binding.viewFinder.setOnTouchListener { _, event -> pinch.onTouchEvent(event) }
        binding.imageCaptureButton.setOnClickListener { takePhoto() }
        binding.closeButton.setOnClickListener { finish() }
        binding.zoomInButton.setOnClickListener { zoomBy(1.5f) }
        binding.zoomOutButton.setOnClickListener { zoomBy(1 / 1.5f) }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            requestPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().also { it.surfaceProvider = binding.viewFinder.surfaceProvider }
            val capture = ImageCapture.Builder().setTargetRotation(rotation()).build()
            provider.unbindAll()
            camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture).also { cam ->
                cam.cameraInfo.zoomState.observe(this) { state ->
                    binding.zoomLevelText.text = String.format(Locale.getDefault(), "%.1fx", state.zoomRatio)
                }
            }
            imageCapture = capture
        }, ContextCompat.getMainExecutor(this))
    }

    /** The view isn't attached yet when the camera opens straight from the floating button. */
    private fun rotation(): Int = (binding.viewFinder.display ?: display)?.rotation ?: Surface.ROTATION_0

    private fun takePhoto() {
        val capture = imageCapture ?: return
        val dir = File(cacheDir, "screenshots").apply { mkdirs() }
        val file = File(dir, "camera_${System.currentTimeMillis()}.jpg")
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    startActivity(LookupActivity.intent(this@CameraCaptureActivity, file))
                    finish()
                }

                override fun onError(exception: ImageCaptureException) {
                    Toast.makeText(this@CameraCaptureActivity, getString(R.string.photo_capture_failed, exception.message), Toast.LENGTH_SHORT).show()
                }
            },
        )
    }

    private fun zoomBy(factor: Float) {
        val cam = camera ?: return
        val state = cam.cameraInfo.zoomState.value ?: return
        cam.cameraControl.setZoomRatio((state.zoomRatio * factor).coerceIn(state.minZoomRatio, state.maxZoomRatio))
    }
}
