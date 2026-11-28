package dev.sagron.zerotrustcamera.capture.zt

import android.Manifest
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
import android.util.Log
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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
import java.io.ByteArrayOutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Long exposure: for 1 to 8 seconds every preview frame is stacked (StackMath). Blend averages
 * them, so moving water and crowds turn smooth; Light trails keeps the brightest each spot ever
 * was, so car lights and stars draw lines. Best with the phone held still or propped up. The
 * result is encoded here with no details in it; in Private mode it goes into the vault.
 */
class LongExposureActivity : ZtBaseActivity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var preview: PreviewView
    private lateinit var hint: TextView
    private lateinit var modeButton: MaterialButton
    private lateinit var lengthButton: MaterialButton
    private lateinit var button: MaterialButton
    private lateinit var bar: ProgressBar
    private lateinit var busy: ProgressBar

    private var mode = StackMath.BLEND
    private var seconds = LENGTHS[1]
    @Volatile private var collecting = false
    @Volatile private var endsAt = 0L
    @Volatile private var saving = false

    // Only touched on [worker].
    private var stack: StackMath.Stack? = null
    private var frameW = 0
    private var frameH = 0
    private var pixels: IntArray? = null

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
        // A shot cut short by leaving is dropped.
        if (collecting) {
            collecting = false
            worker.execute { stack = null }
            showIdle()
        }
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
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            visibility = View.INVISIBLE
        }
        bottom.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))
        val choices = LinearLayout(this)
        modeButton = outlined {
            mode = if (mode == StackMath.BLEND) StackMath.TRAILS else StackMath.BLEND
            showIdle()
        }
        lengthButton = outlined {
            seconds = LENGTHS[(LENGTHS.indexOf(seconds) + 1) % LENGTHS.size]
            showIdle()
        }
        choices.addView(modeButton, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginEnd = dp(8) })
        choices.addView(lengthButton, LinearLayout.LayoutParams(0, WRAP, 1f))
        bottom.addView(choices, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
        button = MaterialButton(this).apply {
            isEnabled = false
            text = getString(R.string.longexp_start)
            setOnClickListener { start() }
        }
        bottom.addView(button, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
        root.addView(bottom, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))

        busy = ProgressBar(this).apply { visibility = View.GONE }
        root.addView(busy, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
        setContentView(root)
        showIdle()
    }

    private fun outlined(onClick: () -> Unit) =
        MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            setTextColor(Color.WHITE)
            setOnClickListener { onClick() }
        }

    private fun showIdle() {
        hint.text = getString(if (mode == StackMath.BLEND) R.string.longexp_hint_blend else R.string.longexp_hint_trails)
        modeButton.text = getString(if (mode == StackMath.BLEND) R.string.longexp_blend else R.string.longexp_trails)
        lengthButton.text = getString(R.string.longexp_seconds, seconds)
        modeButton.isEnabled = !saving
        lengthButton.isEnabled = !saving
        button.isEnabled = !saving
        bar.visibility = View.INVISIBLE
        busy.visibility = if (saving) View.VISIBLE else View.GONE
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (!collecting) return
            val left = endsAt - SystemClock.elapsedRealtime()
            bar.progress = (1000 - left * 1000 / (seconds * 1000L)).toInt().coerceIn(0, 1000)
            main.postDelayed(this, 100)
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
                            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    Size(1600, 1200),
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
                Toast.makeText(this, R.string.longexp_failed, Toast.LENGTH_LONG).show()
                finish()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun start() {
        if (collecting || saving) return
        val m = mode
        worker.execute { stack = null; pendingMode = m }
        endsAt = SystemClock.elapsedRealtime() + seconds * 1000L
        collecting = true
        modeButton.isEnabled = false
        lengthButton.isEnabled = false
        button.isEnabled = false
        hint.text = getString(R.string.longexp_hold)
        bar.progress = 0
        bar.visibility = View.VISIBLE
        main.post(ticker)
    }

    // Only touched on [worker].
    private var pendingMode = StackMath.BLEND

    /** On [worker]: stacks frames until the time is up, then saves. */
    private fun onFrame(image: ImageProxy) {
        try {
            if (!collecting) return
            val frame = upright(image)
            try {
                val s = stack ?: run {
                    frameW = frame.width
                    frameH = frame.height
                    pixels = IntArray(frameW * frameH)
                    StackMath.Stack(pendingMode, frameW * frameH).also { stack = it }
                }
                if (frame.width != frameW || frame.height != frameH) return
                val px = pixels!!
                frame.getPixels(px, 0, frameW, 0, 0, frameW, frameH)
                s.add(px)
            } finally {
                frame.recycle()
            }
            if (SystemClock.elapsedRealtime() >= endsAt && collecting) {
                collecting = false
                main.post {
                    saving = true
                    main.removeCallbacks(ticker)
                    showIdle()
                }
                save()
            }
        } catch (e: Throwable) {
            // Out of memory included: the shot is dropped, the app stays up.
            Log.e(TAG, "frame", e)
            collecting = false
            stack = null
            main.post {
                main.removeCallbacks(ticker)
                showIdle()
                Toast.makeText(this, R.string.longexp_failed, Toast.LENGTH_LONG).show()
            }
        } finally {
            image.close()
        }
    }

    /** On [worker]. */
    private fun save() {
        val ctx = applicationContext
        val s = stack
        stack = null
        pixels = null
        var vault = false
        val ok = try {
            if (s == null || s.frames() < 2) throw IllegalStateException("too few frames")
            val bmp = Bitmap.createBitmap(s.result(), frameW, frameH, Bitmap.Config.ARGB_8888)
            val jpeg = ByteArrayOutputStream().use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                bmp.recycle()
                out.toByteArray()
            }
            val pub = if (CamConfig.isPrivateVaultOn(ctx) && VaultKeys.isSetUp(ctx)) VaultKeys.publicKey(ctx) else null
            try {
                if (pub != null) {
                    vault = true
                    VaultStore.savePhoto(ctx, pub, jpeg, System.currentTimeMillis(), place = VaultLocation.now(ctx))
                } else {
                    VaultTransfer.saveJpegToGallery(ctx, jpeg)
                }
            } finally {
                jpeg.fill(0)
            }
            true
        } catch (e: Throwable) {
            Log.e(TAG, "save", e)
            false
        }
        main.post {
            saving = false
            if (isDestroyed) return@post
            showIdle()
            Toast.makeText(this, when {
                !ok -> R.string.longexp_failed
                vault -> R.string.pro_saved_vault
                else -> R.string.pro_saved
            }, Toast.LENGTH_SHORT).show()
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

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val TAG = "LongExposure"
        private val worker: ExecutorService = Executors.newSingleThreadExecutor()
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val JPEG_QUALITY = 92
        private val LENGTHS = intArrayOf(1, 2, 4, 8)

        fun open(ctx: Context) {
            ctx.startActivity(Intent(ctx, LongExposureActivity::class.java))
        }
    }
}
