package dev.sagron.zerotrustcamera.capture.zt

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import dev.sagron.zerotrustcamera.capture.CamConfig
import dev.sagron.zerotrustcamera.capture.R
import dev.sagron.zerotrustcamera.capture.capturer.DEFAULT_MEDIA_STORE_CAPTURE_PATH
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Time-lapse: a frame every half second to every 5 seconds, played back at 30 frames a second,
 * so a sunset or a crowd moves 15 to 150 times faster. The frames are encoded on the phone
 * straight into a video with no place, time or phone details; in Private mode it is sealed into
 * the vault. The screen stays on while recording; leaving the screen ends and saves it.
 */
class TimeLapseActivity : ZtBaseActivity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var preview: PreviewView
    private lateinit var hint: TextView
    private lateinit var intervalButton: MaterialButton
    private lateinit var button: MaterialButton
    private lateinit var busy: ProgressBar

    private var intervalMs = TimeLapseMath.INTERVALS_MS[1]
    @Volatile private var recording = false
    @Volatile private var nextFrameAt = 0L
    private var startedAt = 0L
    private var saving = false

    // Only touched on [worker].
    private var encoder: TimeLapseEncoder? = null
    private var file: File? = null
    private var vault = false

    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) bind() else {
            Toast.makeText(this, R.string.doc_camera_needed, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            bind()
        } else {
            askCamera.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onPause() {
        // Leaving ends the time-lapse and keeps what was taken.
        if (recording) stop()
        super.onPause()
    }

    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        preview = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FIT_CENTER }
        root.addView(preview, FrameLayout.LayoutParams(MATCH, MATCH))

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
        intervalButton = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            setTextColor(Color.WHITE)
            setOnClickListener {
                intervalMs = TimeLapseMath.nextInterval(intervalMs)
                showIdle()
            }
        }
        bottom.addView(intervalButton, LinearLayout.LayoutParams(MATCH, WRAP))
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

    private fun intervalLabel(): String =
        if (intervalMs < 1000) getString(R.string.timelapse_every_half)
        else getString(R.string.timelapse_every, (intervalMs / 1000).toInt())

    private fun showIdle() {
        hint.text = getString(R.string.timelapse_hint, TimeLapseMath.speedUp(intervalMs).toInt())
        intervalButton.text = intervalLabel()
        intervalButton.isEnabled = true
        button.text = getString(R.string.timelapse_start)
        busy.visibility = View.GONE
    }

    private val clock = object : Runnable {
        override fun run() {
            if (!recording) return
            val real = (SystemClock.elapsedRealtime() - startedAt) / 1000
            val frames = real * 1000 / intervalMs
            hint.text = getString(
                R.string.timelapse_progress,
                TimeLapseMath.clock(real),
                TimeLapseMath.clock(TimeLapseMath.videoSeconds(frames)),
            )
            main.postDelayed(this, 500)
        }
    }

    // ---- camera --------------------------------------------------------------------------------

    private fun bind() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (isDestroyed) return@addListener
            try {
                val p = future.get()
                val use = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
                val analysis = ImageAnalysis.Builder()
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    Size(1920, 1080),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                                )
                            )
                            .build()
                    )
                    .build()
                analysis.setAnalyzer(worker) { image -> onFrame(image) }
                p.unbindAll()
                p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, use, analysis)
                button.isEnabled = true
            } catch (e: Exception) {
                Log.e(TAG, "bind", e)
                Toast.makeText(this, R.string.timelapse_failed, Toast.LENGTH_LONG).show()
                finish()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun start() {
        if (saving) return
        val ctx = applicationContext
        val toVault = CamConfig.isPrivateVaultOn(ctx) && VaultKeys.isSetUp(ctx)
        worker.execute {
            vault = toVault
            file = if (toVault) VaultStore.newTempFile(ctx, ".mp4")
                else File(ctx.cacheDir, "timelapse-" + System.nanoTime() + ".mp4")
            encoder = null
            nextFrameAt = 0L
        }
        recording = true
        startedAt = SystemClock.elapsedRealtime()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        intervalButton.isEnabled = false
        button.text = getString(R.string.timelapse_stop)
        main.post(clock)
    }

    /** On [worker]: a frame when one is due. */
    private fun onFrame(image: ImageProxy) {
        try {
            if (!recording) return
            // Not set up yet: a frame queued just before Start.
            val f = file ?: return
            val now = SystemClock.elapsedRealtime()
            if (now < nextFrameAt) return
            nextFrameAt = (if (nextFrameAt == 0L) now else nextFrameAt) + intervalMs
            val frame = upright(image)
            try {
                val enc = encoder ?: run {
                    val size = TimeLapseMath.encodeSize(frame.width, frame.height, 1920)
                    TimeLapseEncoder(f, size[0], size[1]).also { encoder = it }
                }
                enc.add(frame)
            } finally {
                frame.recycle()
            }
        } catch (e: Exception) {
            Log.e(TAG, "frame", e)
            encoder?.abandon()
            encoder = null
            main.post {
                if (recording) {
                    recording = false
                    endUi()
                    Toast.makeText(this, R.string.timelapse_failed, Toast.LENGTH_LONG).show()
                }
            }
        } finally {
            image.close()
        }
    }

    private fun upright(image: ImageProxy): Bitmap {
        val raw = image.toBitmap()
        val turn = image.imageInfo.rotationDegrees
        if (turn == 0) return raw
        val m = Matrix().apply { postRotate(turn.toFloat()) }
        val out = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
        if (out !== raw) raw.recycle()
        return out
    }

    private fun endUi() {
        main.removeCallbacks(clock)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        showIdle()
    }

    private fun stop() {
        recording = false
        saving = true
        endUi()
        button.isEnabled = false
        busy.visibility = View.VISIBLE
        val ctx = applicationContext
        worker.execute {
            val enc = encoder
            val f = file
            encoder = null
            file = null
            var result = R.string.timelapse_too_short
            try {
                val frames = enc?.finish() ?: 0
                if (f != null && frames >= MIN_FRAMES) {
                    if (vault) {
                        val pub = VaultKeys.publicKey(ctx) ?: throw IllegalStateException("no vault")
                        VaultStore.saveVideo(ctx, pub, f, System.currentTimeMillis(), place = VaultLocation.now(ctx))
                            ?: throw java.io.IOException("not sealed")
                        result = R.string.pro_saved_vault
                    } else {
                        MediaCleaner.cleanVideo(f)
                        saveToGallery(ctx, f)
                        result = R.string.pro_saved
                    }
                }
            } catch (e: Throwable) {
                Log.e(TAG, "save", e)
                result = R.string.timelapse_failed
            } finally {
                f?.let { if (it.exists()) VaultStore.wipe(it) }
            }
            main.post {
                saving = false
                if (isDestroyed) return@post
                showIdle()
                button.isEnabled = true
                Toast.makeText(this, result, Toast.LENGTH_SHORT).show()
            }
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
        private const val TAG = "TimeLapse"
        private val worker: ExecutorService = Executors.newSingleThreadExecutor()
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

        /** Under a second of video isn't worth keeping. */
        private const val MIN_FRAMES = TimeLapseMath.FPS

        fun open(ctx: Context) {
            ctx.startActivity(Intent(ctx, TimeLapseActivity::class.java))
        }
    }
}
