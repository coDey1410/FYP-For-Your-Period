// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.care

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.oned.UPCEReader
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Tightly packed 8-bit brightness image. */
class Luma(val data: ByteArray, val width: Int, val height: Int)

/** Copies a camera brightness plane, dropping row padding and turning it upright. [degrees] is clockwise: 0, 90, 180 or 270. */
fun uprightLuma(plane: ByteArray, rowStride: Int, width: Int, height: Int, degrees: Int): Luma {
    val swap = degrees % 180 != 0
    val w = if (swap) height else width; val h = if (swap) width else height
    val out = ByteArray(w * h)
    for (y in 0 until height) for (x in 0 until width) {
        val i = when (degrees) {
            90 -> x * w + (height - 1 - y)
            180 -> (height - 1 - y) * w + (width - 1 - x)
            270 -> (width - 1 - x) * w + y
            else -> y * w + x
        }
        out[i] = plane[y * rowStride + x]
    }
    return Luma(out, w, h)
}

/** Finds a retail barcode held level. Null when there is none, or its check digit is wrong. */
class BarcodeDecoder {
    private val reader = MultiFormatReader().apply {
        setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E), DecodeHintType.TRY_HARDER to true))
    }
    fun decode(image: Luma): String? = try {
        val source = PlanarYUVLuminanceSource(image.data, image.width, image.height, 0, 0, image.width, image.height, false)
        val r = reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
        // The short UPC-E form looks like an EAN-8 but is a different product number until expanded.
        cleanBarcode(if (r.barcodeFormat == BarcodeFormat.UPC_E) UPCEReader.convertUPCEtoUPCA(r.text) else r.text)
    } catch (_: ReaderException) { null } finally { reader.reset() }
}

/** Live camera view that reports the first barcode it reads. Frames stay in memory and are never saved. Needs the camera permission. */
@Composable
internal fun BarcodeCamera(onCode: (String) -> Unit, onError: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    val found by rememberUpdatedState(onCode); val failed by rememberUpdatedState(onError)
    DisposableEffect(owner) {
        val worker = Executors.newSingleThreadExecutor(); val main = ContextCompat.getMainExecutor(context)
        val decoder = BarcodeDecoder(); val done = AtomicBoolean(false)
        val preview = Preview.Builder().build().apply { surfaceProvider = view.surfaceProvider }
        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        analysis.setAnalyzer(worker) { frame ->
            val code = frame.use { if (done.get()) null else decoder.decode(it.upright()) }
            if (code != null && done.compareAndSet(false, true)) main.execute { found(code) }
        }
        var provider: ProcessCameraProvider? = null
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (!done.get()) try {
                provider = future.get().also { it.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis) }
            } catch (_: Exception) { failed() } // No camera, or another app holds it.
        }, main)
        onDispose { done.set(true); provider?.unbind(preview, analysis); analysis.clearAnalyzer(); worker.shutdown() }
    }
    AndroidView({ view }, modifier)
}

private fun ImageProxy.upright(): Luma {
    val p = planes[0]; val bytes = ByteArray(p.buffer.remaining()).also { p.buffer.get(it) }
    return uprightLuma(bytes, p.rowStride, width, height, imageInfo.rotationDegrees)
}
