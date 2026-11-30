package dev.sagron.zerotrustcamera.capture.zt

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Finds faces and number plates to blur before a photo is shared, all on the phone.
 *
 * Faces: MediaPipe's BlazeFace short-range model (Apache 2.0, assets/vision, fetched at build
 * time by tool/fetch_vision_model.sh) run over the whole photo and over overlapping tiles, so
 * faces further away are found too, joined with Android's own face detector. Plates: Tesseract
 * reads the scattered text and lines that look like a plate are kept (RedactMath.looksLikePlate).
 * Boxes are 0 to 1 of the photo, ready for EditOp.Hide.
 */
object Redact {
    private const val TAG = "Redact"
    private const val FACE_MODEL = "vision/blaze_face_short_range.tflite"
    private const val MIN_SCORE = 0.6f

    private val lock = Any()
    private var interpreter: Interpreter? = null
    private val anchors = RedactMath.faceAnchors()

    /**
     * What was found. [complete] is false when a detector could not run (its model is missing or
     * it failed), so an empty result then does not mean the photo is clear.
     */
    data class Found(val faces: List<RectF>, val plates: List<RectF>, val complete: Boolean = true) {
        val all: List<RectF> get() = faces + plates
    }

    /** Faces and plates in [photo]. Slow: never on the main thread. */
    fun find(ctx: Context, photo: Bitmap): Found {
        val faces = facesChecked(ctx, photo)
        val plates = platesChecked(ctx, photo)
        return Found(faces.first, plates.first, faces.second && plates.second)
    }

    /** [photo] with [boxes] under a coarse mosaic, as a new bitmap. */
    fun blur(photo: Bitmap, boxes: List<RectF>): Bitmap = PhotoEdit.render(photo, listOf(EditOp.Hide(boxes)))

    fun faces(ctx: Context, photo: Bitmap): List<RectF> = facesChecked(ctx, photo).first

    /** The faces, and whether the model ran (false: only Android's own detector looked). */
    private fun facesChecked(ctx: Context, photo: Bitmap): Pair<List<RectF>, Boolean> {
        val found = ArrayList<FloatArray>()
        var ran = false
        // Plenty for the tiles below, and much quicker to draw than a full-size photo.
        val small = PhotoEdit.fit(photo, 1600)
        try {
            modelFaces(ctx, small)?.let {
                found += it
                ran = true
            }
        } catch (e: Exception) {
            Log.w(TAG, "faces", e)
        } finally {
            if (small !== photo) small.recycle()
        }
        // Android's detector finds some the model misses (and the other way round).
        for (r in PhotoEdit.findFaces(photo)) found += floatArrayOf(r.left, r.top, r.right, r.bottom)
        return RedactMath.merge(found).map { RedactMath.padFace(it).toRect() } to ran
    }

    private fun load(ctx: Context): Interpreter? {
        interpreter?.let { return it }
        if (ctx.assets.list("vision")?.contains("blaze_face_short_range.tflite") != true) return null
        val bytes = ctx.assets.open(FACE_MODEL).use { it.readBytes() }
        val model = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        model.put(bytes).rewind()
        return Interpreter(model, Interpreter.Options().setNumThreads(2)).also { interpreter = it }
    }

    /**
     * The model looks at 128 by 128 pixels, so a face a tenth of a big photo wide is only a few
     * pixels there. It runs on the whole photo, then on square tiles of half and a third of the
     * shorter side, overlapping by a quarter.
     */
    private fun modelFaces(ctx: Context, photo: Bitmap): List<FloatArray>? = synchronized(lock) {
        val model = load(ctx) ?: return null
        val w = photo.width
        val h = photo.height
        val out = ArrayList<FloatArray>()
        // The whole photo, letterboxed into a square.
        val side = max(w, h)
        out += run(model, photo, -(side - w) / 2, -(side - h) / 2, side, w, h)
        val short = min(w, h)
        for (parts in intArrayOf(2, 3)) {
            val tile = (short / parts.toFloat() * 1.25f).roundToInt()
            if (tile < RedactMath.FACE_INPUT) continue
            val step = (tile * 0.75f).roundToInt().coerceAtLeast(1)
            var y = 0
            while (true) {
                var x = 0
                while (true) {
                    out += run(model, photo, x, y, tile, w, h)
                    if (x + tile >= w) break
                    x = min(x + step, w - tile)
                }
                if (y + tile >= h) break
                y = min(y + step, h - tile)
            }
        }
        out
    }

    /** Faces in the [side]-pixel square of [photo] at [left], [top], in 0 to 1 of the photo. */
    private fun run(model: Interpreter, photo: Bitmap, left: Int, top: Int, side: Int, w: Int, h: Int): List<FloatArray> {
        val n = RedactMath.FACE_INPUT
        val square = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(square)
        canvas.drawColor(Color.BLACK)
        val scale = n / side.toFloat()
        canvas.scale(scale, scale)
        canvas.drawBitmap(photo, -left.toFloat(), -top.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
        val px = IntArray(n * n)
        square.getPixels(px, 0, n, 0, 0, n, n)
        square.recycle()
        // Pixels as -1 to 1, the range the model was trained on.
        val input = ByteBuffer.allocateDirect(n * n * 3 * 4).order(ByteOrder.nativeOrder())
        for (p in px) {
            input.putFloat(((p shr 16) and 0xff) / 127.5f - 1f)
            input.putFloat(((p shr 8) and 0xff) / 127.5f - 1f)
            input.putFloat((p and 0xff) / 127.5f - 1f)
        }
        input.rewind()
        val regressors = Array(1) { Array(896) { FloatArray(16) } }
        val scores = Array(1) { Array(896) { FloatArray(1) } }
        val outputs = HashMap<Int, Any>()
        // Output order as in the model file: regressors, then classificators.
        for (i in 0 until model.outputTensorCount) {
            val shape = model.getOutputTensor(i).shape()
            outputs[i] = if (shape.last() == 16) regressors else scores
        }
        model.runForMultipleInputsOutputs(arrayOf(input), outputs)
        val reg = FloatArray(896 * 16)
        val cls = FloatArray(896)
        for (i in 0 until 896) {
            System.arraycopy(regressors[0][i], 0, reg, i * 16, 16)
            cls[i] = scores[0][i][0]
        }
        return RedactMath.decodeFaces(reg, cls, anchors, MIN_SCORE).map { b ->
            floatArrayOf(
                (left + b[0] * side) / w, (top + b[1] * side) / h,
                (left + b[2] * side) / w, (top + b[3] * side) / h,
            )
        }
    }

    /**
     * Number plates: runs of one to three words on a line, or whole lines, that look like a
     * plate. The photo is read at up to 2400 pixels on its longer side.
     */
    fun plates(ctx: Context, photo: Bitmap): List<RectF> = platesChecked(ctx, photo).first

    /** The plates, and whether reading the text worked. */
    private fun platesChecked(ctx: Context, photo: Bitmap): Pair<List<RectF>, Boolean> {
        val small = PhotoEdit.fit(photo, 2400)
        try {
            // Unreadable is not "no plates": the caller then leaves the photo out.
            val words = Ocr.words(ctx, small) ?: return emptyList<RectF>() to false
            val found = ArrayList<FloatArray>()
            for ((_, line) in words.groupBy { it.line }) {
                val sorted = line.sortedBy { it.box.left }
                for (start in sorted.indices) {
                    for (end in start until min(start + 3, sorted.size)) {
                        val run = sorted.subList(start, end + 1)
                        if (RedactMath.looksLikePlate(run.joinToString(" ") { it.text })) {
                            found += floatArrayOf(
                                run.minOf { it.box.left } / small.width.toFloat(),
                                run.minOf { it.box.top } / small.height.toFloat(),
                                run.maxOf { it.box.right } / small.width.toFloat(),
                                run.maxOf { it.box.bottom } / small.height.toFloat(),
                            )
                        }
                    }
                }
            }
            return RedactMath.merge(found).map { RedactMath.padPlate(it).toRect() } to true
        } catch (e: Exception) {
            Log.w(TAG, "plates", e)
            return emptyList<RectF>() to false
        } finally {
            if (small !== photo) small.recycle()
        }
    }

    private fun FloatArray.toRect() = RectF(this[0], this[1], this[2], this[3])
}
