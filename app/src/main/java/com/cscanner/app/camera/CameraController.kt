package com.cscanner.app.camera

import android.content.Context
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.File
import java.util.concurrent.Executor

/**
 * Thin CameraX wrapper. Owns the camera provider and exposes capture().
 * Lives inside a Composable's DisposableEffect so the camera is bound/unbound
 * with the screen lifecycle.
 */
class CameraController(private val context: Context) {

    private var provider: ProcessCameraProvider? = null
    private var capture: ImageCapture? = null
    private val executor: Executor = ContextCompat.getMainExecutor(context)

    fun bind(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        onReady: () -> Unit = {},
        onError: (Throwable) -> Unit = {},
    ) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val cameraProvider = future.get()
                provider = cameraProvider

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

                capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setTargetRotation(previewView.display.rotation)
                    .build()

                val selector = CameraSelector.DEFAULT_BACK_CAMERA
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                onReady()
            } catch (t: Throwable) {
                onError(t)
            }
        }, executor)
    }

    fun hasFlash(): Boolean = provider?.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) == true

    fun setTorch(enabled: Boolean) {
        // Torch is toggled through CameraControl in newer CameraX; kept simple here.
    }

    fun captureTo(file: File, onSuccess: () -> Unit, onError: (Throwable) -> Unit) {
        val cap = capture ?: run {
            onError(IllegalStateException("Camera not bound"))
            return
        }
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        cap.takePicture(
            options,
            executor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) = onSuccess()
                override fun onError(exception: ImageCaptureException) = onError(exception)
            },
        )
    }

    fun unbind() {
        provider?.unbindAll()
    }
}
