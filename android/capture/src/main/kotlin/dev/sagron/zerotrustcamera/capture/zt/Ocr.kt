package dev.sagron.zerotrustcamera.capture.zt

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

/**
 * Reading text from pictures, on the phone, with Tesseract. The language files ship inside the
 * app (assets/tessdata, fetched at build time by tool/fetch_tessdata.sh): nothing is downloaded
 * on the phone, and pictures never leave it. They are copied out once, because Tesseract reads from a folder.
 */
object Ocr {
    private const val TAG = "Ocr"
    private val lock = Any()

    /** The languages in the app, e.g. "eng+heb", or null when none were bundled. */
    fun languages(ctx: Context): String? {
        val files = ctx.assets.list("tessdata").orEmpty().filter { it.endsWith(".traineddata") }
        if (files.isEmpty()) return null
        // English first: it reads digits and Latin letters inside Hebrew text best.
        return files.map { it.removeSuffix(".traineddata") }.sortedBy { if (it == "eng") 0 else 1 }
            .joinToString("+")
    }

    private fun dataDir(ctx: Context): File? {
        val root = File(ctx.noBackupFilesDir, "ocr")
        val dir = File(root, "tessdata").apply { mkdirs() }
        val names = ctx.assets.list("tessdata").orEmpty().filter { it.endsWith(".traineddata") }
        if (names.isEmpty()) return null
        // Copied again after each app update, in case the files changed.
        val stamp = File(root, "stamp")
        val version = ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime.toString()
        if (stamp.takeIf { it.exists() }?.readText() != version || names.any { !File(dir, it).exists() }) {
            dir.listFiles()?.forEach { it.delete() }
            for (name in names) {
                val part = File(dir, "$name.part")
                ctx.assets.open("tessdata/$name").use { input -> part.outputStream().use { input.copyTo(it) } }
                part.renameTo(File(dir, name))
            }
            stamp.writeText(version)
        }
        return root
    }

    /** The text in [bitmap], or null when it can't be read. Slow: never on the main thread. */
    fun read(ctx: Context, bitmap: Bitmap): String? = synchronized(lock) {
        val langs = languages(ctx) ?: return null
        val root = dataDir(ctx) ?: return null
        val tess = TessBaseAPI()
        try {
            if (!tess.init(root.path, langs)) return null
            tess.setImage(bitmap)
            tess.getUTF8Text()?.trim()?.takeIf { it.isNotEmpty() }
        } catch (e: Exception) {
            Log.w(TAG, "read", e)
            null
        } finally {
            tess.recycle()
        }
    }

    /** A word read in a picture: its text, its box in pixels, and which line it is on. */
    data class Word(val text: String, val box: android.graphics.Rect, val line: Int)

    /**
     * The words in [bitmap] with their boxes, read as scattered text (signs, plates) in English
     * letters and digits only. Null when the text couldn't be read at all (no language files,
     * Tesseract failed), so a caller that must not miss text can tell that from "no words".
     * Slow: never on the main thread.
     */
    fun words(ctx: Context, bitmap: Bitmap): List<Word>? = synchronized(lock) {
        val root = dataDir(ctx) ?: return null
        if (languages(ctx)?.split('+')?.contains("eng") != true) return null
        val tess = TessBaseAPI()
        try {
            if (!tess.init(root.path, "eng")) return null
            tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT
            tess.setImage(bitmap)
            tess.getUTF8Text() // runs the recognition the iterator walks
            val lines = boxes(tess, TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
            boxes(tess, TessBaseAPI.PageIteratorLevel.RIL_WORD).map { (text, box) ->
                // The line a word is on: the one holding its middle.
                val line = lines.indexOfFirst { it.second.contains(box.centerX(), box.centerY()) }
                Word(text, box, if (line >= 0) line else lines.size + box.top)
            }
        } catch (e: Exception) {
            Log.w(TAG, "words", e)
            null
        } finally {
            tess.recycle()
        }
    }

    private fun boxes(tess: TessBaseAPI, level: Int): List<Pair<String, android.graphics.Rect>> {
        val it = tess.resultIterator ?: return emptyList()
        val out = ArrayList<Pair<String, android.graphics.Rect>>()
        try {
            it.begin()
            do {
                val text = it.getUTF8Text(level)?.trim()
                val box = it.getBoundingRect(level)
                if (!text.isNullOrEmpty() && box != null) out.add(text to box)
            } while (it.next(level))
        } finally {
            it.delete()
        }
        return out
    }
}
