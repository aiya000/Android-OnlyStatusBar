package io.github.aiya000.onlystatusbar

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.tan

/** The zone when it is being shown, translucent enough to aim with but not to hide anything. */
private const val HighlightColor = 0x555C6BC0

/**
 * The transparent strip that sits over the status bar and watches the finger.
 *
 * It has to consume the touches it sees -- a window either takes a touch or does not get
 * it at all -- so the gestures it swallows are handed back through [onSwipeDown], which
 * the service turns into the notification panel the user was reaching for.
 *
 * A sideways drag, when it is switched on, becomes a brightness slider: [onBrightnessDragStart]
 * once it is recognised, then [onBrightnessDrag] with how far the finger has gone since, as
 * a signed fraction of the screen width where positive means brighter.
 */
@SuppressLint("ViewConstructor")
class HotZoneView(
    context: Context,
    private val onLongPress: () -> Unit,
    private val onSwipeDown: () -> Unit,
    private val onBrightnessDragStart: () -> Unit,
    private val onBrightnessDrag: (Float) -> Unit,
) : View(context) {

    private var longPressMillis = HotZoneSettings().longPressMillis.toLong()
    private var swipeDownEnabled = true
    private var brightnessEnabled = false
    private var swipeRightBrightens = true

    /** tan of the steepest angle a drag may have and still be a brightness drag. */
    private var brightnessSlope = 1f

    /**
     * How far the finger may slide before the touch is no longer a long press. It also
     * decides when a downward drag becomes a pull on the notification panel, so that a
     * slip small enough to be ignored cannot open the panel either.
     */
    private var moveTolerancePx = dpToPx(HotZoneSettings().moveToleranceDp)

    private var downX = 0f
    private var downY = 0f

    /** Set once the gesture has been decided, so that a single touch fires at most one action. */
    private var decided = false

    /** Set when the touch has been decided as a brightness drag, which goes on reporting until the finger lifts. */
    private var adjustingBrightness = false

    /** Where the brightness drag was recognised, so that the slip before it does not count. */
    private var brightnessStartX = 0f

    private val longPress = Runnable {
        decided = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        onLongPress()
    }

    fun applySettings(settings: HotZoneSettings) {
        longPressMillis = settings.longPressMillis.toLong()
        moveTolerancePx = dpToPx(settings.moveToleranceDp)
        swipeDownEnabled = settings.swipeDownOpensShade
        brightnessEnabled = settings.swipeAdjustsBrightness
        swipeRightBrightens = settings.swipeRightBrightens
        brightnessSlope = tan(Math.toRadians(settings.brightnessSwipeAngle.toDouble())).toFloat()
        setBackgroundColor(if (settings.showZone) HighlightColor else Color.TRANSPARENT)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                decided = false
                adjustingBrightness = false
                postDelayed(longPress, longPressMillis)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (adjustingBrightness) {
                    val moved = (event.x - brightnessStartX) / resources.displayMetrics.widthPixels
                    onBrightnessDrag(if (swipeRightBrightens) moved else -moved)
                    return true
                }
                if (decided) return true
                val dx = event.x - downX
                val dy = event.y - downY
                // With the brightness drag on, the line between it and a pull on the panel
                // is the angle the user chose rather than the diagonal.
                val sideways = if (brightnessEnabled) abs(dy) <= abs(dx) * brightnessSlope else abs(dy) <= abs(dx)
                if (dy > moveTolerancePx && !sideways) {
                    // A pull towards the notification panel. It can no longer reach the
                    // status bar, so open the panel outright.
                    removeCallbacks(longPress)
                    decided = true
                    if (swipeDownEnabled) onSwipeDown()
                } else if (brightnessEnabled && abs(dx) > moveTolerancePx && sideways) {
                    // A sideways drag. From here on the finger is a brightness slider.
                    removeCallbacks(longPress)
                    decided = true
                    adjustingBrightness = true
                    brightnessStartX = event.x
                    onBrightnessDragStart()
                } else if (abs(dx) > moveTolerancePx || abs(dy) > moveTolerancePx) {
                    // Moved off in some other direction; this is not a long press any more.
                    removeCallbacks(longPress)
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                adjustingBrightness = false
                return true
            }
        }
        return true
    }

    private fun dpToPx(dp: Int): Float = dp * resources.displayMetrics.density

    override fun onDetachedFromWindow() {
        removeCallbacks(longPress)
        super.onDetachedFromWindow()
    }
}
