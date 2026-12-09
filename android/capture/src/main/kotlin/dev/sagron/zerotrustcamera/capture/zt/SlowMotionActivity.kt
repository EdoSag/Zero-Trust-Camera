package dev.sagron.zerotrustcamera.capture.zt

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraConstrainedHighSpeedCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.util.Range
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import dev.sagron.zerotrustcamera.capture.CamConfig
import dev.sagron.zerotrustcamera.capture.R
import dev.sagron.zerotrustcamera.capture.capturer.DEFAULT_MEDIA_STORE_CAPTURE_PATH
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Slow motion: the back camera films at 120 or 240 frames a second (the phone's high-speed
 * video mode, through Camera2), and the clip is then stretched to play at 30 frames a second,
 * 4 or 8 times slower (SlowMotionMath). No sound, no place, time or phone details; in Private
 * mode it is sealed into the vault. Leaving the screen ends and saves the clip.
 */
class SlowMotionActivity : ZtBaseActivity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var texture: TextureView
    private lateinit var hint: TextView
    private lateinit var speedButton: MaterialButton
    private lateinit var button: MaterialButton
    private lateinit var busy: ProgressBar

    private var cameraId: String? = null
    private var sensorTurn = 90
    private var modes: List<SlowMotionMath.Mode> = emptyList()
    private var modeIndex = 0

    /**
     * One opening of the camera, from the request to open it until everything it made is closed.
     * The camera objects belong to the opening that made them, so a callback that arrives after
     * the screen has let go of that opening can only touch (and close) its own camera.
     */
    private class Opening(val thread: HandlerThread, val handler: Handler) {
        /** Set on the main thread once the screen has let go of this opening. */
        @Volatile var cancelled = false

        // The rest is touched on [handler] only.
        /** The camera has answered the request to open: opened, disconnected or failed. */
        var settled = false
        /** The clean-up has run; whatever arrives after it must close itself. */
        var cleaned = false
        var device: CameraDevice? = null
        var session: CameraConstrainedHighSpeedCaptureSession? = null
        var previewSurface: Surface? = null
        var recordSurface: Surface? = null
    }

    /** The opening the screen is using now. Main thread only. */
    private var opening: Opening? = null

    // Touched on the opening's handler.
    private var recorder: MediaRecorder? = null
    private var rawFile: File? = null
    private var vault = false

    @Volatile private var recording = false
    private var startedAt = 0L
    private var saving = false
    private var ready = false

    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) openWhenReady() else {
            Toast.makeText(this, R.string.doc_camera_needed, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!findCamera()) {
            Toast.makeText(this, R.string.slowmo_unsupported, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        if (modes.isEmpty()) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            openWhenReady()
        } else {
            askCamera.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onPause() {
        // Leaving ends the clip and keeps it.
        if (recording) stop()
        closeCamera()
        super.onPause()
    }

    // ---- which camera and modes -----------------------------------------------------------------

    private fun findCamera(): Boolean {
        val manager = getSystemService(CameraManager::class.java)
        try {
            for (id in manager.cameraIdList) {
                val c = manager.getCameraCharacteristics(id)
                if (c.get(CameraCharacteristics.LENS_FACING) != CameraCharacteristics.LENS_FACING_BACK) continue
                val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: continue
                if (CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO !in caps) continue
                val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: continue
                val w = ArrayList<Int>()
                val h = ArrayList<Int>()
                val f = ArrayList<Int>()
                for (size in map.highSpeedVideoSizes) {
                    for (range in map.getHighSpeedVideoFpsRangesFor(size)) {
                        // Fixed ranges only (e.g. 240-240): those are the recording ones.
                        if (range.lower != range.upper) continue
                        w.add(size.width)
                        h.add(size.height)
                        f.add(range.upper)
                    }
                }
                val found = SlowMotionMath.choose(w.toIntArray(), h.toIntArray(), f.toIntArray())
                if (found.isEmpty()) continue
                cameraId = id
                modes = found
                // The fastest the phone films well at Full HD or less: 240 when there is one.
                modeIndex = found.indexOfLast { it.fps <= 240 }.coerceAtLeast(0)
                sensorTurn = c.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
                return true
            }
        } catch (e: Exception) {
            Log.e(TAG, "find camera", e)
        }
        return false
    }

    private val mode get() = modes[modeIndex]

    // ---- screen ---------------------------------------------------------------------------------

    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        texture = TextureView(this)
        root.addView(texture, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
        root.addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ -> fitPreview(r - l, b - t) }

        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(32), dp(8), dp(4))
            setBackgroundColor(Color.argb(0x80, 0, 0, 0))
        }
        top.addView(
            MaterialButton(this, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
                text = getString(android.R.string.cancel)
                setTextColor(Color.WHITE)
                setOnClickListener { finish() }
            }
        )
        hint = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(dp(8), 0, dp(8), 0)
        }
        top.addView(hint, LinearLayout.LayoutParams(0, WRAP, 1f))
        root.addView(top, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(24))
            setBackgroundColor(Color.argb(0x80, 0, 0, 0))
        }
        speedButton = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            setTextColor(Color.WHITE)
            setOnClickListener {
                if (recording || saving || modes.size < 2) return@setOnClickListener
                modeIndex = SlowMotionMath.next(modeIndex, modes.size)
                showIdle()
                closeCamera()
                // Let the old session close before the camera opens again.
                main.postDelayed({ if (!isFinishing && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) openWhenReady() }, REOPEN_MS)
            }
        }
        bottom.addView(speedButton, LinearLayout.LayoutParams(MATCH, WRAP))
        button = MaterialButton(this).apply {
            isEnabled = false
            setOnClickListener { if (recording) stop() else start() }
        }
        bottom.addView(button, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
        root.addView(bottom, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))

        busy = ProgressBar(this).apply { visibility = View.GONE }
        root.addView(busy, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
        setContentView(root)
        showIdle()
    }

    /** The preview at the clip's shape (upright), as big as fits, so nothing is stretched. */
    private fun fitPreview(w: Int, h: Int) {
        if (w == 0 || h == 0 || modes.isEmpty()) return
        val long = maxOf(mode.width, mode.height).toFloat()
        val short = minOf(mode.width, mode.height).toFloat()
        var vw = w
        var vh = (w * long / short).toInt()
        if (vh > h) {
            vh = h
            vw = (h * short / long).toInt()
        }
        val lp = texture.layoutParams as FrameLayout.LayoutParams
        if (lp.width != vw || lp.height != vh) {
            lp.width = vw
            lp.height = vh
            texture.post { texture.layoutParams = lp }
        }
    }

    private fun showIdle() {
        val m = mode
        hint.text = getString(R.string.slowmo_hint, m.slowdown())
        speedButton.text = getString(R.string.slowmo_speed, m.fps, m.slowdown())
        speedButton.isEnabled = modes.size > 1
        button.text = getString(R.string.slowmo_start)
        busy.visibility = View.GONE
        (texture.parent as? View)?.let { fitPreview(it.width, it.height) }
    }

    private val clock = object : Runnable {
        override fun run() {
            if (!recording) return
            val real = (SystemClock.elapsedRealtime() - startedAt) / 1000
            hint.text = getString(
                R.string.slowmo_progress,
                TimeLapseMath.clock(real),
                TimeLapseMath.clock(real * mode.slowdown()),
            )
            if (real >= MAX_SECONDS) stop() else main.postDelayed(this, 500)
        }
    }

    // ---- camera ---------------------------------------------------------------------------------

    private fun openWhenReady() {
        if (opening != null || isFinishing) return
        if (texture.isAvailable) openCamera() else texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) = openCamera()
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture) = true
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
    }

    @SuppressLint("MissingPermission")
    private fun openCamera() {
        if (opening != null) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        val t = HandlerThread("SlowMotion").also { it.start() }
        val h = Handler(t.looper)
        val o = Opening(t, h)
        opening = o
        val m = mode
        try {
            getSystemService(CameraManager::class.java).openCamera(cameraId!!, object : CameraDevice.StateCallback() {
                override fun onOpened(d: CameraDevice) {
                    o.settled = true
                    if (o.cancelled) {
                        // The screen closed (or changed speed) while the camera was still opening:
                        // nobody else will close this camera.
                        d.close()
                        if (o.cleaned) o.thread.quitSafely()
                        return
                    }
                    o.device = d
                    startSession(o, d, m)
                }

                override fun onDisconnected(d: CameraDevice) {
                    o.settled = true
                    d.close()
                    if (o.device === d) o.device = null
                    if (o.cleaned) o.thread.quitSafely()
                }

                override fun onError(d: CameraDevice, error: Int) {
                    Log.e(TAG, "camera error $error")
                    o.settled = true
                    d.close()
                    if (o.device === d) o.device = null
                    if (o.cleaned) o.thread.quitSafely()
                    main.post { failed(o) }
                }
            }, h)
        } catch (e: Exception) {
            Log.e(TAG, "open", e)
            // No callback will come for this opening.
            h.post { o.settled = true }
            failed(o)
        }
    }

    /** On the camera thread: the preview and a recording surface sized for [m]. */
    private fun startSession(o: Opening, d: CameraDevice, m: SlowMotionMath.Mode) {
        val h = o.handler
        try {
            val st = texture.surfaceTexture ?: throw IllegalStateException("no preview")
            st.setDefaultBufferSize(m.width, m.height)
            val preview = Surface(st)
            o.previewSurface = preview
            // One recording surface for the whole session: each clip's MediaRecorder draws from it.
            val rec = MediaCodec.createPersistentInputSurface()
            o.recordSurface = rec
            // A throwaway recorder sizes the surface's buffers before the session sees it.
            val dummy = File(cacheDir, "slowmo-size.mp4")
            newRecorder(dummy, m, rec).apply {
                prepare()
                release()
            }
            dummy.delete()
            val config = SessionConfiguration(
                SessionConfiguration.SESSION_HIGH_SPEED,
                listOf(OutputConfiguration(preview), OutputConfiguration(rec)),
                java.util.concurrent.Executor { r -> h.post(r) },
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(s: CameraCaptureSession) {
                        val hs = s as CameraConstrainedHighSpeedCaptureSession
                        if (o.cancelled) {
                            // The clean-up is next in line, or has already run.
                            try { hs.close() } catch (_: Exception) {}
                            return
                        }
                        o.session = hs
                        try {
                            burst(o, hs, d, m, recording = false)
                            main.post {
                                if (opening !== o) return@post
                                ready = true
                                if (!saving) button.isEnabled = true
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "preview", e)
                            main.post { failed(o) }
                        }
                    }

                    override fun onConfigureFailed(s: CameraCaptureSession) {
                        Log.e(TAG, "session not configured for $m")
                        main.post { failed(o) }
                    }
                },
            )
            d.createCaptureSession(config)
        } catch (e: Exception) {
            Log.e(TAG, "session", e)
            main.post { failed(o) }
        }
    }

    /** The repeating burst: the preview alone, or the preview and the recording. */
    private fun burst(o: Opening, s: CameraConstrainedHighSpeedCaptureSession, d: CameraDevice, m: SlowMotionMath.Mode, recording: Boolean) {
        val b = d.createCaptureRequest(if (recording) CameraDevice.TEMPLATE_RECORD else CameraDevice.TEMPLATE_PREVIEW)
        b.addTarget(o.previewSurface!!)
        if (recording) b.addTarget(o.recordSurface!!)
        b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(m.fps, m.fps))
        s.setRepeatingBurst(s.createHighSpeedRequestList(b.build()), null, o.handler)
    }

    private fun newRecorder(out: File, m: SlowMotionMath.Mode, surface: Surface): MediaRecorder =
        (if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) MediaRecorder(this)
        else @Suppress("DEPRECATION") MediaRecorder()).apply {
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setOutputFile(out)
            setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            setVideoSize(m.width, m.height)
            setVideoFrameRate(m.fps)
            setVideoEncodingBitRate(SlowMotionMath.bitRate(m))
            setOrientationHint(sensorTurn)
            setInputSurface(surface)
        }

    /**
     * Lets go of the current opening. Its camera objects are read and closed on its own thread,
     * after whatever that thread was already doing, so an open or a session that was still on
     * its way is closed too instead of being missed.
     */
    private fun closeCamera() {
        ready = false
        if (::button.isInitialized) button.isEnabled = false
        val o = opening ?: return
        opening = null
        o.cancelled = true
        o.handler.post {
            try { o.session?.close() } catch (_: Exception) {}
            try { o.device?.close() } catch (_: Exception) {}
            o.previewSurface?.release()
            o.recordSurface?.release()
            o.session = null
            o.device = null
            o.previewSurface = null
            o.recordSurface = null
            o.cleaned = true
            // While the camera is still opening, the thread stays so its answer can arrive and
            // close that camera; the answer then ends the thread.
            if (o.settled) o.thread.quitSafely()
        }
    }

    /** Something went wrong in [o]. Ignored when the screen has already let go of it. */
    private fun failed(o: Opening) {
        if (opening !== o || isFinishing) return
        Toast.makeText(this, R.string.slowmo_failed, Toast.LENGTH_LONG).show()
        finish()
    }

    // ---- recording ------------------------------------------------------------------------------

    private fun start() {
        if (saving || recording || !ready) return
        val o = opening ?: return
        val h = o.handler
        val ctx = applicationContext
        val toVault = CamConfig.isPrivateVaultOn(ctx) && VaultKeys.isSetUp(ctx)
        val m = mode
        recording = true
        startedAt = SystemClock.elapsedRealtime()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        speedButton.isEnabled = false
        button.text = getString(R.string.slowmo_stop)
        main.post(clock)
        h.post {
            try {
                val s = o.session ?: throw IllegalStateException("no session")
                val d = o.device ?: throw IllegalStateException("no camera")
                vault = toVault
                val f = if (toVault) VaultStore.newTempFile(ctx, ".mp4")
                    else File(ctx.cacheDir, "slowmo-" + System.nanoTime() + ".mp4")
                rawFile = f
                val r = newRecorder(f, m, o.recordSurface!!)
                r.prepare()
                recorder = r
                burst(o, s, d, m, recording = true)
                r.start()
            } catch (e: Exception) {
                Log.e(TAG, "start", e)
                recorder?.release()
                recorder = null
                rawFile?.let { VaultStore.wipe(it) }
                rawFile = null
                main.post {
                    if (recording) {
                        recording = false
                        endUi()
                        Toast.makeText(this, R.string.slowmo_failed, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun endUi() {
        main.removeCallbacks(clock)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        showIdle()
    }

    private fun stop() {
        if (!recording) return
        recording = false
        saving = true
        endUi()
        button.isEnabled = false
        speedButton.isEnabled = false
        busy.visibility = View.VISIBLE
        val ctx = applicationContext
        val m = mode
        val o = opening
        val done = Runnable {
            val r = recorder
            val f = rawFile
            val toVault = vault
            recorder = null
            rawFile = null
            var ok = false
            try {
                r?.stop()
                ok = r != null
            } catch (e: RuntimeException) {
                // Stopped before a single frame was written.
                Log.w(TAG, "too short", e)
            } finally {
                r?.release()
            }
            val s = o?.session
            val d = o?.device
            if (o != null && !o.cancelled && s != null && d != null) {
                try { burst(o, s, d, m, recording = false) } catch (e: Exception) { Log.w(TAG, "preview", e) }
            }
            worker.execute { save(ctx, f, ok, toVault, m) }
        }
        if (o == null || !o.handler.post(done)) done.run()
    }

    /** On [worker]: stretches the clip and keeps it. */
    private fun save(ctx: Context, raw: File?, ok: Boolean, toVault: Boolean, m: SlowMotionMath.Mode) {
        var result = R.string.slowmo_too_short
        val slow = if (toVault) VaultStore.newTempFile(ctx, ".mp4") else File(ctx.cacheDir, "slowmo-" + System.nanoTime() + "-s.mp4")
        try {
            if (raw != null && ok && raw.length() > 0 && stretch(raw, slow, m.fps)) {
                if (toVault) {
                    val pub = VaultKeys.publicKey(ctx) ?: throw IllegalStateException("no vault")
                    VaultStore.saveVideo(ctx, pub, slow, System.currentTimeMillis(), place = VaultLocation.now(ctx))
                        ?: throw java.io.IOException("not sealed")
                    result = R.string.pro_saved_vault
                } else {
                    MediaCleaner.cleanVideo(slow)
                    saveToGallery(ctx, slow)
                    result = R.string.pro_saved
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "save", e)
            result = R.string.slowmo_failed
        } finally {
            raw?.let { if (it.exists()) VaultStore.wipe(it) }
            if (slow.exists()) VaultStore.wipe(slow)
        }
        main.post {
            saving = false
            if (isDestroyed) return@post
            showIdle()
            button.isEnabled = ready
            Toast.makeText(this, result, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Copies the video track of [raw] into [out] with its timestamps spread out, so it plays at
     * 30 frames a second. Nothing is re-encoded. False when there was no video in it.
     */
    private fun stretch(raw: File, out: File, fps: Int): Boolean {
        val ex = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            ex.setDataSource(raw.path)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                    track = i
                    format = f
                    break
                }
            }
            if (track < 0 || format == null) return false
            ex.selectTrack(track)
            val mx = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mx
            if (format.containsKey(MediaFormat.KEY_ROTATION)) {
                mx.setOrientationHint(format.getInteger(MediaFormat.KEY_ROTATION))
            } else {
                mx.setOrientationHint(sensorTurn)
            }
            // The stretched track plays at 30 frames a second.
            format.setInteger(MediaFormat.KEY_FRAME_RATE, SlowMotionMath.PLAYBACK_FPS)
            val outTrack = mx.addTrack(format)
            mx.start()
            val size = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0
            val buf = ByteBuffer.allocate(maxOf(size, 4 * 1024 * 1024))
            val info = MediaCodec.BufferInfo()
            var first = -1L
            var samples = 0
            while (true) {
                info.size = ex.readSampleData(buf, 0)
                if (info.size < 0) break
                val t = ex.sampleTime
                if (first < 0) first = t
                info.offset = 0
                info.presentationTimeUs = SlowMotionMath.stretch(t, first, fps)
                info.flags = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                mx.writeSampleData(outTrack, buf, info)
                samples++
                ex.advance()
            }
            mx.stop()
            return samples >= MIN_SAMPLES
        } finally {
            try { muxer?.release() } catch (_: Exception) {}
            ex.release()
        }
    }

    private fun saveToGallery(ctx: Context, f: File) {
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "ZT_" + VaultTransfer.randomName() + ".mp4")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, DEFAULT_MEDIA_STORE_CAPTURE_PATH)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(CamConfig.videoCollectionUri, cv) ?: throw java.io.IOException("no gallery row")
        try {
            resolver.openOutputStream(uri, "w")!!.use { out -> f.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val TAG = "SlowMotion"
        private val worker: ExecutorService = Executors.newSingleThreadExecutor()
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

        /** A clip of a minute filmed is already 4 to 8 minutes long. */
        private const val MAX_SECONDS = 60L
        private const val REOPEN_MS = 300L

        /** Under a quarter of a second filmed isn't worth keeping. */
        private const val MIN_SAMPLES = 30

        fun open(ctx: Context) {
            ctx.startActivity(Intent(ctx, SlowMotionActivity::class.java))
        }
    }
}
