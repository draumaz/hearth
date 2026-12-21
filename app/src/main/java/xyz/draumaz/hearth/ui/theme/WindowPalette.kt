package xyz.draumaz.hearth.ui.theme

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.core.content.edit
import androidx.core.graphics.drawable.toDrawable
import xyz.draumaz.hearth.R

/**
 * Keeps what a window shows before Compose's first frame (its background, and the splash
 * screen) in the palette the app is about to draw in, so opening Hearth (or its Quick Settings
 * panel) doesn't flash the wrong colours for a moment.
 *
 * The theme defaults to wallpaper colours; whether the user turned them off lives in DataStore,
 * which can't be read before the first frame, so a plain preference mirrors that one switch.
 */
object WindowPalette {
    private const val Prefs = "hearth_window"
    private const val KeyDynamic = "dynamic_color"

    /** Wallpaper colours, as last known (on until the user turns them off; never below 12). */
    fun dynamic(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.getSharedPreferences(Prefs, Context.MODE_PRIVATE).getBoolean(KeyDynamic, true)

    /** Call before super.onCreate: picks the window theme for the palette last chosen. */
    fun applyTheme(activity: Activity) {
        if (!dynamic(activity)) activity.setTheme(R.style.Theme_Hearth_Warm)
    }

    /**
     * The settings say [dynamic]: remember it for the next window, repaint this one's
     * background to match, and (13+) set the splash the launcher shows next time.
     */
    fun update(activity: Activity, dynamic: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val prefs = activity.getSharedPreferences(Prefs, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KeyDynamic, true) != dynamic) prefs.edit { putBoolean(KeyDynamic, dynamic) }
        activity.window.setBackgroundDrawable(
            activity.getColor(if (dynamic) R.color.hearth_window_dynamic else R.color.hearth_window_warm).toDrawable()
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.splashScreen.setSplashScreenTheme(if (dynamic) R.style.Theme_Hearth else R.style.Theme_Hearth_Warm)
        }
    }
}
