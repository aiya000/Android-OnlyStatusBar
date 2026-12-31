package io.github.aiya000.onlystatusbar

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import androidx.core.content.edit

private const val PreferencesName = "only_screenshot"

private const val WidthPercentKey = "zone_width_percent"
private const val HeightPercentKey = "zone_height_percent"
private const val OffsetPercentKey = "zone_offset_percent"
private const val TopOffsetPercentKey = "zone_top_offset_percent"
private const val LongPressMillisKey = "long_press_millis"
private const val MoveToleranceDpKey = "move_tolerance_dp"
private const val ShowZoneKey = "show_zone"
private const val SwipeDownOpensShadeKey = "swipe_down_opens_shade"
private const val CaptureModeKey = "capture_mode"
private const val SwipeAdjustsBrightnessKey = "swipe_adjusts_brightness"
private const val SwipeRightBrightensKey = "swipe_right_brightens"
private const val BrightnessSwipeAngleKey = "brightness_swipe_angle"
private const val KeepPlaceInLandscapeKey = "keep_place_in_landscape"
private const val LandscapeOnlyInAppsKey = "landscape_only_in_apps"
private const val LandscapeAppsKey = "landscape_apps"

/** How the screenshot itself is taken once the long press has been recognised. */
enum class CaptureMode {
    /** The system screenshot, with its flash and its preview. Saved wherever the device saves screenshots. */
    System,

    /** Taken by the service and written to Pictures/Screenshots by this app, with no preview. */
    Silent,
}

/**
 * Everything about the hot zone is adjustable, because where the middle of the status bar
 * is depends on the device -- a cutout, a punch hole, a curved corner all move it.
 *
 * The width and the horizontal offset are percentages of the screen width; the height
 * and the top offset are percentages of the status bar height, so that a height of 100
 * with a top offset of 0 is exactly the status bar, and a top offset of 100 drops the
 * zone to just below it.
 *
 * [moveToleranceDp] is how far the finger may slide before the touch stops being a long
 * press. A finger held still on a strip this thin is never quite still, so the system's
 * own touch slop -- meant for a finger on its way somewhere -- gives up too readily.
 *
 * [swipeAdjustsBrightness] turns a sideways drag on the zone into a brightness slider, and
 * [swipeRightBrightens] says which way is up. It is off by default: it needs the user to
 * grant `WRITE_SETTINGS` by hand, and it takes adaptive brightness off when it is used.
 * [brightnessSwipeAngle] is how steep, in degrees from the horizontal, a drag may be and
 * still count as one; anything steeper and downward is left to the notification panel.
 *
 * [keepPlaceInLandscape] leaves the zone at the place on the device it has in portrait --
 * next to the camera, on most -- when the screen is turned to landscape, rather than moving
 * it to the edge that is now at the top. With [landscapeOnlyInApps] it does so only while
 * one of [landscapeApps], by package name, is in front.
 */
data class HotZoneSettings(
    val widthPercent: Int = 30,
    val heightPercent: Int = 100,
    val offsetPercent: Int = 0,
    val topOffsetPercent: Int = 0,
    val longPressMillis: Int = 500,
    val moveToleranceDp: Int = 16,
    val showZone: Boolean = false,
    val swipeDownOpensShade: Boolean = true,
    val captureMode: CaptureMode = CaptureMode.System,
    val swipeAdjustsBrightness: Boolean = false,
    val swipeRightBrightens: Boolean = true,
    val brightnessSwipeAngle: Int = 45,
    val keepPlaceInLandscape: Boolean = false,
    val landscapeOnlyInApps: Boolean = false,
    val landscapeApps: Set<String> = emptySet(),
)

val WidthPercentRange = 5..100
val HeightPercentRange = 50..400
val OffsetPercentRange = -50..50
val TopOffsetPercentRange = 0..300
val LongPressMillisRange = 200..1500
val MoveToleranceDpRange = 2..64
val BrightnessSwipeAngleRange = 10..80

fun Context.readSettings(): HotZoneSettings {
    val preferences = settingsPreferences()
    val defaults = HotZoneSettings()
    return HotZoneSettings(
        widthPercent = preferences.getInt(WidthPercentKey, defaults.widthPercent),
        heightPercent = preferences.getInt(HeightPercentKey, defaults.heightPercent),
        offsetPercent = preferences.getInt(OffsetPercentKey, defaults.offsetPercent),
        topOffsetPercent = preferences.getInt(TopOffsetPercentKey, defaults.topOffsetPercent),
        longPressMillis = preferences.getInt(LongPressMillisKey, defaults.longPressMillis),
        moveToleranceDp = preferences.getInt(MoveToleranceDpKey, defaults.moveToleranceDp),
        showZone = preferences.getBoolean(ShowZoneKey, defaults.showZone),
        swipeDownOpensShade = preferences.getBoolean(SwipeDownOpensShadeKey, defaults.swipeDownOpensShade),
        captureMode = runCatching {
            CaptureMode.valueOf(preferences.getString(CaptureModeKey, null) ?: defaults.captureMode.name)
        }.getOrDefault(defaults.captureMode),
        swipeAdjustsBrightness = preferences.getBoolean(SwipeAdjustsBrightnessKey, defaults.swipeAdjustsBrightness),
        swipeRightBrightens = preferences.getBoolean(SwipeRightBrightensKey, defaults.swipeRightBrightens),
        brightnessSwipeAngle = preferences.getInt(BrightnessSwipeAngleKey, defaults.brightnessSwipeAngle),
        keepPlaceInLandscape = preferences.getBoolean(KeepPlaceInLandscapeKey, defaults.keepPlaceInLandscape),
        landscapeOnlyInApps = preferences.getBoolean(LandscapeOnlyInAppsKey, defaults.landscapeOnlyInApps),
        // Copied, because the set the preferences hand out is their own.
        landscapeApps = preferences.getStringSet(LandscapeAppsKey, null)?.toSet() ?: defaults.landscapeApps,
    )
}

fun Context.writeSettings(settings: HotZoneSettings) {
    settingsPreferences().edit {
        putInt(WidthPercentKey, settings.widthPercent)
        putInt(HeightPercentKey, settings.heightPercent)
        putInt(OffsetPercentKey, settings.offsetPercent)
        putInt(TopOffsetPercentKey, settings.topOffsetPercent)
        putInt(LongPressMillisKey, settings.longPressMillis)
        putInt(MoveToleranceDpKey, settings.moveToleranceDp)
        putBoolean(ShowZoneKey, settings.showZone)
        putBoolean(SwipeDownOpensShadeKey, settings.swipeDownOpensShade)
        putString(CaptureModeKey, settings.captureMode.name)
        putBoolean(SwipeAdjustsBrightnessKey, settings.swipeAdjustsBrightness)
        putBoolean(SwipeRightBrightensKey, settings.swipeRightBrightens)
        putInt(BrightnessSwipeAngleKey, settings.brightnessSwipeAngle)
        putBoolean(KeepPlaceInLandscapeKey, settings.keepPlaceInLandscape)
        putBoolean(LandscapeOnlyInAppsKey, settings.landscapeOnlyInApps)
        putStringSet(LandscapeAppsKey, settings.landscapeApps)
    }
}

/**
 * The same file the service watches, so that a slider moved on the settings screen moves
 * the zone on screen at once.
 */
fun Context.settingsPreferences() = getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)

/**
 * Whether [ShotService] is switched on in the system settings. Nothing this app does
 * works until it is, and only the user can do it.
 */
fun Context.isShotServiceEnabled(): Boolean {
    val expected = ComponentName(this, ShotService::class.java)
    val enabled = Settings.Secure.getString(
        contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ).orEmpty()
    return enabled.split(':')
        .mapNotNull(ComponentName::unflattenFromString)
        .any { it == expected }
}
