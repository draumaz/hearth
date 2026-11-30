package xyz.draumaz.hearth.ui.components

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Build
import android.view.Display
import android.view.View
import android.view.ViewParent
import android.view.Window
import androidx.compose.runtime.Composable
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
        window.colorMode = ActivityInfo.COLOR_MODE_DEFAULT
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
 * Asks for HDR while [wanted] (read in composition, so derive it from a level only through a
 * threshold) is true and this is on screen; returns the headroom to brighten with.
 */
@Composable
fun rememberHdrHeadroom(wanted: () -> Boolean): State<Float> {
    val hdr = LocalHdr.current
    val view = LocalView.current
    val want by remember { derivedStateOf(wanted) }
    if (want && hdr.supported) {
        DisposableEffect(hdr, view) {
            val window = hdr.windowOf(view)
            window?.let(hdr::acquire)
            onDispose { window?.let(hdr::release) }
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
