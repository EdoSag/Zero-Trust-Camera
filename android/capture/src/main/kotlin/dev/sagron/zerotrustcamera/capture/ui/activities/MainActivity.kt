package dev.sagron.zerotrustcamera.capture.ui.activities

import android.Manifest
import android.animation.Animator
import android.annotation.SuppressLint
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Point
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.util.Log
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.ScaleGestureDetector
import android.view.ScaleGestureDetector.OnScaleGestureListener
import android.view.Surface
import android.view.SurfaceView
import android.view.View
import android.view.View.OnTouchListener
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.Animation
import android.view.animation.LinearInterpolator
import android.view.animation.RotateAnimation
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import dev.sagron.zerotrustcamera.capture.zt.ScanHistory
import dev.sagron.zerotrustcamera.capture.zt.ScanSheet
import dev.sagron.zerotrustcamera.capture.zt.PrivateVaultSetup
import dev.sagron.zerotrustcamera.capture.zt.ZtApp
import dev.sagron.zerotrustcamera.capture.zt.ZtBaseActivity
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.MeteringPointFactory
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.view.PreviewView
import androidx.camera.view.PreviewView.StreamState
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.marginTop
import androidx.core.view.updateLayoutParams
import androidx.core.view.updateMargins
import dev.sagron.zerotrustcamera.capture.App
import dev.sagron.zerotrustcamera.capture.CamConfig
import dev.sagron.zerotrustcamera.capture.CameraMode
import dev.sagron.zerotrustcamera.capture.CapturedItem
import dev.sagron.zerotrustcamera.capture.CapturedItems
import dev.sagron.zerotrustcamera.capture.ITEM_TYPE_IMAGE
import dev.sagron.zerotrustcamera.capture.ITEM_TYPE_VIDEO
import dev.sagron.zerotrustcamera.capture.R
import dev.sagron.zerotrustcamera.capture.capturer.ImageCapturer
import dev.sagron.zerotrustcamera.capture.capturer.VideoCapturer
import dev.sagron.zerotrustcamera.capture.capturer.getVideoThumbnail
import dev.sagron.zerotrustcamera.capture.shareCapturedItem
import dev.sagron.zerotrustcamera.capture.databinding.ActivityMainBinding
import dev.sagron.zerotrustcamera.capture.ktx.SystemSettingsObserver
import dev.sagron.zerotrustcamera.capture.ktx.applyPreviewRatio
import dev.sagron.zerotrustcamera.capture.notifier.SensorOrientationChangeNotifier
import dev.sagron.zerotrustcamera.capture.ui.BottomTabLayout
import dev.sagron.zerotrustcamera.capture.ui.CountDownTimerUI
import dev.sagron.zerotrustcamera.capture.ui.CustomGrid
import dev.sagron.zerotrustcamera.capture.ui.QROverlay
import dev.sagron.zerotrustcamera.capture.ui.QRToggle
import dev.sagron.zerotrustcamera.capture.ui.SettingsDialog
import dev.sagron.zerotrustcamera.capture.ui.seekbar.ExposureBar
import dev.sagron.zerotrustcamera.capture.ui.seekbar.ZoomBar
import dev.sagron.zerotrustcamera.capture.ui.showIgnoringShortEdgeMode
import dev.sagron.zerotrustcamera.capture.util.CameraControl
import dev.sagron.zerotrustcamera.capture.util.ImageResizer
import dev.sagron.zerotrustcamera.capture.util.executeIfAlive
import dev.sagron.zerotrustcamera.capture.util.resolveActivity
import dev.sagron.zerotrustcamera.capture.util.setBlurBitmapCompat
import com.google.android.material.color.DynamicColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import com.google.zxing.BarcodeFormat
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import androidx.core.graphics.scale
import androidx.core.view.isVisible
import androidx.core.graphics.createBitmap

open class MainActivity : ZtBaseActivity(),
    OnTouchListener,
    OnScaleGestureListener,
    GestureDetector.OnGestureListener,
    GestureDetector.OnDoubleTapListener,
    SensorOrientationChangeNotifier.Listener {

    private val application: App
        get() = applicationContext as App

    private lateinit var binding: ActivityMainBinding

    private val cameraPermission = arrayOf(Manifest.permission.CAMERA)

    lateinit var previewView: PreviewView
    lateinit var previewContainer: ConstraintLayout
    lateinit var bottomOverlay: View

    // Hold a reference to the manual permission dialog to avoid re-creating it if it
    // is already visible and to dismiss it if the permission gets granted.
    private var cameraPermissionDialog: AlertDialog? = null
    private var audioPermissionDialog: AlertDialog? = null

    @Volatile
    var lastFrame: Bitmap? = null
        private set

    @Volatile
    private var frameCopyPending = false

    // When the copy waiting in [lastFrame] was taken, or 0 when there is none waiting.
    @Volatile
    private var framePrefetchedAt = 0L

    private var frameCopyThread: HandlerThread? = null

    private var loggedMissingSurfaceView = false

    // Whether the transition still is standing in for the preview.
    private var transitionShown = false

    private lateinit var mainFrame: View
    lateinit var rootView: View

    lateinit var qrScanToggles: View
    private lateinit var moreOptionsToggle: View

    lateinit var qrToggle: QRToggle
    lateinit var dmToggle: QRToggle
    lateinit var cBToggle: QRToggle
    lateinit var azToggle: QRToggle

    lateinit var imageCapturer: ImageCapturer
    lateinit var videoCapturer: VideoCapturer

    lateinit var flipCameraCircle: View
    lateinit var cancelButtonView: ImageView
    lateinit var tabLayout: BottomTabLayout
    lateinit var thirdCircle: ImageView
    lateinit var captureButton: ImageButton

    private lateinit var scaleGestureDetector: ScaleGestureDetector
    lateinit var timerView: TextView
    lateinit var thirdOption: View
    lateinit var imagePreview: ShapeableImageView
    lateinit var previewLoader: ProgressBar
    private var isZooming = false

    lateinit var zoomBar: ZoomBar
    lateinit var zoomBarPanel: LinearLayout

    lateinit var exposureBar: ExposureBar
    lateinit var exposureBarPanel: LinearLayout

    lateinit var qrOverlay: QROverlay

    lateinit var threeButtons: LinearLayout

    lateinit var settingsIcon: ImageView
    private lateinit var gearButton: View

    fun setSettingsIconVisibility(visibility: Int) {
        settingsIcon.visibility = visibility
        refreshGear()
    }

    /** The gear follows the arrow, except in QR mode, which has no settings panel. */
    fun refreshGear() {
        if (!::gearButton.isInitialized) return
        gearButton.visibility = if (camConfig.isQRMode) View.GONE else settingsIcon.visibility
    }

    fun setSettingsIconEnabled(enabled: Boolean) {
        settingsIcon.isEnabled = enabled
        if (::gearButton.isInitialized) gearButton.isEnabled = enabled
    }

    private lateinit var exposurePlusIcon: ImageView
    private lateinit var exposureNegIcon: ImageView

    private lateinit var zoomInIcon: ImageView
    private lateinit var zoomOutIcon: ImageView

    lateinit var flipCamIcon: ImageView

    lateinit var mainOverlay: ImageView

    lateinit var settingsDialog: SettingsDialog
    lateinit var previewGrid: CustomGrid

    private var wasSwiping = false

    lateinit var cdTimer: CountDownTimerUI
    var timerDuration = 0

    lateinit var cbText: TextView
    lateinit var cbCross: ImageView

    lateinit var gCircleFrame: FrameLayout

    private lateinit var gAngleTextView: TextView
    private lateinit var gCircle: LinearLayout

    private lateinit var gLineX: View
    private lateinit var gLineZ: View

    private lateinit var gLeftDash: View
    private lateinit var gRightDash: View

    lateinit var muteToggle: ShapeableImageView

    private var bottomNavigationBarPadding: Int = 0

    private var shouldGyroVibrate = true
    private var hasGyroVibrated = false

    private val gyroVibRunnable = Runnable {
        vibrateDevice()
        hasGyroVibrated = true
    }

    val thumbnailLoaderExecutor = Executors.newSingleThreadExecutor()

    private val runnable = Runnable {
        val factory: MeteringPointFactory = SurfaceOrientedMeteringPointFactory(
            previewView.width.toFloat(), previewView.height.toFloat()
        )

        val autoFocusPoint = factory.createPoint(
            previewView.width / 2.0f,
            previewView.height / 2.0f, QROverlay.RATIO
        )

        camConfig.camera?.cameraControl?.startFocusAndMetering(
            FocusMeteringAction.Builder(autoFocusPoint).disableAutoCancel().build()
        )

        startFocusTimer()
    }

    private val handler = Handler(Looper.getMainLooper())

    private lateinit var snackBar: Snackbar

    private lateinit var focusRing: ImageView

    private val focusRingHandler: Handler = Handler(Looper.getMainLooper())
    private val focusRingCallback: Runnable = Runnable {
        focusRing.visibility = View.INVISIBLE
    }

    lateinit var micOffIcon: ImageView

    private var shouldRestartRecording = false

    fun startFocusTimer() {
        handler.postDelayed(runnable, autoCenterFocusDuration)
    }

    fun cancelFocusTimer() {
        handler.removeCallbacks(runnable)
    }

    private val restartRecordingWithAudioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            shouldRestartRecording = true
            camConfig.startCamera(true)
            return@registerForActivityResult
        }
        showAudioPermissionDeniedDialog {
            videoCapturer.startRecording()
        }
    }

    // Used to request permission from the user
    private val requestPermissionLauncher = registerForActivityResult(
        RequestMultiplePermissions()
    ) { permissions: Map<String, Boolean> ->
        if (permissions.containsKey(Manifest.permission.RECORD_AUDIO)) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED
            ) {
                Log.i(TAG, "Permission granted for recording audio.")
            } else {
                Log.i(TAG, "Permission denied for recording audio.")
                showAudioPermissionDeniedDialog()
            }
        }
        if (permissions.containsKey(Manifest.permission.CAMERA)) {
            if (ActivityCompat.checkSelfPermission(
                    this,
                    Manifest.permission.CAMERA
                ) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                Log.i(TAG, "Permission granted for camera.")
            } else {
                Log.i(TAG, "Permission denied for camera.")
            }
        }
    }

    // Used to request permission from the user
    var dirPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult())
    { result ->

        val data: Uri? = result.data?.data

        if (data?.encodedPath != null) {
            val file = File(data.encodedPath!!)
            if (file.exists()) {
                showMessage(getString(R.string.file_already_exists, file.absolutePath))
            } else {
                showMessage(getString(R.string.file_does_not_exist, data.encodedPath))
            }
        }

        Log.i(TAG, "Selected location: ${data?.encodedPath!!}")
    }

    private fun showAudioPermissionDeniedDialog(onDisableAudio: () -> Unit = {}) {
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.audio_permission_dialog_title)
            .setMessage(R.string.audio_permission_dialog_message)

        // Open the settings menu for the current app
        builder.setPositiveButton(R.string.settings) { _: DialogInterface?, _: Int ->
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            val uri = Uri.fromParts(
                "package",
                packageName, null
            )
            intent.data = uri
            startActivity(intent)
        }
        builder.setNegativeButton(R.string.cancel, null)

        builder.setNeutralButton(R.string.disable_audio) { _: DialogInterface?, _: Int ->
            camConfig.includeAudio = false
            onDisableAudio()
        }

        audioPermissionDialog = builder.showIgnoringShortEdgeMode()
    }

    // The blurred still that stands in for the preview whenever the camera is not streaming.
    private fun showPreviewTransition() {
        transitionShown = true
        previewGrid.visibility = View.INVISIBLE

        val lastFrame = lastFrame
        if (lastFrame == null || this is CaptureActivity) return

        // The still is of the camera being left behind, and the box under it takes the new camera's
        // aspect ratio partway through the switch. Cropping keeps it covering that box; the layout's
        // fitStart, which is there for the captured photo CaptureActivity shows in this same view,
        // would leave a bar down the side of the preview until the new camera streams.
        mainOverlay.scaleType = ImageView.ScaleType.CENTER_CROP
        setBlurBitmapCompat(mainOverlay, lastFrame)
        setSettingsIconVisibility(View.INVISIBLE)
        setSettingsIconEnabled(false)
        mainOverlay.visibility = View.VISIBLE
    }

    private fun hidePreviewTransition() {
        transitionShown = false
        mainOverlay.visibility = View.INVISIBLE

        if (camConfig.isQRMode) {
            return
        }

        previewGrid.visibility = View.VISIBLE
        if (!settingsDialog.isShowing) {
            setSettingsIconVisibility(View.VISIBLE)
        }

        setSettingsIconEnabled(true)
    }

    fun updateLastFrame() {
        if (hasFreshPrefetch()) {
            framePrefetchedAt = 0
            return
        }
        lastFrame = previewView.bitmap
    }

    // Starts a copy of the preview for [updateLastFrame] to pick up. previewView.bitmap blocks the
    // caller on a GPU readback for about a tenth of a second, and startCamera() reads it at the
    // point where it can least afford to block; the same pixels copied asynchronously cost the main
    // thread nothing, as long as the copy is started early enough.
    fun prefetchLastFrame() {
        if (frameCopyPending || hasFreshPrefetch()) return
        if (previewView.width == 0 || previewView.height == 0) return

        val surfaceView = previewView.getChildAt(0) as? SurfaceView ?: run {
            // PreviewView falls back to a TextureView on hardware that cannot take a SurfaceView,
            // and then there is no surface here to copy the preview out of.
            if (!loggedMissingSurfaceView) {
                loggedMissingSurfaceView = true
                Log.i(TAG, "Preview is not backed by a SurfaceView; no frame to prefetch")
            }
            return
        }
        if (!surfaceView.holder.surface.isValid) return

        frameCopyPending = true
        // Copying the surface rather than the window is what leaves the grid, the level and the
        // focus ring out of it, the way previewView.bitmap does -- and the window holds nothing but
        // a hole where the preview is, since the camera draws into a layer of its own.
        copyPreviewInto(
            createBitmap(previewView.width, previewView.height),
            surfaceView,
            Handler(frameCopyLooper()),
            FRAME_COPY_RETRIES,
        )
    }

    // [handler] is deliberately not the main thread's: the copy itself takes about 40ms, but the
    // switch it is meant for blocks the main thread, so a callback queued there would only arrive
    // once the switch it was supposed to spare had already paid for a frame of its own.
    private fun copyPreviewInto(
        copy: Bitmap,
        surfaceView: SurfaceView,
        handler: Handler,
        retries: Int,
    ) {
        try {
            PixelCopy.request(surfaceView, copy, { result ->
                when {
                    result == PixelCopy.SUCCESS -> {
                        lastFrame = copy
                        framePrefetchedAt = SystemClock.uptimeMillis()
                        frameCopyPending = false
                    }
                    // The surface only holds its last buffer until the camera takes the slot back,
                    // so a copy started in the gap between two preview frames comes back empty.
                    retries > 0 -> {
                        handler.postDelayed(
                            { copyPreviewInto(copy, surfaceView, handler, retries - 1) },
                            FRAME_COPY_RETRY_DELAY_MS,
                        )
                    }
                    else -> {
                        frameCopyPending = false
                    }
                }
            }, handler)
        } catch (_: IllegalArgumentException) {
            // A surface that has gone throws here rather than reporting a failure, and the switch
            // this copy is for is what takes it away -- from the main thread, with nothing to keep
            // that from landing between a validity check and this call.
            frameCopyPending = false
        }
    }

    private fun frameCopyLooper(): Looper {
        frameCopyThread?.let { return it.looper }
        return HandlerThread("frame-copy").apply { start(); frameCopyThread = this }.looper
    }

    // Not from the strip's own touch listener: a tab view takes the DOWN, so the strip is only
    // handed a gesture once the scroll view has taken it back off the tab -- by which point a
    // switch started by a plain tap has already happened. The freshness window keeps a touch that
    // switches nothing from costing more than one copy every couple of seconds.
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            prefetchLastFrame()
        }
        // ZT Camera: a burst ends when the finger lifts, which the shutter itself may not hear:
        // it is disabled while each photo is taken, and a disabled view gets no touches.
        if (burstHeld && (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL)) {
            endBurst()
        }
        return super.dispatchTouchEvent(ev)
    }

    // A copy taken for a switch that never happened shows a scene the camera has since moved on
    // from, which is worse behind the transition than paying for a fresh one.
    private fun hasFreshPrefetch(): Boolean = framePrefetchedAt != 0L &&
            SystemClock.uptimeMillis() - framePrefetchedAt < PREFETCH_FRESHNESS_MS

    private fun animateFocusRing(x: Float, y: Float) {

        // Move the focus ring so that its center is at the tap location (x, y)
        val width = focusRing.width.toFloat()
        focusRing.updateLayoutParams<ConstraintLayout.LayoutParams> {
            updateMargins(
                left = (x - width / 2).roundToInt(),
                top = (y - width / 2).roundToInt()
            )
        }

        // Show focus ring
        focusRing.visibility = View.VISIBLE
        focusRing.alpha = 1f

        if (areSystemAnimationsEnabled()) {
            // Animate the focus ring to disappear
            focusRing.animate()
                .setStartDelay(500)
                .setDuration(300)
                .alpha(0f)
                .setListener(object : Animator.AnimatorListener {

                    var isCancelled = false

                    override fun onAnimationStart(animation: Animator) {}

                    override fun onAnimationEnd(animator: Animator) {

                        if (!isCancelled) {
                            focusRing.visibility = View.INVISIBLE
                        }

                        isCancelled = false
                    }

                    override fun onAnimationCancel(animation: Animator) {
                        isCancelled = true
                    }

                    override fun onAnimationRepeat(animation: Animator) {}
                }).start()
        } else {
            focusRingHandler.removeCallbacks(focusRingCallback)
            focusRingHandler.postDelayed(focusRingCallback, 800)
        }
    }

    private fun areSystemAnimationsEnabled(): Boolean {

        val duration: Float = Settings.Global.getFloat(
            contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        )

        val transition: Float = Settings.Global.getFloat(
            contentResolver,
            Settings.Global.TRANSITION_ANIMATION_SCALE, 1f
        )

        return duration != 0f && transition != 0f
    }

    // ZT Camera: true when new captures are sealed into the Private vault
    private val savesToVault: Boolean
        get() = camConfig.vaultKeyForCapture() != null

    private fun openGallery() {
        check(this !is CaptureActivity)

        if (savesToVault) {
            if (this is SecureActivity) {
                // The vault opens only with the phone unlocked
                showMessage(R.string.vault_unlock_phone_first)
            } else {
                ZtApp.openVault(this)
            }
            return
        }

        Intent(this, InAppGallery::class.java).let {
            if (this is SecureMainActivity) {
                it.putExtra(InAppGallery.INTENT_KEY_SECURE_MODE, true)

                val list = capturedItems
                if (list.isEmpty()) {
                    showMessage(R.string.no_image)
                    return
                }
                it.putParcelableArrayListExtra(InAppGallery.INTENT_KEY_LIST_OF_SECURE_MODE_CAPTURED_ITEMS, list)
            } else {
                it.putExtra(InAppGallery.INTENT_KEY_VIDEO_ONLY_MODE, requiresVideoModeOnly)
            }

            if (isThumbnailLoaded) { // indicates that last captured item is accessible
                it.putExtra(InAppGallery.INTENT_KEY_LAST_CAPTURED_ITEM, camConfig.lastCapturedItem)
            }

            startActivity(it)
        }

    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun checkPermissions() {
        Log.i(TAG, "Checking camera status...")

        // Check if the app has access to the user's camera
        when {
            hasCameraPermission() -> {

                // If the user has manually granted the permission, dismiss the dialog.
                if (cameraPermissionDialog != null && cameraPermissionDialog!!.isShowing) cameraPermissionDialog!!.cancel()
                Log.i(TAG, "Permission granted.")

                // Setup the camera since the permission is available
                camConfig.initializeCamera()
            }
            shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) -> {

                Log.i(TAG, "The user has default denied camera permission.")

                // Don't build and show a new dialog if it's already visible
                if (cameraPermissionDialog != null && cameraPermissionDialog!!.isShowing) return
                val builder = MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.camera_permission_dialog_title)
                    .setMessage(R.string.camera_permission_dialog_message)
                val positiveClicked = AtomicBoolean(false)

                // Open the settings menu for the current app
                builder.setPositiveButton(R.string.settings) { _: DialogInterface?, _: Int ->
                    positiveClicked.set(true)
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    val uri = Uri.fromParts(
                        "package",
                        packageName, null
                    )
                    intent.data = uri
                    startActivity(intent)
                }
                builder.setNegativeButton(R.string.cancel, null)
                builder.setOnDismissListener {

                    // The dialog could have either been dismissed by clicking on the
                    // background or by clicking the cancel button. So in those cases,
                    // the app should exit as the app depends on the camera permission.
                    if (!positiveClicked.get()) {
                        finish()
                    }
                }
                cameraPermissionDialog = builder.showIgnoringShortEdgeMode()
            }

            // Request for the permission (Android will actually popup the permission
            // dialog in this case)
            else -> {
                Log.i(TAG, "Requesting permission from user...")

                requestPermissionLauncher.launch(cameraPermission)
            }
        }

        audioPermissionDialog?.let { dialog ->
            if (ContextCompat.checkSelfPermission(
                    this, Manifest.permission.RECORD_AUDIO
                ) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                if (dialog.isShowing) {
                    dialog.dismiss()
                }
            }
        }
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        // there are no camera controls in qr mode
        if (camConfig.isQRMode) {
            return super.onKeyUp(keyCode, event)
        }

        when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_CAMERA -> {
                // performClick() ignores both, so check them: a key may only do what a tap could
                if (captureButton.isShown && captureButton.isEnabled) {
                    captureButton.performClick()
                }
            }
            KeyEvent.KEYCODE_FOCUS -> {
                // cancel any manual focus
                // CameraX will start the continuous autofocus (if supported) automatically
                previewView.controller?.cameraControl?.cancelFocusAndMetering()
            }
            KeyEvent.KEYCODE_ZOOM_IN -> {
                cameraControl.zoomIn()
            }
            KeyEvent.KEYCODE_ZOOM_OUT -> {
                cameraControl.zoomOut()
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            // Pretend as if the event was handled by the app (avoid volume bar from appearing)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    // ZT Camera: hold up a hand or clap to take a photo. Only in the plain camera: not on the lock
    // screen, nor for a photo another app asked for, nor in the private shot.
    private val handsFree by lazy {
        dev.sagron.zerotrustcamera.capture.zt.HandsFreeShutter(applicationContext) { kind ->
            onHandsFree(kind)
        }
    }
    private var handsFreeResumed = false

    fun refreshHandsFree() {
        if (!handsFreeResumed || javaClass != MainActivity::class.java) return
        val photo = !camConfig.isVideoMode && !camConfig.isQRMode
        val hand = photo && camConfig.handShutter
        val clap = photo && camConfig.clapShutter
        if (hand || clap) handsFree.start(previewView, hand, clap) else handsFree.stop()
        if (photo && camConfig.motionPhotos) motionPhotos.start(previewView) else motionPhotos.stop()
    }

    // ZT Camera: motion photos (see MotionPhotoRecorder)
    private val motionPhotos by lazy { dev.sagron.zerotrustcamera.capture.zt.MotionPhotoRecorder(applicationContext) }

    fun motionSnap(): dev.sagron.zerotrustcamera.capture.zt.MotionPhotoRecorder.Clip? =
        if (javaClass == MainActivity::class.java && handsFreeResumed) motionPhotos.snap() else null

    private fun onHandsFree(kind: Int) {
        if (!handsFreeResumed || camConfig.isVideoMode || camConfig.isQRMode) return
        if (videoCapturer.isRecording || cdTimer.isRunning || !captureButton.isEnabled) return
        if (kind == dev.sagron.zerotrustcamera.capture.zt.HandsFreeShutter.HAND) {
            cdTimer.startTimer(3)
        } else {
            captureButton.performClick()
        }
    }

    // ZT Camera: burst
    private var burstHeld = false
    private var burstCount = 0

    fun onBurstShotTaken() {
        if (!burstHeld) return
        if (burstCount >= MAX_BURST) {
            endBurst()
            return
        }
        burstCount++
        handler.post { if (burstHeld) imageCapturer.takePicture() }
    }

    fun endBurst() {
        if (!burstHeld) return
        burstHeld = false
        if (burstCount > 1) {
            showMessage(resources.getQuantityString(R.plurals.burst_taken, burstCount, burstCount))
        }
        burstCount = 0
    }

    override fun onResume() {
        super.onResume()
        resumeOrientationSensor()
        // Check camera permission again if the user switches back to the app (maybe
        // after enabling/disabling the camera permission in Settings)
        // Will also be called by Android Lifecycle when the app starts up
        checkPermissions()

        if (camConfig.isQRMode) {
            startFocusTimer()
        }

        if (this !is SecureActivity) {
            camConfig.fetchLastCapturedItemFromSharedPrefs()
        }

        updateThumbnail()

        // ZT Camera: asked once, gallery or Private vault. Not over the lock screen, not for a
        // photo or video another app asked for, and not on top of the camera permission prompt.
        if (this !is SecureActivity && this !is VideoCaptureActivity && !camConfig.isInCaptureMode
            && !camConfig.privateShot && !camConfig.savePlaceChosen && !savePlaceAsked && hasCameraPermission()) {
            savePlaceAsked = true
            PrivateVaultSetup.askWhereToSave(this, camConfig)
        }

        if (camConfig.requireLocation) {
            requestLocation()
        }
        // ZT Camera: hands-free shutter, when turned on under More settings.
        handsFreeResumed = true
        refreshHandsFree()

        // ZT Camera: histogram and focus peaking, when turned on under More settings.
        binding.viewfinderAids.show(previewView, camConfig.histogram, camConfig.focusPeaking)

        // ZT Camera: the place of Private vault items, when that was turned on in the vault.
        if (savesToVault) dev.sagron.zerotrustcamera.capture.zt.VaultLocation.start(this)

        // If the preview of video capture activity isn't showing
        if (!(this is VideoCaptureActivity && thirdOption.isVisible)) {
            if (!isQRDialogShowing) {
                if (hasCameraPermission()) {
                    camConfig.initializeCamera(true)
                } else {
                    Log.i(TAG, "Leaving the camera uninitialized until the permission is granted.")
                }
            }
        }
    }

    val requiresVideoModeOnly: Boolean
        get() {
            return this is VideoOnlyActivity || this is VideoCaptureActivity
        }

    override fun onPause() {
        super.onPause()

        // Leaving a mode switch waiting on an animation that will never finish would strand the
        // strip on a mode the camera never entered.
        tabLayout.settleNow()
        pauseOrientationSensor()

        // The countdown would otherwise keep ticking while the app is in the background and fire a
        // capture into a camera that has already been unbound.
        cdTimer.cancelTimer()
        if (camConfig.isQRMode) {
            cancelFocusTimer()
        } else {
            imageCapturer.cancelPendingCaptureRequest()
        }
        if (camConfig.requireLocation) {
            application.dropLocationUpdates()
        }
        dev.sagron.zerotrustcamera.capture.zt.VaultLocation.stop(this)
        binding.viewfinderAids.stop()
        endBurst()
        handsFreeResumed = false
        handsFree.stop()
        motionPhotos.stop()
        lastFrame = null
        framePrefetchedAt = 0
    }

    lateinit var gestureDetector: GestureDetector

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        snackBar = Snackbar.make(binding.root, "", Snackbar.LENGTH_LONG)

        gestureDetector = GestureDetector(this, this)

        camConfig = CamConfig(this)
        cameraControl = CameraControl(camConfig)
        mainOverlay = binding.mainOverlay
        imageCapturer = ImageCapturer(this)
        videoCapturer = VideoCapturer(this)
        thirdOption = binding.thirdOption
        previewLoader = binding.previewLoading
        imagePreview = binding.imagePreview
        previewView = binding.preview
        previewView.scaleType = PreviewView.ScaleType.FIT_START
        previewContainer = binding.previewContainer
        bottomOverlay = binding.bottomOverlay
        scaleGestureDetector = ScaleGestureDetector(this, this)

        tabLayout = binding.cameraModeTabs

        tabLayout.setOnTouchListener { _, motionEvent ->
            if (motionEvent.action == MotionEvent.ACTION_UP) {
                val tab = tabLayout.getTabAtX(tabLayout.scrollX)
                finalizeMode(tab)
                return@setOnTouchListener true
            }

            return@setOnTouchListener false
        }

        timerView = binding.timer
        previewView.previewStreamState.observe(this) { state: StreamState ->
            if (state == StreamState.STREAMING) {
                hidePreviewTransition()
                camConfig.reloadSettings()

                restartRecordingIfPermissionsWasUnavailable()
            } else {
                showPreviewTransition()
            }
        }
        flipCameraCircle = binding.flipCameraCircle

        flipCamIcon = binding.flipCameraIconContent

        var tapDownTimestamp: Long = 0
        flipCameraCircle.setOnTouchListener { _, event ->
            when (event?.action) {
                MotionEvent.ACTION_DOWN -> {
                    if (tapDownTimestamp == 0L) {
                        tapDownTimestamp = System.currentTimeMillis()
                        flipCameraCircle.animate().scaleXBy(0.05f).setDuration(300).start()
                        flipCameraCircle.animate().scaleYBy(0.05f).setDuration(300).start()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val dif = System.currentTimeMillis() - tapDownTimestamp
                    if (dif < 300) {
                        flipCameraCircle.performClick()
                    }

                    tapDownTimestamp = 0
                    flipCameraCircle.animate().cancel()
                    flipCameraCircle.animate().scaleX(1f).setDuration(300).start()
                    flipCameraCircle.animate().scaleY(1f).setDuration(300).start()
                }
                else -> {
                }
            }
            true
        }
        flipCameraCircle.setOnClickListener {
            resetAutoSleep()
            if (camConfig.isQRMode) {
                camConfig.scanAllCodes = !camConfig.scanAllCodes
                return@setOnClickListener
            }

            if (videoCapturer.isRecording) {
                videoCapturer.isPaused = !videoCapturer.isPaused
                return@setOnClickListener
            }

            val flipCameraIcon: ImageView = binding.flipCameraIcon
            val rotation: Float = if (flipCameraIcon.rotation < 180) {
                180f
            } else {
                360f
            }

            val rotate = RotateAnimation(
                0F,
                rotation,
                Animation.RELATIVE_TO_SELF,
                0.5f,
                Animation.RELATIVE_TO_SELF,
                0.5f
            )
            rotate.duration = 400
            rotate.interpolator = LinearInterpolator()

            it.startAnimation(rotate)
            camConfig.toggleCameraSelector()
        }
        thirdCircle = binding.thirdCircle
        thirdCircle.setOnClickListener {
            resetAutoSleep()
            if (videoCapturer.isRecording) {
                imageCapturer.takePicture()
            } else {
                openGallery()
                Log.i(TAG, "Attempting to open gallery...")
            }
        }

        thirdCircle.setOnLongClickListener {
            if (videoCapturer.isRecording) {
                imageCapturer.takePicture()
            } else if (savesToVault) {
                // Sharing from the vault happens inside it, after an unlock
                openGallery()
            } else {
                shareLatestMedia()

            }

            return@setOnLongClickListener true
        }

        captureButton = binding.captureButton
        // ZT Camera: hold the shutter in photo mode for a burst, as many photos as the camera can
        // take one after another (up to MAX_BURST) until it is let go.
        captureButton.setOnLongClickListener {
            if (camConfig.isVideoMode || camConfig.isQRMode || camConfig.isInCaptureMode ||
                cdTimer.isRunning || imageCapturer.isTakingPicture || videoCapturer.isRecording
            ) return@setOnLongClickListener false
            burstHeld = true
            burstCount = 1
            imageCapturer.takePicture()
            true
        }

        captureButton.setOnClickListener {
            resetAutoSleep()

            // A mode the strip is still settling into has not reached the camera yet, and this
            // would otherwise capture in the mode being left behind.
            tabLayout.settleNow()

            if (camConfig.isVideoMode) {
                if (videoCapturer.isRecording) {
                    videoCapturer.stopRecording()
                } else {
                    videoCapturer.startRecording()
                }
            } else if (camConfig.isQRMode) {
                camConfig.toggleTorchState()
                if (camConfig.isTorchOn) {
                    setCaptureButtonIcon(R.drawable.torch_on_button, R.string.turn_torch_off)
                } else {
                    setCaptureButtonIcon(R.drawable.torch_off_button, R.string.turn_torch_on)
                }
            } else {
                if (timerDuration == 0) {
                    imageCapturer.takePicture()
                } else {
                    if (cdTimer.isRunning) {
                        cdTimer.cancelTimer()
                    } else {
                        cdTimer.startTimer()
                    }
                }
            }
        }

        cancelButtonView = binding.cancelButton

        zoomBar = binding.zoomBar
        zoomBar.setMainActivity(this)

        zoomBarPanel = binding.zoomBarPanel

        exposureBar = binding.exposureBar
        exposureBar.setMainActivity(this)

        exposureBarPanel = binding.exposureBarPanel

        qrOverlay = binding.qrOverlay

        threeButtons = binding.threeButtons
        settingsIcon = binding.settingsOption
        settingsIcon.setOnClickListener {
            if (!camConfig.isQRMode)
                settingsDialog.show()
        }
        // ZT Camera: the gear at the bottom right opens the same panel, and shows when the arrow does.
        gearButton = binding.ztGearButton
        gearButton.setOnClickListener { if (settingsIcon.isEnabled) settingsIcon.performClick() }
        refreshGear()

        settingsIcon.viewTreeObserver.addOnGlobalLayoutListener(
            object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    rootView.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    val displayCutout = window.decorView.rootWindowInsets.displayCutout
                    val layoutParams = (settingsIcon.layoutParams as RelativeLayout.LayoutParams)

                    val rect = if (displayCutout?.boundingRects?.isNotEmpty() == true)
                        displayCutout.boundingRects.first() else null

                    val windowsSize = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        windowManager.currentWindowMetrics.bounds
                    } else {
                        val size = Point()
                        // defaultDisplay isn't deprecated below API 30 as highlighted by the IDE
                        // and this code would only execute if it is (Hint: enclosing if-block)
                        @Suppress("DEPRECATION")
                        windowManager.defaultDisplay.getRealSize(size)
                        Rect(0, 0, size.x, size.y)
                    }

                    if (rect == null || rect.left <= 0 || rect.right == windowsSize.right) {
                        layoutParams.addRule(RelativeLayout.CENTER_HORIZONTAL)
                    } else {
                        layoutParams.addRule(RelativeLayout.ALIGN_PARENT_LEFT)
                    }
                }
            })

        exposurePlusIcon = binding.exposurePlusIcon
        exposureNegIcon = binding.exposureNegIcon

        zoomInIcon = binding.zoomInIcon
        zoomOutIcon = binding.zoomOutIcon

        previewGrid = binding.previewGrid
        previewGrid.setMainActivity(this)

        rootView = binding.root

        mainFrame = binding.mainFrame

        qrScanToggles = binding.qrScanToggles

        var isInsetSet = false

        ViewCompat.setOnApplyWindowInsetsListener(rootView) { view, windowInsets ->
            val insets = windowInsets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars())

            view.layoutParams = (view.layoutParams as ViewGroup.MarginLayoutParams).let {
                it.setMargins(
                    insets.left,
                    0,
                    insets.right,
                    0,
                )

                it
            }

            zoomBarPanel.setPadding(0, 0, 0, insets.bottom)
            exposureBarPanel.setPadding(0, 0, 0, insets.bottom)
            bottomNavigationBarPadding = insets.bottom
            if (::gearButton.isInitialized) {
                gearButton.layoutParams =
                    (gearButton.layoutParams as ViewGroup.MarginLayoutParams).also {
                        it.bottomMargin = it.bottomMargin.coerceAtLeast(insets.bottom)
                    }
            }

            if (insets.top != 0 && !isInsetSet) {
                mainFrame.layoutParams =
                    (mainFrame.layoutParams as ViewGroup.MarginLayoutParams).let {
                        it.setMargins(
                            it.leftMargin,
                            (8 * resources.displayMetrics.density.toInt()) + insets.top,
                            it.rightMargin,
                            it.bottomMargin,
                        )

                        it
                    }

                qrScanToggles.layoutParams =
                    (qrScanToggles.layoutParams as ViewGroup.MarginLayoutParams).let {
                        it.setMargins(
                            it.leftMargin,
                            (16 * resources.displayMetrics.density.toInt()) +
                                    insets.top,
                            it.rightMargin,
                            it.bottomMargin,
                        )

                        it
                    }

                isInsetSet = true
            }

            WindowInsetsCompat.CONSUMED
        }

        setContentView(binding.getRoot())

        WindowInsetsControllerCompat(window, rootView).let { controller ->
            controller.hide(WindowInsetsCompat.Type.statusBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        enableEdgeToEdge()

        cdTimer = binding.cTimer
        cdTimer.setMainActivity(this)

        cbText = binding.captureButtonText
        cbCross = binding.captureButtonCross

        val themedContext = DynamicColors.wrapContextIfAvailable(this, R.style.Theme_SettingsDialog)
        settingsDialog = SettingsDialog(this, themedContext)

        SystemSettingsObserver(lifecycle,Settings.System.ACCELEROMETER_ROTATION,this) {
            forceUpdateOrientationSensor()
        }

        focusRing = binding.focusRing

        micOffIcon = binding.micOff

        previewView.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    previewView.viewTreeObserver.removeOnPreDrawListener(this)
                    repositionTabLayout()
                    return true
                }
            }
        )

        moreOptionsToggle = binding.moreOptions
        moreOptionsToggle.setOnClickListener {
            camConfig.showMoreOptionsForQR()
        }

        qrToggle = binding.qrScanToggle
        qrToggle.mActivity = this
        qrToggle.key = BarcodeFormat.QR_CODE.name

        dmToggle = binding.dataMatrixToggle
        dmToggle.mActivity = this
        dmToggle.key = BarcodeFormat.DATA_MATRIX.name

        cBToggle = binding.pdf417Toggle
        cBToggle.mActivity = this
        cBToggle.key = BarcodeFormat.PDF_417.name

        azToggle = binding.aztecToggle
        azToggle.mActivity = this
        azToggle.key = BarcodeFormat.AZTEC.name

        camConfig.loadSettings()

        gCircle = binding.gCircle
        gAngleTextView = binding.gCircleText

        gLineX = binding.gCircleLineX
        gLineZ = binding.gCircleLineZ

        gLeftDash = binding.gCircleLeftDash
        gRightDash = binding.gCircleRightDash

        gCircleFrame = binding.gCircleFrame

        muteToggle = binding.muteToggle
        muteToggle.setOnClickListener {
            if (videoCapturer.isMuted) {
                videoCapturer.unmuteRecording()
                setMuteToggleState(muted = false)
                showMessage(R.string.video_audio_recording_unmuted)
            } else {
                videoCapturer.muteRecording()
                setMuteToggleState(muted = true)
                showMessage(R.string.video_audio_recording_muted)
            }
        }
    }

    private fun repositionTabLayout() {

        threeButtons.visibility = View.VISIBLE

        tabLayout.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {

                    tabLayout.viewTreeObserver
                        .removeOnPreDrawListener(
                            this
                        )

                    val previewHeight169 = previewContainer.width * 16 / 9

                    val extraHeight169 = previewContainer.height -
                            previewHeight169 -
                            tabLayout.height -
                            10 * resources.displayMetrics.density.toInt()

                    // When there's no extra space in 16:9 for even the bottom nav bar to be present without
                    // obscuring the preview or if there's sufficient space for the entire bottom UI to exist
                    val shouldSnapAboveBottomNav = extraHeight169 < bottomNavigationBarPadding
                            || extraHeight169 >= (threeButtons.height + tabLayout.height + tabLayout.marginTop)

                    tabLayout.layoutParams =
                        (tabLayout.layoutParams as ViewGroup.MarginLayoutParams).let {

                            it.setMargins(
                                it.leftMargin,
                                it.topMargin,
                                it.rightMargin,
                                if (shouldSnapAboveBottomNav) {
                                    bottomNavigationBarPadding
                                } else {
                                    extraHeight169
                                }
                            )

                            it
                        }

                    alignGearWithTabs()

                    return true
                }

            })
    }

    /** Keeps the gear level with the mode strip, and so above the navigation bar like the strip. */
    private fun alignGearWithTabs() {
        if (!::gearButton.isInitialized) return
        val tabsBottom = (tabLayout.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin
        val gearHeight = if (gearButton.height > 0) {
            gearButton.height
        } else {
            (48 * resources.displayMetrics.density).toInt()
        }
        val offset = ((tabLayout.height - gearHeight) / 2).coerceAtLeast(0)
        gearButton.layoutParams = (gearButton.layoutParams as ViewGroup.MarginLayoutParams).also {
            it.bottomMargin = tabsBottom + offset
        }
    }

    fun finalizeMode(tab: TabLayout.Tab? = null) {

        // The strip is untouchable during a recording but not while its start sound still plays, and
        // rebinding the camera there starts the queued recording on a dead recorder. The touch may
        // already have dragged the strip, so put it back on the mode the camera is really in.
        if (videoCapturer.isRecording) {
            tabLayout.getTabForMode(camConfig.currentMode)?.let {
                tabLayout.goToTab(it)
            }
            return
        }

        val selectedTab = tab ?: tabLayout.selectedTab
        if (selectedTab != null) {
            val mode = selectedTab.tag as CameraMode

            // Blurred while the strip is still gliding, not once the camera has gone: the rebind
            // holds the main thread for half a second, so a transition left to the stream state
            // would only reach the screen after the wait it is there to explain. Guarded on the
            // mode really changing, since nothing would rebind to take it back down again.
            if (mode != camConfig.currentMode) {
                showPreviewTransition()
            }

            // switchMode() puts the strip on the mode the camera actually ended up in, which is a
            // different one when an extension fails to bind.
            tabLayout.goToTab(selectedTab) {
                if (mode != camConfig.currentMode) {
                    camConfig.switchMode(mode)
                } else if (
                    transitionShown &&
                    previewView.previewStreamState.value == StreamState.STREAMING
                ) {
                    // A transition raised for a switch this tap has just cancelled, over a camera
                    // that never stopped streaming: nothing is left to rebind and take it down.
                    hidePreviewTransition()
                }
            }

            resetAutoSleep()
        }
    }

    /** Shows the pending self-timer duration on the capture button, where it applies at all. */
    fun updateSelfTimerBadge() {
        cbText.text = if (timerDuration == 0) "" else "${timerDuration}s"
        // isVideoMode covers the video-only activities too, whatever mode they are nominally in.
        val applies = timerDuration != 0 && !camConfig.isQRMode && !camConfig.isVideoMode
        cbText.visibility = if (applies) View.VISIBLE else View.INVISIBLE
    }

    fun restartRecordingWithMicPermission() {
        restartRecordingWithAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun shareLatestMedia() {
        if (this is SecureActivity) {
            showMessage(R.string.sharing_not_allowed)
            return
        }

        val item = camConfig.lastCapturedItem
        if (item == null) {
            showMessage(R.string.please_wait_for_image_to_get_captured_before_sharing)
            return
        }

        shareCapturedItem(this, item)?.let { showMessage(it) }
    }

    open fun bytesToHex(bytes: ByteArray): String {
        if (bytes.isEmpty()) return "" // outLen will be wrong for empty inputs

        // Represent bytes as a grid of hex digits:
        // Add a space between every byte
        // Double space every 4 bytes (unless end or newline)
        // Add a newline every 8 bytes (unless end)

        var outLen = bytes.size * 3 - 1 // 2 hex digits + 1 space/newline per byte (except last)
        outLen += bytes.size / 8 // One double space per row except the last incomplete row
        if (bytes.size % 8 > 4) {
            outLen += 1 // One double space for the last incomplete row, if it has >4 columns
        }

        val hexChars = CharArray(outLen)
        var j = 0 // Output index

        for (i in bytes.indices) {
            val byte = bytes[i].toInt() and 0xFF
            hexChars[j++] = hexArray[byte ushr 4]
            hexChars[j++] = hexArray[byte and 0x0F]

            if (i == bytes.lastIndex) break // No trailing whitespace
            if (i % 8 == 7) {
                hexChars[j++] = '\n'
            } else {
                hexChars[j++] = ' '
                if (i % 4 == 3) hexChars[j++] = ' '
            }
        }

        return String(hexChars)
    }

    private var isQRDialogShowing = false

    fun onScanResultSuccess(rawText: String) {

        if (isQRDialogShowing) return

        isQRDialogShowing = true

        // ZT Camera: the result sheet reads what the code holds and offers the matching action
        // (zt/ScanSheet.kt); nothing opens by itself. Kept in the vault's scan history when that
        // is turned on.
        ScanHistory.save(applicationContext, rawText)

        runOnUiThread {
            camConfig.cameraProvider?.unbindAll()

            ScanSheet.show(this, rawText) {
                isQRDialogShowing = false
                camConfig.startCamera(true)
            }
        }
    }

    override fun onTouch(v: View, event: MotionEvent): Boolean {
        scaleGestureDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)

        if (event.action == MotionEvent.ACTION_DOWN) return true else if (event.action == MotionEvent.ACTION_UP) {

            if (wasSwiping) {
                wasSwiping = false
                return wasSwiping
            }

            if (isZooming) {
                isZooming = false
                return true
            }

            if (camConfig.isQRMode)
                return false

            val x = event.x
            val y = event.y

            val autoFocusPoint = previewView.meteringPointFactory.createPoint(x, y)
            animateFocusRing(x, y)

            val focusBuilder = FocusMeteringAction.Builder(autoFocusPoint)

            if (!camConfig.isVideoMode) {
                camConfig.mPlayer.playFocusStartSound()
            }

            if (camConfig.focusTimeout == 0L) {
                focusBuilder.disableAutoCancel()
            } else {
                focusBuilder.setAutoCancelDuration(camConfig.focusTimeout, TimeUnit.SECONDS)
            }

            camConfig.camera!!.cameraControl.startFocusAndMetering(focusBuilder.build())

            exposureBar.showPanel()
            zoomBar.showPanel()
            return v.performClick()
        }
        return true
    }

    override fun onScale(detector: ScaleGestureDetector): Boolean {
        isZooming = true
        val zoomState = camConfig.zoomState
        var scale = 1f
        if (zoomState != null) {
            scale = zoomState.zoomRatio * detector.scaleFactor
        }
        camConfig.camera!!.cameraControl.setZoomRatio(scale)
        return true
    }

    override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
        return true
    }

    override fun onScaleEnd(detector: ScaleGestureDetector) {}

    private fun rotateView(view: View?, angle: Float) {
        if (view != null) {
            view.animate().cancel()

            // Ensuring that the rotation seems continuous
            if (view.rotation == 0f && angle == 270f)
                view.rotation = 360f

            if (view.rotation == 270f && angle == 0f)
                view.rotation = -90f

            view.animate()
                .rotation(angle)
                .setDuration(400)
                .setInterpolator(LinearInterpolator())
                .start()
        }
    }

    @SuppressLint("RestrictedApi")
    override fun onOrientationChange(orientation: Int) {

        val tr = when (orientation) {
            in 45..134 -> Surface.ROTATION_270
            in 135..224 -> Surface.ROTATION_180
            in 225..314 -> Surface.ROTATION_90
            else -> Surface.ROTATION_0
        }

        camConfig.imageCapture?.targetRotation = tr
        camConfig.videoCapture?.targetRotation = tr
        camConfig.iAnalyzer?.targetRotation = tr

        if (videoCapturer.isRecording) return

        var iconRotation = (360f - ((orientation - getRotation() + 360) % 360)) % 360

        // Rotate views that should rotate irrespective of the auto-rotate setting
        rotateView(gCircleFrame, iconRotation)

        // Set iconRotation to 0
        if (Settings.System.getInt(
                contentResolver,
                Settings.System.ACCELEROMETER_ROTATION, 0
            ) != 1
        ) {
            iconRotation = 0f
        }

        // Rotate views that shouldn't be affected by the auto rotate setting
        // (Rotates back to 0 when the auto rotate gets toggled to off when the app
        // is running)
        rotateView(flipCameraCircle, iconRotation)
        rotateView(cancelButtonView, iconRotation)
        rotateView(thirdOption, iconRotation)

        rotateView(exposurePlusIcon, iconRotation)
        rotateView(exposureNegIcon, iconRotation)
        rotateView(zoomInIcon, iconRotation)
        rotateView(zoomOutIcon, iconRotation)
        rotateView(settingsDialog.settingsFrame, iconRotation)

        rotateView(micOffIcon, iconRotation)
        rotateView(muteToggle, iconRotation)
    }

    lateinit var camConfig: CamConfig
    private lateinit var cameraControl: CameraControl

    companion object {
        private const val TAG = "GOCam"
        private const val MAX_BURST = 20
        private const val autoCenterFocusDuration = 2000L
        private val hexArray = "0123456789ABCDEF".toCharArray()

        private const val SWIPE_THRESHOLD = 100
        private const val SWIPE_VELOCITY_THRESHOLD = 100

        private const val GYRO_VIBE_WAIT_TIME = 250L

        private const val PREFETCH_FRESHNESS_MS = 2_000L

        // One preview frame at 30fps, the wait for the camera to fill the surface again.
        private const val FRAME_COPY_RETRY_DELAY_MS = 33L
        private const val FRAME_COPY_RETRIES = 3
    }

    override fun onDown(e: MotionEvent): Boolean {
        return false
    }

    override fun onShowPress(e: MotionEvent) {}

    override fun onSingleTapUp(e: MotionEvent): Boolean {
        return false
    }

    override fun onScroll(
        e1: MotionEvent?,
        e2: MotionEvent,
        distanceX: Float,
        distanceY: Float
    ): Boolean {
        return false
    }

    override fun onLongPress(e: MotionEvent) {}

    override fun onFling(
        e1: MotionEvent?,
        e2: MotionEvent,
        velocityX: Float,
        velocityY: Float
    ): Boolean {

        var result = false
        try {
            e1 ?: return false

            val diffY = e2.y - e1.y
            val diffX = e2.x - e1.x

            if (abs(diffX) > abs(diffY)) {
                if (abs(diffX) > SWIPE_THRESHOLD && abs(velocityX) > SWIPE_VELOCITY_THRESHOLD) {
                    if (diffX > 0) {
                        onSwipeRight()
                    } else {
                        onSwipeLeft()
                    }
                    result = true
                }
            } else if (abs(diffY) > SWIPE_THRESHOLD && abs(velocityY) > SWIPE_VELOCITY_THRESHOLD) {
                if (diffY > 0) {
                    onSwipeBottom()
                } else {
                    onSwipeTop()
                }
                result = true
            }
        } catch (exception: Exception) {
            exception.printStackTrace()
        }
        return result
    }

    private fun onSwipeBottom() {
        if (isZooming || cdTimer.isRunning) return
        wasSwiping = true
        if (settingsDialog.isShowing) return

        if (camConfig.isQRMode) {
            if (!camConfig.scanAllCodes) {
                camConfig.showMoreOptionsForQR()
            }
        } else {
            if (settingsIcon.isEnabled) {
                settingsIcon.performClick()
            }
        }
    }

    private fun onSwipeRight() {

        if (isZooming || cdTimer.isRunning || videoCapturer.isRecording)
            return

        if (this is VideoOnlyActivity) return

        wasSwiping = true
        if (settingsDialog.isShowing) return


        val i = tabLayout.selectedTabPosition - 1

        Log.i(TAG, "onSwipeRight $i")
        tabLayout.getTabAt(i)?.let {
            finalizeMode(it)
        }
    }

    private fun onSwipeTop() {
        if (isZooming || cdTimer.isRunning || videoCapturer.isRecording) return
        wasSwiping = true
        settingsDialog.slideDialogUp()
    }

    private fun onSwipeLeft() {
        if (isZooming || cdTimer.isRunning || videoCapturer.isRecording) return

        if (this is VideoOnlyActivity) return

        wasSwiping = true
        if (settingsDialog.isShowing) return

        val i = tabLayout.selectedTabPosition + 1
        tabLayout.getTabAt(i)?.let {
            finalizeMode(it)
        }
    }

    override fun onSingleTapConfirmed(p0: MotionEvent): Boolean {
        return false
    }

    override fun onDoubleTap(p0: MotionEvent): Boolean {
        return false
    }

    override fun onDoubleTapEvent(p0: MotionEvent): Boolean {
        return false
    }

    fun showMessage(@StringRes msg: Int, action: String? = null, callback: View.OnClickListener? = null) {
        showMessage(getString(msg), action, callback)
    }

    /**
     * The icon in the left circle stands for whatever [flipCameraCircle] does right now — flip
     * the camera, pause/resume the recording, or toggle scanning of every barcode format. Swap
     * its description together with its drawable so that it is never announced as the wrong
     * button.
     */
    fun setFlipCameraIcon(@DrawableRes icon: Int, @StringRes description: Int) {
        flipCamIcon.setImageResource(icon)
        flipCamIcon.contentDescription = getString(description)
    }

    /**
     * The big middle button is a shutter, a record/stop button and a torch switch depending on
     * the mode, so its description has to travel with its drawable exactly like the one in
     * [setFlipCameraIcon] does.
     */
    fun setCaptureButtonIcon(@DrawableRes icon: Int, @StringRes description: Int) {
        captureButton.setImageResource(icon)
        captureButton.contentDescription = getString(description)
    }

    /**
     * [thirdCircle] is the view that carries the click listener, so it is the one that has to be
     * described: it opens the gallery, except while a video is being recorded, when it takes a
     * still instead.
     */
    fun setThirdCircleIcon(@DrawableRes icon: Int, @StringRes description: Int) {
        thirdCircle.setImageResource(icon)
        thirdCircle.contentDescription = getString(description)
    }

    /**
     * The mute toggle signals its state through an icon, a background colour and a tooltip, and a
     * tooltip is supplementary text rather than a view's label, so the state was never described
     * to accessibility services at all. Set all four together here so they cannot drift apart.
     */
    fun setMuteToggleState(muted: Boolean) {
        muteToggle.setImageResource(if (muted) R.drawable.mic_off else R.drawable.mic_on)
        muteToggle.setBackgroundColor(
            if (muted) getColor(android.R.color.darker_gray) else getColor(R.color.red)
        )
        muteToggle.tooltipText = getString(
            if (muted) R.string.tap_to_unmute_audio else R.string.tap_to_mute_audio
        )
        muteToggle.contentDescription = getString(
            if (muted) R.string.unmute_audio else R.string.mute_audio
        )
    }

    fun showMessage(msg: String, action: String? = null, callback: View.OnClickListener? = null) {
        snackBar.apply {
            setText(msg)
            setAction(action, callback)
            show()
        }
    }


    fun indicateLocationProvidedIsDisabled() {
        showMessage(getString(R.string.location_is_disabled),
            if (this !is SecureMainActivity) getString(R.string.enable) else null
        ) {
            enableLocationLauncher.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)

        // The activity declares configChanges for orientation, so nothing else refreshes
        // rotation-dependent state.
        // The preview follows the window; the capture use cases follow the sensor and are updated
        // by onOrientationChange.
        camConfig.preview?.targetRotation = previewView.display?.rotation ?: Surface.ROTATION_0
        camConfig.camera?.cameraInfo?.let {
            previewView.applyPreviewRatio(camConfig.aspectRatio, it)
        }

        rootView.post { sensorNotifier?.notifyListeners() }
    }

    private fun pauseOrientationSensor() {
        SensorOrientationChangeNotifier
            .getInstance(this)?.remove(this)
    }

    private fun resumeOrientationSensor() {
        sensorNotifier?.addListener(this)
    }

    fun forceUpdateOrientationSensor() {
        sensorNotifier?.notifyListeners(true)
    }

    val sensorNotifier: SensorOrientationChangeNotifier?
        get() {
            return SensorOrientationChangeNotifier.getInstance(this)
        }

    fun getRotation(): Int {
        val rotation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display?.rotation ?: @Suppress("DEPRECATION")
            windowManager.defaultDisplay.rotation
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.rotation
        }

        return when (rotation) {
            Surface.ROTATION_90 -> 270
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 90
            else -> 0
        }
    }

    fun onDeviceAngleChange(xDegrees: Float, zDegrees: Float) {

        val reverseDirection = sensorNotifier?.mOrientation == 270 || sensorNotifier?.mOrientation == 180

        val xAngle = if (reverseDirection) {
            -xDegrees
        } else {
            xDegrees
        }

        val zAngle = zDegrees

        // If we are in photo mode and the countdown timer isn't running
        if (!(camConfig.isQRMode || camConfig.isVideoMode || cdTimer.isRunning)) {

            if (gCircle.rotation != xAngle) {
                gCircle.rotation = xAngle
                gLineZ.rotation = xAngle

                val absXAngle = abs(xAngle).toInt()

                gAngleTextView.text = getString(R.string.degree_format, absXAngle)
                if (xAngle == 0f) {
                    setThicknessOfGLines(4)
                    if (shouldGyroVibrate) {
                        shouldGyroVibrate = false
                        hasGyroVibrated = false
                        handler.postDelayed(gyroVibRunnable, GYRO_VIBE_WAIT_TIME)
                    }
                } else {
                    handler.removeCallbacks(gyroVibRunnable)
                    if (!hasGyroVibrated || absXAngle > 5) {
                        shouldGyroVibrate = true
                    }
                    setThicknessOfGLines(2)
                }
            }

            Log.i(TAG, "zAngle: $zAngle")

            val lzAngle = when {
                zAngle < -45 -> {
                    -45
                }
                zAngle > 45 -> {
                    45
                }
                else -> {
                    zAngle
                }
            }.toFloat()

            if (zAngle.toInt() == 0) {
                gLineX.setBackgroundResource(R.drawable.yellow_shadow_rect)
                gLineZ.visibility = View.GONE

                gLeftDash.setBackgroundResource(R.drawable.yellow_shadow_rect)
                gRightDash.setBackgroundResource(R.drawable.yellow_shadow_rect)

                gAngleTextView.setTextColor(ContextCompat.getColor(this, R.color.z_yellow))

            } else {
                gLineX.setBackgroundResource(R.drawable.white_shadow_rect)
                gLineZ.visibility = View.VISIBLE

                gLeftDash.setBackgroundResource(R.drawable.white_shadow_rect)
                gRightDash.setBackgroundResource(R.drawable.white_shadow_rect)

                gAngleTextView.setTextColor(ContextCompat.getColor(this, android.R.color.white))
            }

            val zOffset = (lzAngle / 60) * dp32

            gLineZ.layoutParams = (gLineZ.layoutParams as ViewGroup.MarginLayoutParams).let {
                it.setMargins(
                    it.leftMargin,
                    it.topMargin,
                    it.rightMargin,
                    zOffset.toInt(),
                )
                it
            }
        }
    }

    private val dp32 by lazy {
        32 * resources.displayMetrics.density
    }

    private fun setThicknessOfGLines(dp: Int) {
        val t = dp * resources.displayMetrics.density

        gLeftDash.layoutParams = gLeftDash.layoutParams.let {
            it.height = t.toInt()
            it
        }

        gRightDash.layoutParams = gRightDash.layoutParams.let {
            it.height = t.toInt()
            it
        }

        gLineX.layoutParams = gLineX.layoutParams.let {
            it.height = t.toInt()
            it
        }
    }

    private fun vibrateDevice() {
        val vibrator = getSystemService(Vibrator::class.java)
        vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
    }

    override fun onDestroy() {
        super.onDestroy()
        camConfig.stopAwaitingCameraReturn()
        SensorOrientationChangeNotifier.clearInstance()
        thumbnailLoaderExecutor.shutdownNow()
        frameCopyThread?.quitSafely()
    }

    fun locationCamConfigChanged(required: Boolean) {
        if (required) {
            requestLocation()
        } else if (savesToVault && dev.sagron.zerotrustcamera.capture.zt.VaultLocation.allowed(this)) {
            // ZT Camera: geo-tagging of pictures is always off, and every reload of the settings
            // says so again. The place of Private vault items is a separate thing and keeps going.
            dev.sagron.zerotrustcamera.capture.zt.VaultLocation.start(this)
        } else {
            application.disableLocationFetching()
        }
    }

    private val enableLocationLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        // The snackbar that leads here outlives a mode switch, so geo-tagging can be off for the
        // mode this returns to
        if (camConfig.requireLocation) {
            requestLocation(application.isAnyLocationProvideActive())
        }
    }

    // Used to request permission from the user
    private val locationPermissionLauncher = registerForActivityResult(
        RequestMultiplePermissions()
    ) {
        if (!application.shouldAskForLocationPermission()) {
            requestLocation()
        } else {
            camConfig.requireLocation = false
        }
    }

    private fun requestLocation(reAttach: Boolean = false) {

        when {
            ActivityCompat.shouldShowRequestPermissionRationale(
                this, Manifest.permission.ACCESS_FINE_LOCATION
            ) && ActivityCompat.shouldShowRequestPermissionRationale(
                this, Manifest.permission.ACCESS_COARSE_LOCATION
            ) -> {
                MaterialAlertDialogBuilder(this).let {
                    it.setTitle(R.string.location_permission_dialog_title)
                    it.setMessage(R.string.location_permission_dialog_message)

                    if (this !is SecureActivity) {
                        it.setPositiveButton(R.string.settings) { _, _ ->
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                            intent.data = Uri.fromParts("package", packageName, null)
                            this.startActivity(intent)
                        }
                    }

                    it.setOnDismissListener {
                        if (ContextCompat.checkSelfPermission(
                                this, Manifest.permission.ACCESS_COARSE_LOCATION
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            camConfig.requireLocation = false
                        }
                    }
                }.showIgnoringShortEdgeMode()
            }

            (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED
                    || ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
                    == PackageManager.PERMISSION_GRANTED) -> {
                application.requestLocationUpdates(reAttach)
            }
            else -> {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.ACCESS_FINE_LOCATION
                    )
                )
            }
        }
    }

    private fun resetAutoSleep() {
        application.resetPreventScreenFromSleeping()
    }

    @Volatile var isStarted = false

    override fun onStart() {
        super.onStart()
        isStarted = true
    }

    override fun onStop() {
        isStarted = false
        // Stop explicitly rather than letting the unbind tear the recording down for us.
        if (this::videoCapturer.isInitialized && videoCapturer.isRecording) {
            updateLastFrame()
            videoCapturer.stopRecording()
        }
        // ZT Camera: a Private vault capture's thumbnail lives only until the camera is left, so
        // nobody can come back to it without opening the vault.
        if (showsVaultThumbnail) showThumbnail(null, null)
        super.onStop()
    }

    var isThumbnailLoaded = false

    // The capture that the thumbnail shows
    private var thumbnailItem: CapturedItem? = null

    // True while the thumbnail shows a capture sealed into the vault (it has no gallery item).
    private var showsVaultThumbnail = false

    fun showThumbnail(item: CapturedItem?, bitmap: Bitmap?) {
        imagePreview.setImageBitmap(bitmap)
        thumbnailItem = if (bitmap != null) item else null
        showsVaultThumbnail = bitmap != null && item == null
    }

    private var savePlaceAsked = false

    fun updateThumbnail() {
        // In Private mode the gallery's last photo isn't shown. Only what was just sealed into the
        // vault is, until the camera is left.
        if (savesToVault) {
            if (thumbnailItem != null) showThumbnail(null, null)
            return
        }

        val item = camConfig.lastCapturedItem
        val preview = imagePreview
        isThumbnailLoaded = false

        // The same capture keeps its thumbnail while it reloads, or it would flash empty on every
        // return to this screen. Told apart by file, since items equal by name
        val shownItem = thumbnailItem
        if (item == null || shownItem == null ||
            CapturedItems.fileKey(item.uri) != CapturedItems.fileKey(shownItem.uri)) {
            showThumbnail(null, null)
        }

        if (item == null) {
            return
        }

        val ctx = applicationContext
        val side = preview.layoutParams.width
        // What the gallery opened from here shows; a secure session shows only its own captures,
        // told apart by file since items equal by name
        val videosOnly = requiresVideoModeOnly
        val sessionFiles = when (this) {
            is SecureMainActivity -> capturedItems.mapTo(HashSet()) { CapturedItems.fileKey(it.uri) }
            is SecureActivity -> emptySet()
            else -> null
        }

        thumbnailLoaderExecutor.executeIfAlive {
            var shown: CapturedItem? = item
            var replaced = false
            var bitmap = loadThumbnail(ctx, item, side)
            var listedEverywhere = true

            // A file still there that fails to decode would otherwise be listed for on every resume
            if (bitmap == null && !CapturedItems.isPresent(ctx, item)) {
                val listing = try {
                    CapturedItems.list(ctx)
                } catch (_: InterruptedException) {
                    return@executeIfAlive
                }
                // Deleted or moved away since, in the gallery or by another app
                if (listing.lacks(item)) {
                    shown = listing.files.filter {
                        (sessionFiles == null || CapturedItems.fileKey(it.uri) in sessionFiles) &&
                                (!videosOnly || it.type == ITEM_TYPE_VIDEO)
                    }.maxByOrNull { it.dateString }
                    // Possibly by a file of the same name, which equals it
                    replaced = true
                    bitmap = shown?.let { loadThumbnail(ctx, it, side) }
                    // A location that could not be listed may hold a newer one
                    listedEverywhere = listing.isComplete
                }
            }

            mainExecutor.execute {
                if (isStarted && camConfig.lastCapturedItem == item) {
                    if (replaced) {
                        val seesEveryItem = sessionFiles == null && !videosOnly && listedEverywhere
                        camConfig.replaceLastCapturedItem(shown, save = seesEveryItem)
                    }
                    showThumbnail(shown, bitmap)
                    isThumbnailLoaded = bitmap != null
                }
            }
        }
    }

    private fun loadThumbnail(ctx: Context, item: CapturedItem, side: Int): Bitmap? {
        try {
            if (item.type == ITEM_TYPE_VIDEO) {
                val origBitmap = getVideoThumbnail(ctx, item.uri) ?: return null
                val w = origBitmap.width.toDouble()
                val h = origBitmap.height.toDouble()
                val ratio = max(w / side, h / side)

                val bitmap = origBitmap.scale((w / ratio).toInt(), (h / ratio).toInt())
                origBitmap.recycle()
                return bitmap
            } else if (item.type == ITEM_TYPE_IMAGE) {
                val source = ImageDecoder.createSource(ctx.contentResolver, item.uri)
                return ImageDecoder.decodeBitmap(source, ImageResizer(side, side))
            }
        } catch (e: Exception) {
            Log.d(TAG, "unable to update preview", e)
        }
        return null
    }

    open fun shouldShowCameraModeTabs() = true

    private fun restartRecordingIfPermissionsWasUnavailable() {
        if (shouldRestartRecording) {
            shouldRestartRecording = false
            videoCapturer.startRecording()
        }
    }
}
