package io.github.aiya000.onlystatusbar

import android.view.Surface

/** The edge of the screen, as it is being held, that the zone lies along. */
enum class ZoneEdge { Top, Left, Right }

/** Where the zone is on the screen as it is being held, in pixels from its top left corner. */
data class ZoneBounds(val x: Int, val y: Int, val width: Int, val height: Int)

/**
 * The edge that is at the top in portrait, for a display of [width] x [height] (as it is
 * being held) turned to [rotation]. In portrait, either way up, that is [ZoneEdge.Top].
 *
 * A display that is naturally landscape, as an unfolded one may be, has no rotation 0 to
 * call portrait; there it is ROTATION_270, which is what Android itself turns to.
 */
fun portraitTopEdge(rotation: Int, width: Int, height: Int): ZoneEdge {
    val sideways = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
    val naturallyPortrait = if (sideways) width > height else width <= height
    val portraitRotation = if (naturallyPortrait) Surface.ROTATION_0 else Surface.ROTATION_270
    return when ((rotation - portraitRotation).mod(4)) {
        1 -> ZoneEdge.Left
        3 -> ZoneEdge.Right
        else -> ZoneEdge.Top
    }
}

/**
 * The place on the device that the zone has in portrait, found again on a landscape screen
 * of [screenWidth] x [screenHeight] whose [edge] is the one at the top in portrait.
 */
fun HotZoneSettings.portraitPlaceInLandscape(
    edge: ZoneEdge,
    screenWidth: Int,
    screenHeight: Int,
    statusBarHeight: Int,
): ZoneBounds {
    // First as in portrait, where the width of the screen is what is now its height.
    val length = (screenHeight * widthPercent / 100).coerceAtLeast(1)
    val thickness = (statusBarHeight * heightPercent / 100).coerceAtLeast(1)
    val left = (screenHeight - length) / 2 + screenHeight * offsetPercent / 100
    val top = statusBarHeight * topOffsetPercent / 100

    return when (edge) {
        ZoneEdge.Top -> ZoneBounds(left, top, length, thickness)
        ZoneEdge.Left -> ZoneBounds(top, screenHeight - left - length, thickness, length)
        ZoneEdge.Right -> ZoneBounds(screenWidth - top - thickness, left, thickness, length)
    }
}
