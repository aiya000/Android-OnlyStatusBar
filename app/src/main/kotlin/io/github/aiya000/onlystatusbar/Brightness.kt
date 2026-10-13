package io.github.aiya000.onlystatusbar

import android.content.Context
import android.provider.Settings
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The range `Settings.System.SCREEN_BRIGHTNESS` is defined over. 0 is avoided: on some devices it turns the backlight off. */
private const val MinBrightness = 1
private const val MaxBrightness = 255

/**
 * Whether the user has let this app change system settings. Brightness is one of them, and
 * the permission is granted on a screen of its own rather than by a dialog.
 */
fun Context.canWriteBrightness(): Boolean = Settings.System.canWrite(this)

/**
 * The screen brightness as a level from 0 to 1 that the eye sees as even steps.
 *
 * The raw setting is linear in light, and the eye is not: a drag measured against it would
 * spend most of its length on the bright end. Its square root is close enough to how
 * brightness is perceived to make a drag feel the same all the way along.
 */
fun Context.readBrightnessLevel(): Float {
    val raw = runCatching {
        Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS)
    }.getOrDefault(MaxBrightness / 2)
    val linear = (raw - MinBrightness).toFloat() / (MaxBrightness - MinBrightness)
    return sqrt(linear.coerceIn(0f, 1f))
}

/**
 * Turns adaptive brightness off. With it on, the value [writeBrightnessLevel] writes is
 * remembered but not shown -- One UI keeps the screen at its own adaptive level, and only
 * the system's slider, through an API apps cannot use, can correct it. Called once when a
 * drag starts, not on every step of it.
 */
fun Context.disableAdaptiveBrightness() {
    if (!canWriteBrightness()) return
    runCatching {
        Settings.System.putInt(
            contentResolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
        )
    }
}

/** Sets the brightness to [level] (see [readBrightnessLevel]). */
fun Context.writeBrightnessLevel(level: Float) {
    if (!canWriteBrightness()) return
    val clamped = level.coerceIn(0f, 1f)
    val raw = MinBrightness + (clamped * clamped * (MaxBrightness - MinBrightness)).roundToInt()
    runCatching { Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, raw) }
}
