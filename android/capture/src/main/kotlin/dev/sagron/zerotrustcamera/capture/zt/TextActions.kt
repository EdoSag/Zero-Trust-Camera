package dev.sagron.zerotrustcamera.capture.zt

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.ContactsContract
import android.widget.Toast
import dev.sagron.zerotrustcamera.capture.R

/**
 * What can be done with text read from a scan, beyond copying it: add a business card to the
 * contacts (ZT Contacts first), or translate it.
 *
 * Translation is handed to a translator app already on the phone (Android's "translate" action,
 * or its text-selection "process text" action), so nothing leaves the phone through ZT Camera.
 * An offline translator such as an on-device one keeps it on the phone end to end.
 */
object TextActions {
    fun addContact(ctx: Context, card: CardMath.Card) {
        val i = Intent(ContactsContract.Intents.Insert.ACTION).setType(ContactsContract.RawContacts.CONTENT_TYPE)
        card.name?.let { i.putExtra(ContactsContract.Intents.Insert.NAME, it) }
        card.phones.getOrNull(0)?.let { i.putExtra(ContactsContract.Intents.Insert.PHONE, it) }
        card.phones.getOrNull(1)?.let { i.putExtra(ContactsContract.Intents.Insert.SECONDARY_PHONE, it) }
        card.phones.getOrNull(2)?.let { i.putExtra(ContactsContract.Intents.Insert.TERTIARY_PHONE, it) }
        card.emails.getOrNull(0)?.let { i.putExtra(ContactsContract.Intents.Insert.EMAIL, it) }
        card.emails.getOrNull(1)?.let { i.putExtra(ContactsContract.Intents.Insert.SECONDARY_EMAIL, it) }
        card.company?.let { i.putExtra(ContactsContract.Intents.Insert.COMPANY, it) }
        card.title?.let { i.putExtra(ContactsContract.Intents.Insert.JOB_TITLE, it) }
        card.website?.let { i.putExtra(ContactsContract.Intents.Insert.NOTES, it) }
        start(ctx, ScanSheet.preferZt(ctx, i, "contacts"))
    }

    fun canTranslate(ctx: Context): Boolean = translateIntent(ctx, "x") != null

    fun translate(ctx: Context, text: String) {
        val i = translateIntent(ctx, text) ?: return
        start(ctx, i)
    }

    private fun translateIntent(ctx: Context, text: String): Intent? {
        val pm = ctx.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val t = Intent(Intent.ACTION_TRANSLATE).putExtra(Intent.EXTRA_TEXT, text)
            if (t.resolveActivity(pm) != null) return t
        }
        // Translators that only offer themselves in the text-selection menu.
        val process = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")
            .putExtra(Intent.EXTRA_PROCESS_TEXT, text)
            .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        val found = pm.queryIntentActivities(process, PackageManager.MATCH_DEFAULT_ONLY)
            .firstOrNull { r ->
                val label = r.loadLabel(pm).toString().lowercase()
                label.contains("translat") || label.contains("תרגום") || label.contains("תרגם")
            } ?: return null
        return process.setClassName(found.activityInfo.packageName, found.activityInfo.name)
    }

    private fun start(ctx: Context, i: Intent) {
        try {
            ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, R.string.doc_no_app, Toast.LENGTH_SHORT).show()
        } catch (e: SecurityException) {
            Toast.makeText(ctx, R.string.doc_no_app, Toast.LENGTH_SHORT).show()
        }
    }
}
