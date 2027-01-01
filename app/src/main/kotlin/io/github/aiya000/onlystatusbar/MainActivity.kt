package io.github.aiya000.onlystatusbar

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The settings screen, and the way into the system settings where the service is switched
 * on. The app does nothing else -- the work all happens in [ShotService].
 */
class MainActivity : ComponentActivity() {

    private var serviceEnabled by mutableStateOf(false)
    private var brightnessWritable by mutableStateOf(false)
    private var settings by mutableStateOf(HotZoneSettings())

    /** Null until loaded, and loaded only for the setting that needs it. */
    private var apps by mutableStateOf<List<LaunchableApp>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = readSettings()

        setContent {
            MaterialTheme(colorScheme = OnlyStatusBarColorScheme) {
                var choosingApps by rememberSaveable { mutableStateOf(false) }
                // Kept here, so that the settings are where they were on the way back.
                val scrollState = rememberScrollState()

                val needsApps = settings.keepPlaceInLandscape && settings.landscapeOnlyInApps
                LaunchedEffect(needsApps, choosingApps) {
                    if (needsApps) apps = withContext(Dispatchers.IO) { launchableApps() }
                }

                if (choosingApps) {
                    AppPickerScreen(
                        apps = apps,
                        selected = settings.landscapeApps,
                        onSelectedChange = { changeSettings(settings.copy(landscapeApps = it)) },
                        onBack = { choosingApps = false },
                    )
                    return@MaterialTheme
                }

                SettingsScreen(
                    serviceEnabled = serviceEnabled,
                    brightnessWritable = brightnessWritable,
                    settings = settings,
                    onSettingsChanged = ::changeSettings,
                    onOpenAccessibilitySettings = {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    onOpenWriteSettings = {
                        startActivity(
                            Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")),
                        )
                    },
                    apps = apps,
                    onChooseApps = { choosingApps = true },
                    scrollState = scrollState,
                )
            }
        }
    }

    private fun changeSettings(changed: HotZoneSettings) {
        settings = changed
        // The service watches the same file and moves the zone at once.
        writeSettings(changed)
    }

    override fun onResume() {
        super.onResume()
        // Coming back from the system settings is the only way these can have changed.
        serviceEnabled = isShotServiceEnabled()
        brightnessWritable = canWriteBrightness()
    }
}
