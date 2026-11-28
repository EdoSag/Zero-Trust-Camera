package dev.sagron.zerotrustcamera.capture.ui.activities

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import dev.sagron.zerotrustcamera.capture.zt.ZtBaseActivity
import androidx.core.view.OnApplyWindowInsetsListener
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.sagron.zerotrustcamera.capture.CamConfig
import dev.sagron.zerotrustcamera.capture.CapturedItems
import dev.sagron.zerotrustcamera.capture.NumInputFilter
import dev.sagron.zerotrustcamera.capture.R
import dev.sagron.zerotrustcamera.capture.zt.PrivateVaultSetup
import dev.sagron.zerotrustcamera.capture.zt.VaultKeys
import dev.sagron.zerotrustcamera.capture.zt.ZtApp
import dev.sagron.zerotrustcamera.capture.databinding.MoreSettingsBinding
import dev.sagron.zerotrustcamera.capture.util.storageLocationToUiString
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar

open class MoreSettings : ZtBaseActivity(), TextView.OnEditorActionListener {
    private lateinit var camConfig: CamConfig

    private lateinit var binding: MoreSettingsBinding
    private lateinit var snackBar: Snackbar

    private lateinit var sLField: EditText

    private lateinit var rSLocation: Button

    private lateinit var rootView: View

    private lateinit var pQField: EditText

    // ZT Camera: the clap shutter needs the microphone (only its loudness is looked at).
    private val micForClap = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        camConfig.clapShutter = granted
        binding.clapShutterToggle.isChecked = granted
    }

    private val dirPickerHandler = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val intent = it.data
        val uri = intent?.data?.let {
            if (it.toString().contains(CapturedItems.SAF_TREE_SEPARATOR)) {
                null
            } else {
                it
            }
        }
        if (uri != null) {
            contentResolver.takePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)

            val uriString = uri.toString()
            camConfig.storageLocation = uriString

            val uiString = storageLocationToUiString(this, uriString)
            sLField.setText(uiString)

            showMessage(getString(R.string.storage_location_updated, uiString))

        } else {
            showMessage(getString(R.string.no_directory_selected))
        }
    }


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val camConfig = obtainCamConfig(intent)
        if (camConfig == null) {
            finish()
            return
        }
        this.camConfig = camConfig

        binding = MoreSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val showStorageSettings = this !is MoreSettingsSecure

        val sIAPToggle = binding.saveImageAsPreviewToggle

        sIAPToggle.isChecked = camConfig.saveImageAsPreviewed

        sIAPToggle.setOnClickListener {
            camConfig.saveImageAsPreviewed =
                sIAPToggle.isChecked
        }

        val sVAPToggle = binding.saveVideoAsPreviewToggle

        sVAPToggle.isChecked = camConfig.saveVideoAsPreviewed

        sVAPToggle.setOnClickListener {
            camConfig.saveVideoAsPreviewed = sVAPToggle.isChecked
        }

        rootView = binding.rootView

        sLField = binding.storageLocationField

        sLField.setText(storageLocationToUiString(this, camConfig.storageLocation))

        sLField.setOnClickListener {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            dirPickerHandler.launch(Intent.createChooser(i, getString(R.string.choose_storage_location)))
        }

        snackBar = Snackbar.make(rootView, "", Snackbar.LENGTH_LONG)

        rSLocation = binding.refreshStorageLocation
        rSLocation.setOnClickListener {

            val dialog = MaterialAlertDialogBuilder(this)

            dialog.setTitle(R.string.are_you_sure)

            dialog.setMessage(R.string.revert_to_default_directory)

            dialog.setPositiveButton(R.string.yes) { _, _ ->
                val defaultLocation = CamConfig.SettingValues.Default.STORAGE_LOCATION

                if (camConfig.storageLocation != defaultLocation) {
                    showMessage(getString(R.string.reverted_to_default_directory))
                    camConfig.storageLocation = defaultLocation
                    sLField.setText(storageLocationToUiString(this, defaultLocation))
                } else {
                    showMessage(getString(R.string.already_using_default_directory))
                }
            }

            dialog.setNegativeButton(R.string.no, null)
            dialog.show()
        }

        pQField = binding.photoQuality

        pQField.setText(camConfig.photoQuality.toString())

        pQField.filters = arrayOf(NumInputFilter(this))
        pQField.setOnEditorActionListener(this)

        // ZT Camera: nothing about where, when or on what a photo was taken is saved unless one of
        // these is turned on. A photo taken for another app (capture mode) never keeps any of it.
        val keepSwitches = listOf(
            Triple(binding.keepDateTimeSetting, binding.keepDateTimeToggle, true),
            Triple(binding.keepCameraModelSetting, binding.keepCameraModelToggle, false),
        )
        for ((row, toggle, isDateTime) in keepSwitches) {
            row.setOnClickListener {
                if (camConfig.isInCaptureMode) {
                    showMessage(
                        getString(R.string.image_taken_in_this_mode_does_not_contain_extra_data)
                    )
                } else {
                    toggle.performClick()
                }
            }
            if (camConfig.isInCaptureMode) {
                toggle.isChecked = false
                toggle.isEnabled = false
            } else {
                toggle.isChecked =
                    if (isDateTime) camConfig.keepDateTime else camConfig.keepCameraModel
            }
            toggle.setOnClickListener {
                if (isDateTime) {
                    camConfig.keepDateTime = toggle.isChecked
                } else {
                    camConfig.keepCameraModel = toggle.isChecked
                }
            }
        }

        // ZT Camera: Private mode. Turning it on sets the vault up (one confirmation with the
        // fingerprint, face or screen lock). Not offered from the lock screen or for another app.
        val vaultRow = binding.privateVaultSetting
        val vaultToggle = binding.privateVaultToggle
        if (this is MoreSettingsSecure || camConfig.isInCaptureMode) {
            vaultRow.visibility = View.GONE
        } else {
            vaultToggle.isChecked = camConfig.privateVault && VaultKeys.isSetUp(this)
            vaultRow.setOnClickListener { vaultToggle.performClick() }
            vaultToggle.setOnClickListener {
                if (vaultToggle.isChecked) {
                    vaultToggle.isChecked = false
                    PrivateVaultSetup.turnOn(this, camConfig) { on -> vaultToggle.isChecked = on }
                } else {
                    camConfig.privateVault = false
                }
            }
        }

        // ZT Camera (beta): hold a Private mode video in memory while it records. Needs
        // Android 11; shown next to the vault switch, and off unless turned on here.
        val memoryRow = binding.recordInMemorySetting
        val memoryToggle = binding.recordInMemoryToggle
        if (this is MoreSettingsSecure || camConfig.isInCaptureMode ||
            android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) {
            memoryRow.visibility = View.GONE
        } else {
            memoryToggle.isChecked = camConfig.recordInMemory
            memoryRow.setOnClickListener { memoryToggle.performClick() }
            memoryToggle.setOnClickListener { camConfig.recordInMemory = memoryToggle.isChecked }
        }

        // ZT Camera: Ultra HDR photos and 60 fps video, shown only where this camera can
        val extraSwitches = listOf(
            Triple(binding.ultraHdrSetting, binding.ultraHdrToggle, camConfig.supportsUltraHdr()),
            Triple(binding.video60fpsSetting, binding.video60fpsToggle, camConfig.supports60fps()),
        )
        for ((index, entry) in extraSwitches.withIndex()) {
            val (row, toggle, supported) = entry
            if (!supported) {
                row.visibility = View.GONE
                continue
            }
            toggle.isChecked = if (index == 0) camConfig.ultraHdr else camConfig.video60fps
            row.setOnClickListener { toggle.performClick() }
            toggle.setOnClickListener {
                if (index == 0) camConfig.ultraHdr = toggle.isChecked
                else camConfig.video60fps = toggle.isChecked
            }
        }

        // ZT Camera: histogram and focus peaking over the viewfinder
        binding.histogramToggle.isChecked = camConfig.histogram
        binding.histogramSetting.setOnClickListener { binding.histogramToggle.performClick() }
        binding.histogramToggle.setOnClickListener { camConfig.histogram = binding.histogramToggle.isChecked }
        binding.focusPeakingToggle.isChecked = camConfig.focusPeaking
        binding.focusPeakingSetting.setOnClickListener { binding.focusPeakingToggle.performClick() }
        binding.focusPeakingToggle.setOnClickListener { camConfig.focusPeaking = binding.focusPeakingToggle.isChecked }

        // ZT Camera: hands-free shutter
        binding.motionPhotosToggle.isChecked = camConfig.motionPhotos
        binding.motionPhotosSetting.setOnClickListener { binding.motionPhotosToggle.performClick() }
        binding.motionPhotosToggle.setOnClickListener { camConfig.motionPhotos = binding.motionPhotosToggle.isChecked }
        binding.handShutterToggle.isChecked = camConfig.handShutter
        binding.handShutterSetting.setOnClickListener { binding.handShutterToggle.performClick() }
        binding.handShutterToggle.setOnClickListener { camConfig.handShutter = binding.handShutterToggle.isChecked }
        binding.clapShutterToggle.isChecked = camConfig.clapShutter
        binding.clapShutterSetting.setOnClickListener { binding.clapShutterToggle.performClick() }
        binding.clapShutterToggle.setOnClickListener {
            val on = binding.clapShutterToggle.isChecked
            if (on && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                binding.clapShutterToggle.isChecked = false
                micForClap.launch(android.Manifest.permission.RECORD_AUDIO)
            } else {
                camConfig.clapShutter = on
            }
        }

        // Account, language and about live in the app's other half (Flutter, on the shared
        // Zero-Trust core). Not offered from the lock screen: that screen needs the phone unlocked.
        val ztAppSetting = binding.ztAppSetting
        if (this is MoreSettingsSecure) {
            ztAppSetting.visibility = View.GONE
        } else {
            ztAppSetting.setOnClickListener { ZtApp.open(this) }
        }

        val gSwitch = binding.gyroscopeSettingSwitch
        gSwitch.isChecked = camConfig.gSuggestions
        gSwitch.setOnClickListener {
            camConfig.gSuggestions = gSwitch.isChecked
        }

        val gSetting = binding.gyroscopeSetting
        gSetting.setOnClickListener {
            gSwitch.performClick()
        }

        val csSwitch = binding.cameraSoundsSwitch
        csSwitch.isChecked = camConfig.enableCameraSounds
        csSwitch.setOnClickListener {
            camConfig.enableCameraSounds = csSwitch.isChecked
        }

        val csSetting = binding.cameraSoundsSetting
        csSetting.setOnClickListener {
            csSwitch.performClick()
        }

        val sIAPSetting = binding.saveImageAsPreviewSetting
        sIAPSetting.setOnClickListener {
            sIAPToggle.performClick()
        }

        val sVAPSetting = binding.saveVideoAsPreviewSetting
        sVAPSetting.setOnClickListener {
            sVAPToggle.performClick()
        }

        val sLS = binding.storageLocationSetting
        sLS.setOnClickListener {
            sLField.performClick()
        }

        // Every other row here acts on the control it holds. This one held a 36dp field and did
        // nothing, while still announcing itself as activatable.
        val pQSetting = binding.photoQualitySetting
        pQSetting.setOnClickListener {
            pQField.requestFocus()
            pQField.setSelection(pQField.text.length)
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(pQField, 0)
        }

        val zslSetting = binding.zslSetting
        if (camConfig.isZslSupported) {
            zslSetting.visibility = View.VISIBLE

            val zslToggle = binding.zslSettingToggle
            zslToggle.isChecked = camConfig.enableZsl
            zslToggle.setOnClickListener {
                camConfig.enableZsl = !camConfig.enableZsl
            }

            zslSetting.setOnClickListener {
                zslToggle.performClick()
            }
        }

        val highResSetting = binding.highestResSetting
        val highResToggle = binding.highestResSettingToggle
        highResToggle.isChecked = camConfig.selectHighestResolution

        highResToggle.setOnClickListener {
            camConfig.selectHighestResolution = !camConfig.selectHighestResolution
        }

        highResSetting.setOnClickListener {
            highResToggle.performClick()
        }

        if (!showStorageSettings) {
            binding.storageLocationSettings.visibility = View.GONE
        }

        binding.appBar.setNavigationOnClickListener {
            finish()
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val cutouts = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            v.setPadding(cutouts.left, 0, cutouts.right, systemBars.bottom)
            insets
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.appBar) { v, insets ->
            val cutouts = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            v.setPadding(cutouts.left, 0, cutouts.right, 0)
            insets
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {

        if (event.action == MotionEvent.ACTION_UP) {
            val v: View? = currentFocus
            if (v is EditText) {
                val outRect = Rect()
                v.getGlobalVisibleRect(outRect)
                if (!outRect.contains(event.rawX.toInt(), event.rawY.toInt())) {
                    clearFocus()
                    dumpData()
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private fun clearFocus() {
        val view = currentFocus
        if (view != null) {
            view.clearFocus()
            val imm: InputMethodManager =
                getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(view.windowToken, 0)
        }
    }

    override fun onPause() {
        // dispatchTouchEvent and onEditorAction only fire when the user taps outside the field
        // or presses the IME action key. Leaving the screen any other way (Back, gesture back,
        // the up arrow, Home, task switch) used to drop whatever had been typed, silently.
        // Commit here so that every exit path persists; a snackbar would be pointless on a
        // screen that is going away, so the invalid-value complaint is suppressed.
        // onCreate() can bail out before the views exist (no CamConfig in the intent) and the
        // lifecycle still runs through onPause, hence the initialization check.
        if (this::pQField.isInitialized) {
            dumpData(notifyOnInvalidValue = false)
        }
        super.onPause()
    }

    private fun dumpData(notifyOnInvalidValue: Boolean = true) {

        // Dump state of photo quality
        val quality = pQField.text.toString().toIntOrNull()
        // NumInputFilter keeps out-of-range values from being typed, but it cannot stop them being
        // deleted into place: the empty replacement it returns to reject an edit is the very edit a
        // deletion asks for, so deleting the leading digit of "10" leaves "0" behind. Committing
        // that made ImageCapture reject the quality and crash the next bind.
        if (quality == null || quality !in NumInputFilter.min..NumInputFilter.max) {
            // Revert back to the original value if invalid number was found
            pQField.setText(camConfig.photoQuality.toString())
            if (notifyOnInvalidValue) {
                showMessage(getString(R.string.invalid_photo_quality_value))
            }
        } else {
            camConfig.photoQuality = quality
        }
    }

    override fun onEditorAction(p0: TextView?, id: Int, p2: KeyEvent?): Boolean {
        return if (id == EditorInfo.IME_ACTION_DONE) {
            clearFocus()
            dumpData()
            true
        } else false
    }

    fun showMessage(msg: String) {
        snackBar.setText(msg)
        snackBar.show()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    companion object {
        private var camConfigId = 0L
        private var staticCamConfig: CamConfig? = null

        private const val INTENT_EXTRA_CAM_CONFIG_ID = "camConfig_id"

        fun start(caller: MainActivity) {
            val flavor = if (caller is SecureActivity) MoreSettingsSecure::class else MoreSettings::class
            Intent(caller, flavor.java).let {
                camConfigId += 1
                it.putExtra(INTENT_EXTRA_CAM_CONFIG_ID, camConfigId)
                staticCamConfig = caller.camConfig

                caller.startActivity(it)
            }
        }

        private fun obtainCamConfig(intent: Intent): CamConfig? {
            val camConfig = staticCamConfig
            if (camConfigId != intent.getLongExtra(INTENT_EXTRA_CAM_CONFIG_ID, -1)) {
                return null
            }
            return camConfig
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        if (isFinishing) {
            staticCamConfig = null
        }
    }
}
