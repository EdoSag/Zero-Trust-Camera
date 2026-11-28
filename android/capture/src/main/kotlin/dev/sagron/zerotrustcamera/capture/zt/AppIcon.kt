package dev.sagron.zerotrustcamera.capture.zt

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * The launcher icon: ZT Camera's own, or a plain Calculator or Notes icon and name, so the
 * camera and its vault are less obvious on the home screen. Each is an activity-alias of the
 * camera in the manifest; exactly one is on. The app opens the same way whichever is shown.
 */
object AppIcon {
    const val DEFAULT = "default"
    const val CALCULATOR = "calculator"
    const val NOTES = "notes"

    private val aliases = linkedMapOf(
        DEFAULT to "LauncherDefault",
        CALCULATOR to "LauncherCalculator",
        NOTES to "LauncherNotes",
    )

    private fun component(ctx: Context, alias: String) =
        ComponentName(ctx.packageName, "dev.sagron.zerotrustcamera.capture.zt.$alias")

    /** The icon on now. */
    fun current(ctx: Context): String {
        val pm = ctx.packageManager
        for ((name, alias) in aliases) {
            val state = pm.getComponentEnabledSetting(component(ctx, alias))
            val on = when (state) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> name == DEFAULT
                else -> false
            }
            if (on) return name
        }
        return DEFAULT
    }

    /** Shows [name]'s icon and hides the others. Unknown names mean ZT Camera's own. */
    fun set(ctx: Context, name: String) {
        val want = if (name in aliases) name else DEFAULT
        val pm = ctx.packageManager
        // The new one first, so there is never a moment with no icon at all.
        val order = aliases.keys.sortedBy { if (it == want) 0 else 1 }
        for (key in order) {
            pm.setComponentEnabledSetting(
                component(ctx, aliases.getValue(key)),
                if (key == want) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
