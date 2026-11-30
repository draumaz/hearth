package xyz.draumaz.hearth.ui.components

import android.annotation.SuppressLint
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView

/**
 * The app's haptic vocabulary. The everyday ones go through Compose's [HapticFeedback] (which
 * maps them to the best constant each API level has); the expressive ones are
 * VibrationEffect compositions, played as touch feedback so they follow the system's
 * touch-vibration setting, as Lexeme's heavy click does. Devices without rich primitives get
 * the nearest predefined effect instead.
 *
 * - [tick]: a slider crossing a step. Light enough to fire every few percent.
 * - [toggle]: a tile switching, a crisper click for on than for off.
 * - [notch]: a slider settling into a detent (25, 50, 75 %): a firm, crisp click.
 * - [thud]: hitting the end of a slider's travel.
 * - [press]: holding an entity tile to open its controls: the nav pill's tap, so the two
 *   read as the same kind of "go there".
 * - [rise]: a long press picking up a tile to move or opening a camera's menu, swelling up
 *   under the finger.
 * - [spin]: a scene or script firing, a little whirl.
 * - [reject]: an action Home Assistant refused.
 */
@Stable
class Haptics internal constructor(private val view: View, private val compose: HapticFeedback) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        view.context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        view.context.getSystemService(Vibrator::class.java)
    }

    // Every caller passes Composition.PRIMITIVE_* constants; lint can't follow them through the vararg.
    @SuppressLint("WrongConstant")
    private fun supports(vararg primitives: Int): Boolean =
        vibrator?.hasVibrator() == true && vibrator.areAllPrimitivesSupported(*primitives)

    private val thudEffect: VibrationEffect by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supports(VibrationEffect.Composition.PRIMITIVE_THUD)) {
            VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.8f).compose()
        } else if (supports(VibrationEffect.Composition.PRIMITIVE_CLICK)) {
            VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1f).compose()
        } else {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
        }
    }

    private val notchEffect: VibrationEffect by lazy {
        if (supports(VibrationEffect.Composition.PRIMITIVE_CLICK)) {
            VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1f).compose()
        } else {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
        }
    }

    private val riseEffect: VibrationEffect by lazy {
        if (supports(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, VibrationEffect.Composition.PRIMITIVE_CLICK)) {
            VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.6f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.7f, 20)
                .compose()
        } else {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
        }
    }

    private val spinEffect: VibrationEffect by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supports(VibrationEffect.Composition.PRIMITIVE_SPIN)) {
            VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, 0.7f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.6f, 30)
                .compose()
        } else if (supports(VibrationEffect.Composition.PRIMITIVE_TICK)) {
            VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.5f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.8f, 40)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1f, 40)
                .compose()
        } else {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK)
        }
    }

    private fun play(effect: VibrationEffect, fallback: HapticFeedbackType) {
        if (!view.isHapticFeedbackEnabled) return
        val v = vibrator
        when {
            v == null || !v.hasVibrator() -> compose.performHapticFeedback(fallback)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            else -> v.vibrate(effect)
        }
    }

    fun tick() = compose.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
    fun tap() = compose.performHapticFeedback(HapticFeedbackType.ContextClick)
    fun toggle(on: Boolean) =
        compose.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
    fun confirm() = compose.performHapticFeedback(HapticFeedbackType.Confirm)
    fun reject() = compose.performHapticFeedback(HapticFeedbackType.Reject)
    fun notch() = play(notchEffect, HapticFeedbackType.Confirm)
    fun thud() = play(thudEffect, HapticFeedbackType.LongPress)
    fun press() = compose.performHapticFeedback(HapticFeedbackType.KeyboardTap)
    fun rise() = play(riseEffect, HapticFeedbackType.LongPress)
    fun spin() = play(spinEffect, HapticFeedbackType.Confirm)
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    val compose = LocalHapticFeedback.current
    return remember(view, compose) { Haptics(view, compose) }
}
