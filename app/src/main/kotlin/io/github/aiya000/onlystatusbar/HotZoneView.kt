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
 *
 * On a side [edge] everything is turned along with the zone: "sideways" is along the strip.
 */
@SuppressLint("ViewConstructor")
class HotZoneView(
    context: Context,
    private val onLongPress: () -> Unit,
    private val onSwipeDown: () -> Unit,
    private val onBrightnessDragStart: () -> Unit,
    private val onBrightnessDrag: (Float) -> Unit,
) : View(context) {

    /** The edge of the screen the zone lies along. */
    var edge = ZoneEdge.Top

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

    private var downAlong = 0f
    private var downInward = 0f

    /** Set once the gesture has been decided, so that a single touch fires at most one action. */
    private var decided = false

    /** Set when the touch has been decided as a brightness drag, which goes on reporting until the finger lifts. */
    private var adjustingBrightness = false

    /** Where the brightness drag was recognised, so that the slip before it does not count. */
    private var brightnessStartAlong = 0f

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
        // The touch as portrait would have it: rightwards along the strip, and away from
        // the edge of the screen.
        val along = when (edge) {
            ZoneEdge.Top -> event.x
            ZoneEdge.Left -> -event.y
            ZoneEdge.Right -> event.y
        }
        val inward = when (edge) {
            ZoneEdge.Top -> event.y
            ZoneEdge.Left -> event.x
            ZoneEdge.Right -> -event.x
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downAlong = along
                downInward = inward
                decided = false
                adjustingBrightness = false
                postDelayed(longPress, longPressMillis)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (adjustingBrightness) {
                    val metrics = resources.displayMetrics
                    val range = if (edge == ZoneEdge.Top) metrics.widthPixels else metrics.heightPixels
                    val moved = (along - brightnessStartAlong) / range
                    onBrightnessDrag(if (swipeRightBrightens) moved else -moved)
                    return true
                }
                if (decided) return true
                val dx = along - downAlong
                val dy = inward - downInward
                // With the brightness drag on, the line between it and a pull on the panel
                // is the angle the user chose rather than the diagonal.
                val sideways = if (brightnessEnabled) abs(dy) <= abs(dx) * brightnessSlope else abs(dy) <= abs(dx)
                if (dy > moveTolerancePx && !sideways) {
                    // A pull towards the notification panel. It can no longer reach the
                    // status bar, so open the panel outright.
                    removeCallbacks(longPress)
                    decided = true
                    // From a side edge it was no pull on the panel, but the back gesture.
                    if (swipeDownEnabled && edge == ZoneEdge.Top) onSwipeDown()
                } else if (brightnessEnabled && abs(dx) > moveTolerancePx && sideways) {
                    // A sideways drag. From here on the finger is a brightness slider.
                    removeCallbacks(longPress)
                    decided = true
                    adjustingBrightness = true
                    brightnessStartAlong = along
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
