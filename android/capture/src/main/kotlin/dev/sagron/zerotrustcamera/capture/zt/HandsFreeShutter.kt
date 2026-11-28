package dev.sagron.zerotrustcamera.capture.zt

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Takes a photo without touching the phone, each way off until turned on under More settings:
 * - **Hand:** hold a hand up to the camera for a moment and a 3 second countdown starts.
 *   MediaPipe's palm detector (Apache 2.0, assets/vision) looks at a small copy of the preview a
 *   few times a second.
 * - **Clap:** a clap, or a short loud word such as "cheese", takes the photo. Only how loud the
 *   microphone is gets looked at; nothing is recorded or kept, and Android shows its microphone
 *   dot while this listens.
 * Everything stays on the phone. [onTrigger] runs on the main thread with [HAND] or [CLAP].
 */
class HandsFreeShutter(private val ctx: Context, private val onTrigger: (Int) -> Unit) {

    private val main = Handler(Looper.getMainLooper())
    private var thread: HandlerThread? = null
    private var worker: Handler? = null
    private var preview: PreviewView? = null
    private var handOn = false
    private var busy = false
    private var model: Interpreter? = null
    private val anchors = ShutterMath.palmAnchors()
    private val hold = ShutterMath.Hold(HOLD_MS, COOLDOWN_MS)

    // Worker-only buffers.
    private val frame = Bitmap.createBitmap(FRAME_W, FRAME_H, Bitmap.Config.ARGB_8888)
    private val square = Bitmap.createBitmap(ShutterMath.PALM_INPUT, ShutterMath.PALM_INPUT, Bitmap.Config.ARGB_8888)
    private val pixels = IntArray(ShutterMath.PALM_INPUT * ShutterMath.PALM_INPUT)
    private val input = ByteBuffer.allocateDirect(pixels.size * 3 * 4).order(ByteOrder.nativeOrder())
    private val regressors = Array(1) { Array(2016) { FloatArray(18) } }
    private val scores = Array(1) { Array(2016) { FloatArray(1) } }
    private val reg = FloatArray(2016 * 18)
    private val cls = FloatArray(2016)

    // Each listener runs until its own token is cleared, so one still finishing a read can
    // never keep going next to its replacement.
    private var listenToken: java.util.concurrent.atomic.AtomicBoolean? = null
    private var audio: Thread? = null

    /** Whether a photo may be taken now; checked again on the main thread before each trigger. */
    @Volatile var paused = false

    fun start(preview: PreviewView, hand: Boolean, clap: Boolean) {
        stop()
        this.preview = preview
        handOn = hand
        if (hand) {
            thread = HandlerThread("HandsFreeShutter").also { it.start() }
            worker = Handler(thread!!.looper)
            hold.reset()
            main.postDelayed(tick, INTERVAL_MS)
        }
        if (clap && ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startListening()
        }
    }

    fun stop() {
        main.removeCallbacks(tick)
        handOn = false
        thread?.quitSafely()
        thread = null
        worker = null
        busy = false
        listenToken?.set(false)
        listenToken = null
        // The old recorder is released before a new one starts (a read lasts at most 50 ms).
        audio?.let { if (it !== Thread.currentThread()) it.join(500) }
        audio = null
    }

    private fun fire(kind: Int) = main.post { if (!paused) onTrigger(kind) }

    // ---- Hand ----

    private val tick: Runnable = object : Runnable {
        override fun run() {
            val w = worker ?: return
            main.postDelayed(this, INTERVAL_MS)
            if (busy || paused) return
            val pv = preview ?: return
            if (!pv.isShown) return
            when (val child = pv.getChildAt(0)) {
                is SurfaceView -> {
                    if (!child.holder.surface.isValid) return
                    busy = true
                    try {
                        PixelCopy.request(child, frame, { r -> if (r == PixelCopy.SUCCESS) look() else busy = false }, w)
                    } catch (e: IllegalArgumentException) {
                        busy = false
                    }
                }
                is TextureView -> {
                    val bmp = child.getBitmap(FRAME_W, FRAME_H) ?: return
                    busy = true
                    w.post {
                        Canvas(frame).drawBitmap(bmp, 0f, 0f, null)
                        bmp.recycle()
                        look()
                    }
                }
            }
        }
    }

    private fun load(): Interpreter? {
        model?.let { return it }
        if (ctx.assets.list("vision")?.contains(MODEL_FILE) != true) return null
        val bytes = ctx.assets.open("vision/$MODEL_FILE").use { it.readBytes() }
        val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buf.put(bytes).rewind()
        return Interpreter(buf, Interpreter.Options().setNumThreads(2)).also { model = it }
    }

    /** On the worker: is a hand held up in the copied frame? */
    private fun look() {
        try {
            val m = load() ?: return
            val n = ShutterMath.PALM_INPUT
            // The 9:16 frame letterboxed into the model's square, as the model was trained.
            val c = Canvas(square)
            c.drawColor(Color.BLACK)
            val scale = n / FRAME_H.toFloat()
            c.save()
            c.translate((n - FRAME_W * scale) / 2f, 0f)
            c.scale(scale, scale)
            c.drawBitmap(frame, 0f, 0f, null)
            c.restore()
            square.getPixels(pixels, 0, n, 0, 0, n, n)
            input.rewind()
            for (p in pixels) {
                input.putFloat(((p shr 16) and 0xff) / 255f)
                input.putFloat(((p shr 8) and 0xff) / 255f)
                input.putFloat((p and 0xff) / 255f)
            }
            input.rewind()
            val outputs = HashMap<Int, Any>()
            for (i in 0 until m.outputTensorCount) {
                outputs[i] = if (m.getOutputTensor(i).shape().last() == 18) regressors else scores
            }
            m.runForMultipleInputsOutputs(arrayOf(input), outputs)
            for (i in 0 until 2016) {
                System.arraycopy(regressors[0][i], 0, reg, i * 18, 18)
                cls[i] = scores[0][i][0]
            }
            val palm = ShutterMath.bestPalm(reg, cls, anchors, MIN_SCORE, MIN_SIZE)
            if (hold.feed(palm != null, SystemClock.uptimeMillis())) fire(HAND)
        } catch (e: Exception) {
            Log.w(TAG, "hand", e)
        } finally {
            main.post { busy = false }
        }
    }

    // ---- Clap ----

    @SuppressLint("MissingPermission")
    private fun startListening() {
        val token = java.util.concurrent.atomic.AtomicBoolean(true)
        listenToken = token
        audio = Thread({
            val rate = 16000
            val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = try {
                AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(min, rate / 5 * 2))
            } catch (e: Exception) {
                Log.w(TAG, "clap", e)
                return@Thread
            }
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                return@Thread
            }
            val clap = ShutterMath.Clap(RISE_DB, MIN_DB, COOLDOWN_MS)
            // 50 ms at a time.
            val buf = ShortArray(rate / 20)
            try {
                rec.startRecording()
                while (token.get()) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n <= 0) continue
                    val db = ShutterMath.peakDb(buf, n)
                    if (clap.feed(db, SystemClock.uptimeMillis()) && !paused && token.get()) fire(CLAP)
                }
            } catch (e: Exception) {
                Log.w(TAG, "clap", e)
            } finally {
                try { rec.stop() } catch (_: Exception) {}
                rec.release()
            }
        }, "ClapShutter").also { it.start() }
    }

    companion object {
        private const val TAG = "HandsFreeShutter"
        const val HAND = 1
        const val CLAP = 2
        private const val MODEL_FILE = "palm_detection_lite.tflite"
        private const val FRAME_W = 108
        private const val FRAME_H = 192
        private const val INTERVAL_MS = 250L
        private const val MIN_SCORE = 0.8f
        // A hand at least an eighth of the frame: held up to the camera, not someone far away.
        private const val MIN_SIZE = 0.12f
        private const val HOLD_MS = 700L
        private const val COOLDOWN_MS = 5000L
        private const val RISE_DB = 22f
        private const val MIN_DB = -18f
    }
}
