package com.maskcheck.app.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import androidx.camera.core.ImageProxy
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.maskcheck.app.detection.FaceMaskResult
import com.maskcheck.app.detection.MaskClassifier
import com.maskcheck.app.detection.MaskDecision
import com.maskcheck.app.detection.MaskGeometry

/**
 * Runs on every camera frame: finds faces with ML Kit, then classifies each
 * padded face crop with the TFLite mask model. Android counterpart of the iOS
 * CameraSession + MaskDetector pair.
 */
class MaskAnalyzer(
    context: Context,
    private val onResults: (results: List<FaceMaskResult>, imageWidth: Int, imageHeight: Int) -> Unit,
    private val onFailure: (message: String) -> Unit,
) : AutoCloseable {

    private val faceDetector: FaceDetector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .build()
    )

    private val classifier: MaskClassifier? = try {
        MaskClassifier(context.applicationContext)
    } catch (e: Exception) {
        onFailure("The mask classifier could not be loaded.")
        null
    }

    /** Called by CameraX on the analysis executor, once per frame. */
    fun analyze(imageProxy: ImageProxy) {
        try {
            val classifier = classifier ?: return
            val rotation = imageProxy.imageInfo.rotationDegrees
            val raw = imageProxy.toBitmap()
            val upright = rotate(raw, rotation)
            if (upright !== raw) raw.recycle()

            val faces = Tasks.await(faceDetector.process(InputImage.fromBitmap(upright, 0)))

            val results = mutableListOf<FaceMaskResult>()
            for ((index, face) in faces.withIndex()) {
                val box = face.boundingBox
                val normalized = RectF(
                    box.left.toFloat() / upright.width,
                    box.top.toFloat() / upright.height,
                    box.right.toFloat() / upright.width,
                    box.bottom.toFloat() / upright.height,
                )
                val region = MaskGeometry.paddedFaceBox(normalized)
                if (region.width() <= 0.02f || region.height() <= 0.02f) continue

                val prediction = classifier.classify(upright, region)
                results += FaceMaskResult(
                    id = index,
                    box = normalized,
                    decision = decision(prediction),
                    confidence = prediction.confidence,
                )
            }

            onResults(results, upright.width, upright.height)
            upright.recycle()
        } catch (e: Exception) {
            // A single bad frame shouldn't stop the stream; the next frame retries.
        } finally {
            imageProxy.close()
        }
    }

    override fun close() {
        classifier?.close()
        faceDetector.close()
    }

    private fun decision(prediction: MaskClassifier.Prediction): MaskDecision {
        if (prediction.confidence < MaskClassifier.CONFIDENCE_THRESHOLD) return MaskDecision.UNSURE
        return when (prediction.index) {
            0 -> MaskDecision.MASK
            1 -> MaskDecision.NO_MASK
            else -> MaskDecision.UNSURE
        }
    }

    /** CameraX delivers the sensor buffer; rotate it so faces are upright. */
    private fun rotate(bitmap: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return bitmap
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
