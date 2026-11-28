package dev.sagron.zerotrustcamera.capture.zt

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import androidx.camera.view.PreviewView
import java.io.File
import java.util.ArrayDeque
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors

/**
 * Motion photos: while the camera is open in photo mode, the last 1.5 seconds of the viewfinder
 * are kept in memory (small frames, never written anywhere). On the shutter, those and the next
 * 1.5 seconds become a short silent MP4 that ImageSaver puts after the photo (MotionPhotoMath).
 *
 * The frames come from the preview, like the histogram's, so the clip is smaller than the photo
 * (about 360 pixels wide) and has no sound. Off by default.
 */
class MotionPhotoRecorder(private val ctx: Context) {
    /**
     * A clip being made: [video] completes with the MP4, or null when it couldn't be made.
     * [photoUs] (when the photo was taken, in the video) is set before [video] completes.
     */
    class Clip {
        val video = CompletableFuture<ByteArray?>()
        @Volatile var photoUs = 0L
            internal set
        internal val frames = ArrayList<Bitmap>()
        internal var target = 0
    }

    private val main = Handler(Looper.getMainLooper())
    private var thread: HandlerThread? = null
    private var worker: Handler? = null
    private var preview: PreviewView? = null


    // Touched on the worker thread only.
    private val ring = ArrayDeque<Bitmap>()
    private val free = ArrayDeque<Bitmap>()
    private var pending: Clip? = null
    private var frameW = 0
    private var frameH = 0

    @Volatile private var busy = false
    @Volatile var isOn = false
        private set

    fun start(previewView: PreviewView) {
        preview = previewView
        if (thread == null) {
            thread = HandlerThread("MotionPhoto").also { it.start() }
            worker = Handler(thread!!.looper)
        }
        isOn = true
        main.removeCallbacks(tick)
        main.post(tick)
    }

    fun stop() {
        isOn = false
        main.removeCallbacks(tick)
        val w = worker
        val t = thread
        worker = null
        thread = null
        busy = false
        if (w != null && t != null) {
            w.post {
                pending?.let { finishClip(it) }
                pending = null
                ring.forEach { it.recycle() }
                ring.clear()
                free.forEach { it.recycle() }
                free.clear()
                t.quitSafely()
            }
        }
    }

    /**
     * Called as the shutter is pressed: the frames so far plus the ones to come. Null when off or
     * while the previous clip is still being taken (a burst), so that photo is saved alone.
     */
    fun snap(): Clip? {
        val w = worker ?: return null
        if (!isOn) return null
        val clip = Clip()
        val posted = w.post {
            if (pending != null || ring.isEmpty()) {
                clip.video.complete(null)
                return@post
            }
            clip.photoUs = MotionPhotoMath.photoUs(ring.size, FPS)
            clip.frames.addAll(ring)
            ring.clear()
            clip.target = clip.frames.size + MotionPhotoMath.frames(FPS, AFTER_MS)
            pending = clip
        }
        if (!posted) clip.video.complete(null)
        return clip
    }

    private val tick: Runnable = object : Runnable {
        override fun run() {
            val w = worker ?: return
            main.postDelayed(this, 1000L / FPS)
            if (busy) return
            val pv = preview ?: return
            if (!pv.isShown) return
            when (val child = pv.getChildAt(0)) {
                is SurfaceView -> {
                    if (!child.holder.surface.isValid || child.width == 0) return
                    val (fw, fh) = size(child.width, child.height)
                    busy = true
                    w.post {
                        val bmp = take(fw, fh)
                        try {
                            PixelCopy.request(child, bmp, { result ->
                                if (result == PixelCopy.SUCCESS) add(bmp) else free.add(bmp)
                                busy = false
                            }, w)
                        } catch (e: IllegalArgumentException) {
                            free.add(bmp)
                            busy = false
                        }
                    }
                }
                is TextureView -> {
                    if (child.width == 0) return
                    val (fw, fh) = size(child.width, child.height)
                    val bmp = child.getBitmap(fw, fh) ?: return
                    busy = true
                    w.post {
                        add(bmp)
                        busy = false
                    }
                }
            }
        }
    }

    /** Frame size for a view of [w]×[h]: [WIDTH] wide (or tall), both even. */
    private fun size(w: Int, h: Int): Pair<Int, Int> {
        val portrait = h >= w
        val short = WIDTH
        val long = ((short.toFloat() * maxOf(w, h) / minOf(w, h)).toInt() / 16) * 16
        return if (portrait) short to long else long to short
    }

    /** On the worker: a bitmap of [w]×[h], reused when one is free. */
    private fun take(w: Int, h: Int): Bitmap {
        if (frameW != w || frameH != h) {
            free.forEach { it.recycle() }
            free.clear()
            frameW = w
            frameH = h
        }
        return free.pollFirst() ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    }

    /** On the worker. */
    private fun add(bmp: Bitmap) {
        val clip = pending
        if (clip != null) {
            clip.frames.add(bmp)
            if (clip.frames.size >= clip.target) {
                pending = null
                finishClip(clip)
            }
            return
        }
        ring.addLast(bmp)
        while (ring.size > MotionPhotoMath.frames(FPS, BEFORE_MS)) recycle(ring.removeFirst())
    }

    private fun recycle(bmp: Bitmap) {
        if (free.size < MAX_FREE && bmp.width == frameW && bmp.height == frameH && !bmp.isRecycled) {
            free.add(bmp)
        } else {
            bmp.recycle()
        }
    }

    /** Encodes [clip] off the worker, then hands its frames back for reuse. */
    private fun finishClip(clip: Clip) {
        val frames = ArrayList(clip.frames)
        clip.frames.clear()
        encoder.execute {
            var out: File? = null
            try {
                val first = frames.firstOrNull() ?: run { clip.video.complete(null); return@execute }
                out = File.createTempFile("motion", ".mp4", ctx.cacheDir)
                val enc = TimeLapseEncoder(out, first.width and 1.inv(), first.height and 1.inv(), FPS)
                try {
                    frames.forEach { enc.add(it) }
                    enc.finish()
                } catch (e: Exception) {
                    enc.abandon()
                    throw e
                }
                clip.video.complete(out.readBytes())
            } catch (e: Exception) {
                Log.w(TAG, "motion clip failed", e)
                clip.video.complete(null)
            } finally {
                out?.delete()
                val w = worker
                if (w != null) w.post { frames.forEach(::recycle) } else frames.forEach { it.recycle() }
            }
        }
    }

    companion object {
        private const val TAG = "MotionPhoto"
        // One for the app: activities come and go, the encoding thread stays.
        private val encoder = Executors.newSingleThreadExecutor()
        const val FPS = 12
        const val BEFORE_MS = 1500L
        const val AFTER_MS = 1500L
        private const val WIDTH = 360
        private const val MAX_FREE = 8
    }
}
