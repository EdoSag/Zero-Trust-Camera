package dev.sagron.zerotrustcamera.capture.zt

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.AttributeSet
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import androidx.camera.view.PreviewView

/**
 * The histogram and focus peaking over the viewfinder, each off until turned on under More
 * settings. A few times a second a small copy of the preview is read on a background thread:
 * the histogram shows how its brightness is spread (bars piled at an end mean lost shadows or
 * highlights), and focus peaking paints the sharpest edges, so manual or tap focus can be judged.
 * Nothing is saved; the copy never leaves this view.
 */
class ViewfinderAids @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var preview: PreviewView? = null
    private var histogramOn = false
    private var peakingOn = false
    private var thread: HandlerThread? = null
    private var worker: Handler? = null
    private val main = Handler(Looper.getMainLooper())

    // Read and written on the worker; the main thread only swaps in finished results.
    private val frame = Bitmap.createBitmap(FRAME_W, FRAME_H, Bitmap.Config.ARGB_8888)
    private val pixels = IntArray(FRAME_W * FRAME_H)
    private val edges = BooleanArray(FRAME_W * FRAME_H)
    private var busy = false

    @Volatile private var bars: FloatArray? = null
    private var mask: Bitmap? = null
    private var spareMask: Bitmap? = null

    private val density = resources.displayMetrics.density
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66000000 }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xddffffff.toInt() }
    private val maskPaint = Paint()
    private val path = Path()
    private val box = RectF()
    private val dst = Rect()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
        isFocusable = false
    }

    /** Turns each aid on or off; reading starts once either is on and [preview] is showing. */
    fun show(preview: PreviewView, histogram: Boolean, peaking: Boolean) {
        this.preview = preview
        histogramOn = histogram
        peakingOn = peaking
        if (!histogram) bars = null
        if (!peaking) mask = null
        visibility = if (histogram || peaking) VISIBLE else GONE
        if (histogram || peaking) start() else stop()
        invalidate()
    }

    /** Stops reading the preview (the app was left). */
    fun stop() {
        main.removeCallbacks(tick)
        thread?.quitSafely()
        thread = null
        worker = null
        busy = false
    }

    private fun start() {
        if (thread == null) {
            thread = HandlerThread("ViewfinderAids").also { it.start() }
            worker = Handler(thread!!.looper)
        }
        main.removeCallbacks(tick)
        main.post(tick)
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    private val tick: Runnable = object : Runnable {
        override fun run() {
            if (worker == null) return
            main.postDelayed(this, INTERVAL_MS)
            if (busy || !isShown) return
            val pv = preview ?: return
            when (val child = pv.getChildAt(0)) {
                is SurfaceView -> {
                    if (!child.holder.surface.isValid) return
                    busy = true
                    try {
                        PixelCopy.request(child, frame, { result ->
                            if (result == PixelCopy.SUCCESS) analyse() else busy = false
                        }, worker!!)
                    } catch (e: IllegalArgumentException) {
                        busy = false
                    }
                }
                is TextureView -> {
                    val bmp = child.getBitmap(FRAME_W, FRAME_H) ?: return
                    busy = true
                    worker?.post {
                        Canvas(frame).drawBitmap(bmp, 0f, 0f, null)
                        bmp.recycle()
                        analyse()
                    } ?: run { busy = false }
                }
            }
        }
    }

    /** On the worker: turns the copied frame into bars and a peaking mask. */
    private fun analyse() {
        frame.getPixels(pixels, 0, FRAME_W, 0, 0, FRAME_W, FRAME_H)
        val newBars = if (histogramOn) ViewfinderMath.bars(ViewfinderMath.histogram(pixels, BINS)) else null
        var newMask: Bitmap? = null
        if (peakingOn) {
            ViewfinderMath.peaking(pixels, FRAME_W, FRAME_H, PEAK_THRESHOLD, edges)
            for (i in pixels.indices) pixels[i] = if (edges[i]) PEAK_COLOR else Color.TRANSPARENT
            newMask = spareMask?.takeIf { it.isMutable }
                ?: Bitmap.createBitmap(FRAME_W, FRAME_H, Bitmap.Config.ARGB_8888)
            newMask.setPixels(pixels, 0, FRAME_W, 0, 0, FRAME_W, FRAME_H)
        }
        main.post {
            bars = newBars
            if (newMask != null) {
                spareMask = mask
                mask = newMask
            }
            busy = false
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (peakingOn) mask?.let { m ->
            // The preview's surface fills the preview view, which this view lies exactly over.
            dst.set(0, 0, width, height)
            canvas.drawBitmap(m, null, dst, maskPaint)
        }
        val b = bars ?: return
        if (!histogramOn) return
        val w = HIST_W * density
        val h = HIST_H * density
        val margin = 12 * density
        val left = if (layoutDirection == LAYOUT_DIRECTION_RTL) width - margin - w else margin
        val top = TOP_OFFSET * density
        box.set(left, top, left + w, top + h)
        canvas.drawRoundRect(box, 8 * density, 8 * density, boxPaint)
        val pad = 6 * density
        val innerW = w - 2 * pad
        val innerH = h - 2 * pad
        path.reset()
        path.moveTo(left + pad, top + pad + innerH)
        for (i in b.indices) {
            val x = left + pad + innerW * i / (b.size - 1)
            path.lineTo(x, top + pad + innerH * (1 - b[i]))
        }
        path.lineTo(left + pad + innerW, top + pad + innerH)
        path.close()
        canvas.drawPath(path, barPaint)
    }

    companion object {
        private const val FRAME_W = 270
        private const val FRAME_H = 480
        private const val BINS = 64
        private const val INTERVAL_MS = 200L
        // Sobel |gx| + |gy| on 0..255 brightness: a clear edge, not texture or noise.
        private const val PEAK_THRESHOLD = 260
        private const val PEAK_COLOR = 0xffff3b30.toInt()
        private const val HIST_W = 112
        private const val HIST_H = 52
        // Below the settings arrow and the top row of icons.
        private const val TOP_OFFSET = 64
    }
}
