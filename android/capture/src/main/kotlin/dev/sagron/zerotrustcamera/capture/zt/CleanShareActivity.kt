package dev.sagron.zerotrustcamera.capture.zt

import android.content.ClipData
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dev.sagron.zerotrustcamera.capture.R
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * "Clean and share": shows up in every app's share sheet for photos and videos. It makes copies
 * with no place, time or phone details and shares those instead, or keeps the items in the
 * Private vault. The originals are never changed.
 */
class CleanShareActivity : ZtBaseActivity() {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** Whether faces and number plates in photos are blurred in the copies. Remembered. */
    @Volatile
    private var blur = false
    @Volatile
    private var blurred = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Rotation doesn't recreate this screen (see the manifest). If Android recreates it anyway
        // (it was killed in the background), the shared items are gone: close rather than sit
        // there empty.
        if (savedInstanceState != null) {
            finish()
            return
        }
        val uris = incoming()
        if (uris.isEmpty()) {
            finish()
            return
        }
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        blur = prefs.getBoolean(KEY_BLUR, false)
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.clean_share_title)
            .setMessage(R.string.clean_share_message)
            .setPositiveButton(R.string.clean_share_send) { _, _ -> clean(uris) }
            .setOnCancelListener { finish() }
        if (uris.any { contentResolver.getType(it)?.startsWith("image/") == true }) {
            val pad = (resources.displayMetrics.density * 20).toInt()
            val box = android.widget.CheckBox(this).apply {
                setText(R.string.clean_share_blur)
                isChecked = blur
                setOnCheckedChangeListener { _, on ->
                    blur = on
                    prefs.edit().putBoolean(KEY_BLUR, on).apply()
                }
            }
            dialog.setView(android.widget.FrameLayout(this).apply {
                setPadding(pad, pad / 2, pad, 0)
                addView(box)
            })
        }
        if (VaultKeys.isSetUp(this)) {
            dialog.setNeutralButton(R.string.clean_share_to_vault) { _, _ -> keep(uris) }
        }
        // One photo can be cropped, or have faces and other things hidden, before it goes.
        val single = uris.singleOrNull()
        if (single != null && contentResolver.getType(single)?.startsWith("image/") == true) {
            dialog.setNegativeButton(R.string.clean_share_edit) { _, _ ->
                PhotoEditActivity.openForShare(this, single)
                finish()
            }
        }
        dialog.show()
    }

    private fun incoming(): List<Uri> = when (intent?.action) {
        Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE ->
            IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) ?: emptyList()
        else -> emptyList()
    }.filter { it.scheme == "content" } // never a file path into this app's own storage

    private fun clean(uris: List<Uri>) {
        Toast.makeText(this, R.string.clean_share_working, Toast.LENGTH_SHORT).show()
        val ctx = applicationContext
        io.execute {
            // Copies from earlier shares are wiped once the app they went to has had time to read them.
            VaultTransfer.clearShared(ctx, olderThanMs = 60 * 60 * 1000L)
            val done = uris.mapNotNull { cleanOne(it) }
            main.post {
                if (blurred > 0) {
                    Toast.makeText(ctx, resources.getQuantityString(R.plurals.clean_share_blurred, blurred, blurred),
                        Toast.LENGTH_SHORT).show()
                }
                share(done, uris.size - done.size)
            }
        }
    }

    private fun cleanOne(uri: Uri): Pair<File, String>? {
        val resolver = contentResolver
        val mime = resolver.getType(uri) ?: return null
        val base = File(VaultTransfer.shareDir(this), "ZT_" + VaultTransfer.randomName())
        return try {
            when {
                mime.startsWith("image/") && blur -> blurredCopy(uri, base) ?: cleanImage(uri, mime, base)
                mime.startsWith("image/") -> cleanImage(uri, mime, base)
                mime in MediaCleaner.VIDEO_TYPES -> {
                    val out = File(base.path + "." + MediaCleaner.videoExtension(mime))
                    try {
                        resolver.openInputStream(uri)!!.use { input -> FileOutputStream(out).use { input.copyTo(it) } }
                        MediaCleaner.cleanVideo(out)
                    } catch (e: Exception) {
                        VaultStore.wipe(out)
                        throw e
                    }
                    out to mime
                }
                else -> null
            }
        } catch (e: Exception) {
            Log.w(TAG, "clean", e)
            null
        } catch (e: OutOfMemoryError) {
            // Left out rather than crashing the share.
            Log.w(TAG, "clean", e)
            null
        }
    }

    private fun cleanImage(uri: Uri, mime: String, base: File): Pair<File, String> {
        val bytes = contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        try {
            return MediaCleaner.cleanImage(bytes, mime, base)
        } finally {
            bytes.fill(0)
        }
    }

    /**
     * A copy with faces and number plates under a mosaic, redrawn as a JPEG (so it carries no
     * details at all). Null when nothing was found: the photo then goes as a plain clean copy,
     * pixels unchanged. Throws when a detector could not run, so the photo is left out rather
     * than shared without the blur that was asked for. Decoded at most [MAX_BLUR_SIDE] pixels on
     * its longer side, so a 50-megapixel photo can't run the app out of memory.
     */
    private fun blurredCopy(uri: Uri, base: File): Pair<File, String>? {
        val photo = android.graphics.ImageDecoder.decodeBitmap(
            android.graphics.ImageDecoder.createSource(contentResolver, uri)
        ) { d, info, _ ->
            d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val long = maxOf(w, h)
            if (long > MAX_BLUR_SIDE) {
                d.setTargetSize(
                    maxOf(1, (w.toLong() * MAX_BLUR_SIDE / long).toInt()),
                    maxOf(1, (h.toLong() * MAX_BLUR_SIDE / long).toInt()),
                )
            }
        }
        try {
            val found = Redact.find(this, photo)
            check(found.complete) { "a face or plate detector could not run" }
            val boxes = found.all
            if (boxes.isEmpty()) return null
            val out = Redact.blur(photo, boxes)
            val file = File(base.path + ".jpg")
            try {
                FileOutputStream(file).use { out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, it) }
            } finally {
                out.recycle()
            }
            blurred += boxes.size
            return file to "image/jpeg"
        } finally {
            photo.recycle()
        }
    }

    private fun share(files: List<Pair<File, String>>, skipped: Int) {
        if (isFinishing || isDestroyed) return
        if (files.isEmpty()) {
            Toast.makeText(this, R.string.clean_share_none, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        if (skipped > 0) {
            Toast.makeText(this, getString(R.string.clean_share_skipped, skipped), Toast.LENGTH_LONG).show()
        }
        val uris = files.map { FileProvider.getUriForFile(this, "$packageName.vaultshare", it.first) }
        val types = files.map { it.second }
        val type = when {
            types.distinct().size == 1 -> types[0]
            types.all { it.startsWith("image/") } -> "image/*"
            types.all { it.startsWith("video/") } -> "video/*"
            else -> "*/*"
        }
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        send.type = type
        send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(send, null)
            // Not back to this screen again.
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(this, CleanShareActivity::class.java)))
        startActivity(chooser)
        finish()
    }

    private fun keep(uris: List<Uri>) {
        val ctx = applicationContext
        val pub = VaultKeys.publicKey(ctx)
        if (pub == null) {
            finish()
            return
        }
        io.execute {
            val added = uris.count { VaultTransfer.import(ctx, pub, it) }
            main.post {
                Toast.makeText(ctx, if (added > 0) getString(R.string.clean_share_added_to_vault)
                    else getString(R.string.clean_share_none), Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdown()
    }

    private companion object {
        const val TAG = "CleanShare"
        const val PREFS = "zt_clean_share"
        const val KEY_BLUR = "blur_faces_plates"
        const val MAX_BLUR_SIDE = 4096
    }
}
