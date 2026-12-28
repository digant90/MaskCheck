package com.maskcheck.app.detection

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * Classifies a face crop as mask / no mask using the MobileNetV2 checkpoint
 * exported by Scripts/export_mask_tflite.py.
 *
 * Preprocessing matches training: the crop is stretched to 224x224 and each
 * channel is scaled with pixel / 127.5 - 1. Output index 0 = mask, 1 = no_mask.
 */
class MaskClassifier(context: Context) : AutoCloseable {

    private val interpreter: Interpreter
    private val input: ByteBuffer = ByteBuffer
        .allocateDirect(4 * INPUT_SIZE * INPUT_SIZE * 3)
        .order(ByteOrder.nativeOrder())
    private val output = Array(1) { FloatArray(2) }
    private val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)

    init {
        val options = Interpreter.Options().setNumThreads(2)
        interpreter = Interpreter(loadModel(context), options)
    }

    /** Classifies the padded face region of an upright frame. */
    fun classify(frame: Bitmap, region: RectF): Prediction {
        val left = (region.left * frame.width).toInt().coerceIn(0, frame.width - 1)
        val top = (region.top * frame.height).toInt().coerceIn(0, frame.height - 1)
        val width = (region.width() * frame.width).toInt().coerceIn(1, frame.width - left)
        val height = (region.height() * frame.height).toInt().coerceIn(1, frame.height - top)

        val crop = Bitmap.createBitmap(frame, left, top, width, height)
        val scaled = Bitmap.createScaledBitmap(crop, INPUT_SIZE, INPUT_SIZE, true)
        if (scaled !== crop) crop.recycle()

        scaled.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        scaled.recycle()

        input.rewind()
        for (pixel in pixels) {
            input.putFloat(((pixel shr 16) and 0xFF) / 127.5f - 1f)
            input.putFloat(((pixel shr 8) and 0xFF) / 127.5f - 1f)
            input.putFloat((pixel and 0xFF) / 127.5f - 1f)
        }

        interpreter.run(input, output)
        val mask = output[0][0]
        val noMask = output[0][1]
        return if (mask >= noMask) {
            Prediction(index = 0, confidence = mask)
        } else {
            Prediction(index = 1, confidence = noMask)
        }
    }

    override fun close() {
        interpreter.close()
    }

    private fun loadModel(context: Context): MappedByteBuffer {
        context.assets.openFd(MODEL_ASSET).use { fd ->
            FileInputStream(fd.fileDescriptor).channel.use { channel ->
                return channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
            }
        }
    }

    /** Top class index (0 = mask, 1 = no_mask) and its softmax probability. */
    data class Prediction(val index: Int, val confidence: Float)

    companion object {
        const val INPUT_SIZE = 224
        const val MODEL_ASSET = "mask_classifier.tflite"
        const val CONFIDENCE_THRESHOLD = 0.6f
    }
}
