package xyz.draumaz.hearth.ui.components

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Build
import android.view.Display
import android.view.View
import android.view.ViewParent
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import java.util.function.Consumer

/**
 * HDR for things that glow (a lit bulb): on a display with HDR headroom (Android 14+), a window
 * switches to HDR while something in it asks for it (per window: a bottom sheet has its own), and [Hdr.headroom] follows how many times brighter
 * than SDR white the display can show right now. That ramps up over a moment after the switch,
 * so a glow brightens smoothly. Elsewhere the headroom stays 1 and nothing changes.
 */
class Hdr internal constructor(private val activity: Activity?) {
    private val ratio = mutableFloatStateOf(1f)
    private val requests = HashMap<Window, Int>()
    /** Per window, what each requester wants, as a fraction of the display's headroom. */
    private val wants = HashMap<Window, HashMap<Any, Float>>()

    /**
     * Android 15+ lets a window ask for just so much headroom, which the display then eases
     * to: an HDR request can start at none and grow with a level, instead of the whole screen
     * shifting the moment HDR switches on.
     */
    val graded: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM

    /** Read it in draw, so a ramping display costs no recomposition. */
    val headroom: State<Float> get() = ratio

    val supported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && activity?.display?.isHdrSdrRatioAvailable == true

    internal fun acquire(window: Window) {
        val n = requests[window] ?: 0
        requests[window] = n + 1
        if (n == 0) window.colorMode = ActivityInfo.COLOR_MODE_HDR
    }

    internal fun release(window: Window) {
        val n = (requests[window] ?: return) - 1
        if (n > 0) { requests[window] = n; return }
        requests.remove(window)
        wants.remove(window)
        window.colorMode = ActivityInfo.COLOR_MODE_DEFAULT
    }

    /** Sets [who]'s share (0–1) of the headroom [window] asks for; the window asks for the most wanted. */
    internal fun want(window: Window, who: Any, fraction: Float?) {
        if (!graded) return
        val map = wants.getOrPut(window) { HashMap() }
        if (fraction == null) map.remove(who) else map[who] = fraction.coerceIn(0f, 1f)
        val top = map.values.maxOrNull() ?: 0f
        // The most this display can show (Android 16+); before that, the cap we'd use anyway.
        val most = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            activity?.display?.highestHdrSdrRatio?.coerceIn(1f, MaxBoost) ?: MaxBoost
        } else MaxBoost
        // 1 is "no headroom" (HDR on, looking just like SDR); 0 would mean "the system's choice".
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.desiredHdrHeadroom = 1f + (most - 1f) * top
        }
    }

    /** The window [view] draws in: a dialog's (a bottom sheet's) if it's in one, else the activity's. */
    internal fun windowOf(view: View): Window? {
        var v: ViewParent? = view.parent
        while (v != null) {
            if (v is DialogWindowProvider) return v.window
            v = v.parent
        }
        return activity?.window
    }

    internal fun update(display: Display) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        ratio.floatValue = if (display.isHdrSdrRatioAvailable) display.hdrSdrRatio.coerceIn(1f, MaxBoost) else 1f
    }
}

val LocalHdr = staticCompositionLocalOf { Hdr(null) }

/** Provides [LocalHdr] for [activity]'s window, following its display's headroom while composed. */
@Composable
fun ProvideHdr(activity: Activity, content: @Composable () -> Unit) {
    val hdr = remember(activity) { Hdr(activity) }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        DisposableEffect(activity) {
            val display = activity.display
            val listener = Consumer<Display> { hdr.update(it) }
            if (display != null && display.isHdrSdrRatioAvailable) {
                hdr.update(display)
                display.registerHdrSdrRatioChangedListener(activity.mainExecutor, listener)
            }
            onDispose { if (display != null && display.isHdrSdrRatioAvailable) display.unregisterHdrSdrRatioChangedListener(listener) }
        }
    }
    CompositionLocalProvider(LocalHdr provides hdr, content = content)
}

/**
 * Asks for HDR in proportion to [level] (0–1, read outside composition, so a dragged slider
 * recomposes nothing) while this is on screen; returns the headroom to brighten with.
 *
 * Where the request can be graded ([Hdr.graded], Android 15+), HDR goes on with the level and
 * the display's headroom follows it smoothly from none at 0 to all of it at 1. On Android 14 it
 * can only be on or off, so it switches on past [legacyFrom] as before.
 */
@Composable
fun rememberHdrHeadroom(legacyFrom: Float = 0.5f, level: () -> Float): State<Float> {
    val hdr = LocalHdr.current
    val view = LocalView.current
    val currentLevel by rememberUpdatedState(level)
    val want by remember(hdr) { derivedStateOf { currentLevel().let { if (hdr.graded) it > 0.005f else it >= legacyFrom } } }
    if (want && hdr.supported) {
        val token = remember { Any() }
        DisposableEffect(hdr, view) {
            val window = hdr.windowOf(view)
            window?.let(hdr::acquire)
            onDispose { window?.let { hdr.want(it, token, null); hdr.release(it) } }
        }
        if (hdr.graded) LaunchedEffect(hdr, view) {
            val window = hdr.windowOf(view) ?: return@LaunchedEffect
            snapshotFlow { currentLevel().coerceIn(0f, 1f) }.collect { hdr.want(window, token, it) }
        }
    }
    return hdr.headroom
}

/**
 * [this] made [boost] times brighter in linear light, past SDR white where the display allows.
 * Extended-range colours survive Compose's solid fills (Paint.setColor(long), Android 10+).
 */
fun Color.brighter(boost: Float): Color {
    if (boost <= 1.001f) return this
    val linear = convert(ColorSpaces.LinearExtendedSrgb)
    val b = boost.coerceAtMost(MaxBoost)
    return Color(linear.red * b, linear.green * b, linear.blue * b, alpha, ColorSpaces.LinearExtendedSrgb)
}

/** Linear extended sRGB tops out at 7.5; well past what any phone panel shows anyway. */
private const val MaxBoost = 7f
