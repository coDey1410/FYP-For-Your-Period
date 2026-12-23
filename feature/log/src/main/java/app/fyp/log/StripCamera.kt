// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.log

import android.content.Context
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** The one place that touches camera hardware, so everything else can be tested. */
class StripCamera(private val context: Context) {
    internal val controller = LifecycleCameraController(context).apply {
        setEnabledUseCases(CameraController.IMAGE_CAPTURE)
        cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
        imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
        imageCaptureResolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(ResolutionStrategy(Size(1920, 1440), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
    }

    /** Takes a picture into memory only, reads the part inside [guide], and lets the pixels go. Null if the camera failed. */
    suspend fun read(guide: Guide): StripReading? = suspendCancellableCoroutine { out ->
        controller.takePicture(Dispatchers.Default.asExecutor(), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val reading = runCatching { image.use { analyze(it, guide) } }.getOrNull()
                if (out.isActive) out.resume(reading)
            }
            override fun onError(exception: ImageCaptureException) { if (out.isActive) out.resume(null) }
        })
    }

    private fun analyze(image: ImageProxy, guide: Guide): StripReading {
        val crop = image.cropRect
        val turn = image.imageInfo.rotationDegrees
        val bitmap = image.toBitmap()
        try {
            val box = guideInBuffer(Box4(crop.left, crop.top, crop.right, crop.bottom), turn, guide)
            val px = IntArray(box.width * box.height)
            bitmap.getPixels(px, 0, box.width, box.left, box.top, box.width, box.height)
            val (w, h, upright) = rotatePixels(box.width, box.height, px, turn)
            return StripAnalyzer.read(StripAnalyzer.gray(w, h, upright))
        } finally { bitmap.recycle() }
    }
}

@Composable
fun rememberStripCamera(): StripCamera {
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current
    val camera = remember { StripCamera(context.applicationContext) }
    DisposableEffect(owner) { camera.controller.bindToLifecycle(owner); onDispose { camera.controller.unbind() } }
    return camera
}

@Composable
fun StripPreview(camera: StripCamera, modifier: Modifier = Modifier) = AndroidView({
    // COMPATIBLE draws into a texture, which can be clipped to rounded corners.
    PreviewView(it).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER; controller = camera.controller }
}, modifier)
