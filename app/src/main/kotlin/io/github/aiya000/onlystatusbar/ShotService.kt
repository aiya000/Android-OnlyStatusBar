package io.github.aiya000.onlystatusbar

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * The app itself: a transparent strip over the middle of the status bar, a screenshot
 * whenever it is long pressed, and, when switched on, a brightness slider when it is swiped
 * sideways.
 *
 * It is an accessibility service for two reasons that no other kind of component can
 * offer. `TYPE_ACCESSIBILITY_OVERLAY` is the only window type that is laid out *above*
 * the status bar -- everything an ordinary app can add with `SYSTEM_ALERT_WINDOW` is put
 * below it since Android 8, where the status bar would go on taking every touch. And
 * [takeScreenshot] needs no consent dialog, where `MediaProjection` puts one in front of
 * the user every single time from Android 14 on.
 *
 * Nothing here reads the screen: the service declares no event types and no
 * `canRetrieveWindowContent`. Only while [HotZoneSettings.landscapeOnlyInApps] is in use
 * does it ask for one event type, to learn which app is in front (see [watchForegroundApp]).
 */
class ShotService : AccessibilityService() {

    private lateinit var windowManager: WindowManager
    private lateinit var displayManager: DisplayManager

    private var hotZone: HotZoneView? = null
    private var settings = HotZoneSettings()

    /** The package in front, known only while [watchForegroundApp] is watching for it. */
    private var foregroundPackage: String? = null

    /** The rotation the zone was last laid out for. */
    private var laidOutRotation = -1

    private val mainHandler = Handler(Looper.getMainLooper())

    /** The brightness level when the current drag started; the drag moves it relative to this. */
    private var brightnessAtDragStart = 0f

    /** Screenshots are taken onto this thread, so that the PNG is written off the main one. */
    private val screenshotExecutor = Executors.newSingleThreadExecutor()

    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        // Held as a field: the preferences manager keeps only a weak reference to it.
        mainHandler.post(::applySettings)
    }

    /**
     * Turning the device from one landscape straight to the other changes nothing in the
     * configuration, yet moves the camera to the other side.
     */
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId != Display.DEFAULT_DISPLAY) return
            if (defaultDisplay()?.rotation != laidOutRotation) updateHotZoneLayout()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WindowManager::class.java)
        displayManager = getSystemService(DisplayManager::class.java)
        settings = readSettings()
        watchForegroundApp()
        addHotZone()
        displayManager.registerDisplayListener(displayListener, mainHandler)
        settingsPreferences().registerOnSharedPreferenceChangeListener(settingsListener)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // A rotation or a fold changes the screen width the zone is measured against.
        updateHotZoneLayout()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        removeHotZone()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (::displayManager.isInitialized) displayManager.unregisterDisplayListener(displayListener)
        settingsPreferences().unregisterOnSharedPreferenceChangeListener(settingsListener)
        removeHotZone()
        screenshotExecutor.shutdown()
        super.onDestroy()
    }

    /** Only called while [watchForegroundApp] is watching; otherwise there are no event types. */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (!limitsLandscapeToApps()) return
        val packageName = event.packageName?.toString() ?: return
        if (packageName == foregroundPackage || !isAppInUse(packageName, event.className?.toString())) return
        foregroundPackage = packageName
        updateHotZoneLayout()
    }

    override fun onInterrupt() = Unit

    // ---- the app in front ----

    private fun limitsLandscapeToApps(): Boolean =
        settings.keepPlaceInLandscape && settings.landscapeOnlyInApps

    /**
     * Asks to be told when another window comes to the front, but only while a setting needs
     * it. Of the event nothing but the names of the package and the
     * window class are looked at.
     */
    private fun watchForegroundApp() {
        val watch = limitsLandscapeToApps()
        if (!watch) foregroundPackage = null
        val eventTypes = if (watch) AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED else 0
        val info = serviceInfo ?: return
        if (info.eventTypes == eventTypes) return
        info.eventTypes = eventTypes
        serviceInfo = info
    }

    /**
     * Whether the window that came to the front means that its app is now the one in use.
     *
     * Plenty of windows come to the front without replacing the app below: the notification
     * panel, the keyboard, a screenshot preview, the panels a phone lays over a game. So
     * another app counts only when the window is one of its activities. A chosen app counts
     * with any window, because nothing but that app can have opened it.
     *
     * An activity of an app outside the manifest's `queries` cannot be looked up, and does
     * not count. Those are the apps with no launcher icon, which is mostly the same overlays.
     */
    private fun isAppInUse(packageName: String, className: String?): Boolean {
        if (packageName in settings.landscapeApps) return true
        if (className == null) return false
        return runCatching {
            packageManager.getActivityInfo(ComponentName(packageName, className), 0)
        }.isSuccess
    }

    // ---- the hot zone ----

    private fun addHotZone() {
        removeHotZone()
        val view = HotZoneView(
            context = this,
            onLongPress = ::capture,
            onSwipeDown = { performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) },
            onBrightnessDragStart = ::startBrightnessDrag,
            onBrightnessDrag = { writeBrightnessLevel(brightnessAtDragStart + it) },
        )
        view.applySettings(settings)
        windowManager.addView(view, layOut(view))
        hotZone = view
    }

    private fun removeHotZone() {
        hotZone?.let { runCatching { windowManager.removeView(it) } }
        hotZone = null
    }

    private fun applySettings() {
        settings = readSettings()
        watchForegroundApp()
        hotZone?.applySettings(settings)
        updateHotZoneLayout()
    }

    private fun updateHotZoneLayout() {
        val view = hotZone ?: return
        runCatching { windowManager.updateViewLayout(view, layOut(view)) }
    }

    /** Tells [view] which edge it is on, and returns the window that puts it there. */
    private fun layOut(view: HotZoneView): WindowManager.LayoutParams {
        val display = defaultDisplay()
        laidOutRotation = display?.rotation ?: -1

        val keepsPlace = settings.keepPlaceInLandscape &&
            (!settings.landscapeOnlyInApps || foregroundPackage in settings.landscapeApps)
        if (display != null && keepsPlace) {
            // The size comes from the display along with the rotation, so that the two
            // agree even when the configuration has not caught up with a turn yet.
            val size = display.realSize()
            val edge = portraitTopEdge(display.rotation, size.x, size.y)
            if (edge != ZoneEdge.Top) {
                view.edge = edge
                return sideEdgeLayoutParams(
                    settings.portraitPlaceInLandscape(edge, size.x, size.y, portraitStatusBarHeight()),
                )
            }
        }

        view.edge = ZoneEdge.Top
        return topEdgeLayoutParams()
    }

    private fun topEdgeLayoutParams(): WindowManager.LayoutParams {
        val screenWidth = screenWidth()
        val statusBarHeight = statusBarHeight(resources)
        return zoneLayoutParams(
            width = (screenWidth * settings.widthPercent / 100).coerceAtLeast(1),
            height = (statusBarHeight * settings.heightPercent / 100).coerceAtLeast(1),
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = screenWidth * settings.offsetPercent / 100
            y = statusBarHeight * settings.topOffsetPercent / 100
        }
    }

    @SuppressLint("RtlHardcoded") // A place on the device, whichever way the text runs.
    private fun sideEdgeLayoutParams(bounds: ZoneBounds): WindowManager.LayoutParams =
        zoneLayoutParams(bounds.width, bounds.height).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = bounds.x
            y = bounds.y
            // Measured from the corner of the screen, even with a navigation bar at the side.
            fitInsetsTypes = 0
        }

    private fun zoneLayoutParams(width: Int, height: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                // Only the strip itself takes touches; everything around it is untouched.
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            // The middle of the status bar is exactly where a cutout tends to be, so the
            // window has to be allowed into it.
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "OnlyStatusBar hot zone"
        }

    private fun defaultDisplay(): Display? = displayManager.getDisplay(Display.DEFAULT_DISPLAY)

    @Suppress("DEPRECATION") // The window metrics that replace it belong to the configuration.
    private fun Display.realSize(): Point = Point().also(this::getRealSize)

    private fun screenWidth(): Int =
        runCatching { windowManager.maximumWindowMetrics.bounds.width() }
            .getOrDefault(resources.displayMetrics.widthPixels)

    /**
     * The status bar height as the framework itself measures it. A service has no window
     * to ask for insets, so this reads the platform dimension the status bar is laid out
     * with, and falls back to the 24dp it has been for years.
     */
    private fun statusBarHeight(resources: Resources): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        if (id > 0) return resources.getDimensionPixelSize(id)
        return (24 * resources.displayMetrics.density).toInt()
    }

    /** The status bar may be thinner in landscape; the zone keeps the thickness it has in portrait. */
    private fun portraitStatusBarHeight(): Int {
        val portrait = Configuration(resources.configuration).apply {
            orientation = Configuration.ORIENTATION_PORTRAIT
        }
        return statusBarHeight(createConfigurationContext(portrait).resources)
    }

    // ---- the brightness ----

    private fun startBrightnessDrag() {
        if (!canWriteBrightness()) {
            toast(getString(R.string.brightness_permission_missing))
            return
        }
        disableAdaptiveBrightness()
        brightnessAtDragStart = readBrightnessLevel()
    }

    // ---- the screenshot ----

    private fun capture() {
        when (settings.captureMode) {
            CaptureMode.System -> performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
            CaptureMode.Silent -> captureSilently()
        }
    }

    private fun captureSilently() {
        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            screenshotExecutor,
            object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    // The buffer is hardware backed and has to be released; PNG encoding
                    // needs a software bitmap, hence the copy.
                    val bitmap = screenshot.hardwareBuffer.use { buffer ->
                        Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                            ?.copy(Bitmap.Config.ARGB_8888, false)
                    }
                    if (bitmap == null) {
                        toast(getString(R.string.save_failed))
                        return
                    }
                    val name = saveScreenshot(bitmap)
                    bitmap.recycle()
                    toast(
                        if (name == null) getString(R.string.save_failed)
                        else getString(R.string.saved_to, name),
                    )
                }

                override fun onFailure(errorCode: Int) {
                    toast(getString(R.string.capture_failed, errorCode))
                }
            },
        )
    }

    private fun toast(message: String) {
        mainHandler.post { Toast.makeText(this, message, Toast.LENGTH_SHORT).show() }
    }
}
