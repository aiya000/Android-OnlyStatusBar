# OnlyStatusBar

An Android app that turns the middle of the status bar into a control, and nothing more:

- **a long press takes a screenshot**
- **a sideways swipe changes the screen brightness** (optional, off by default)

Nothing is drawn, nothing sits in the notification area, there is no button to find. The app is a strip of
screen over the status bar that waits for the finger, and the settings screen that says how big that strip
is and what it does.

## Demo

A long press on the middle of the status bar, with a browser open behind it. The circle is Android's touch
indicator, turned on for the recording -- the app draws nothing of its own, so until the flash and the
preview in the corner there is nothing to see.

<img src="docs/demo.gif" alt="Long-pressing the middle of the status bar over a browser, and the screenshot being taken" width="320">

<sub>[video](docs/demo.mp4)</sub>

## Why it is an accessibility service

Two things this app needs can only be had one way.

- **A window above the status bar.** Everything an ordinary app can add with `SYSTEM_ALERT_WINDOW`
  (`TYPE_APPLICATION_OVERLAY`) is laid out *below* the status bar since Android 8, and the status bar goes on
  taking every touch inside it. `TYPE_ACCESSIBILITY_OVERLAY` is the one window type that is put above it, and
  only an accessibility service may use it
- **A screenshot without a dialog.** `MediaProjection` asks the user for consent every single time from
  Android 14 on, which is one dialog too many for something meant to take a second.
  `AccessibilityService.takeScreenshot()` and `GLOBAL_ACTION_TAKE_SCREENSHOT` ask nothing

So the service is not there to watch anything. It declares no accessibility event types and no
`canRetrieveWindowContent`, and it never reads the screen or what is typed into it. Its whole use of the
privilege is the window and the shutter -- with one exception, which is off by default: while
選んだアプリでのみ有効にする is on, it asks for `TYPE_WINDOW_STATE_CHANGED` and looks at the package and class
names in it, to know which app is in front.

## Landscape

The zone follows the top of the screen, so in landscape it moves to the middle of a long edge, far from either
thumb. With 横向きでも縦向きと同じ場所に置く on, it stays at the place on the device it has in portrait instead: on
the short edge, around the camera on most phones, whichever way the device is turned.

- The zone turns as a whole. A brightness swipe goes along the edge, and a swipe away from the edge does not
  open the notification panel, because from there it is the back gesture
- That part of the edge no longer reaches the app underneath. 選んだアプリでのみ有効にする limits it to the apps you
  choose; in every other app the zone goes to the top of the screen as usual

## Brightness swipe

With 左右のスワイプで画面の明るさを変える on, a sideways drag on the zone becomes a brightness slider until the
finger lifts. Dragging across the whole screen width covers the whole range, and the steps follow the square
root of the raw setting so that they look even to the eye.

- It writes `Settings.System.SCREEN_BRIGHTNESS`, which needs `WRITE_SETTINGS`. That is granted by the user on a
  system screen of its own; the settings screen shows a button for it while it is missing
- Adaptive brightness is switched off when a drag starts. With it on, One UI remembers the written value but keeps
  the screen at its own adaptive level; the Quick Settings slider corrects it through
  `DisplayManager.setTemporaryBrightness` / `setBrightness`, which need a permission only system apps have
- Which drag is a brightness drag and which is a pull on the notification panel is decided by its angle from the
  horizontal, 45° by default

## The touch it has to borrow

A window either takes a touch or never sees it; it cannot look at one and pass it on. So while the hot zone is
there, the part of the status bar underneath it can no longer be pulled down.

That is handed back rather than lost: a downward swipe inside the zone opens the notification panel through
`GLOBAL_ACTION_NOTIFICATIONS`, which is what the pull was going to do anyway. A short tap does nothing, which
is also what a tap on the status bar does. Only the drag-and-follow of the panel is missing -- it opens all at
once instead of following the finger. The swipe can be turned off, and the zone can be made narrow enough to
leave most of the status bar alone.

## Settings

The middle of the status bar is not in the same place on two devices -- a cutout, a punch hole, a rounded
corner all move it -- so the zone is adjustable rather than guessed.

<img src="docs/settings.png" alt="The settings screen, with the hot zone painted over the middle of the status bar" width="320">

<sub>領域を表示する is on in the shot -- it is the only way the zone is ever visible.</sub>

### 領域

| | |
|---|---|
| 幅 | percentage of the screen width. 30% by default, centred |
| 高さ | percentage of the status bar height. 100% is exactly the status bar |
| 左右の位置 | offset from the centre, as a percentage of the screen width |
| 上下の位置 | how far below the top edge the zone starts, as a percentage of the status bar height. 100% puts it just *under* the status bar |
| 領域を表示する | paints the zone translucent while you aim it. Turn it off afterwards, or it will be in the screenshots |
| 下方向のスワイプで通知を開く | the borrowed touch, handed back |

### 横向き

| | |
|---|---|
| 横向きでも縦向きと同じ場所に置く | off by default. See [Landscape](#landscape) |
| 選んだアプリでのみ有効にする | off by default. The apps are chosen from those with a launcher icon |

### スクリーンショット

| | |
|---|---|
| 長押しと判定するまでの時間 | 200ms to 1500ms, 500ms by default |
| 長押し中に指がすべってもよい距離 | 2dp to 64dp, 16dp by default. A slip smaller than this is ignored; past it the long press is abandoned, and a downward drag opens the notification panel |
| スクリーンショットの撮り方 | the system one (with its flash and preview), or a silent one this app writes to `Pictures/Screenshots` itself |

### 明るさスワイプ

| | |
|---|---|
| 左右のスワイプで画面の明るさを変える | off by default. Needs システム設定の変更 to be allowed |
| 右へのスワイプで明るくする | on by default; off makes a leftward swipe brighten |
| 明るさスワイプとみなす傾き | 10° to 80°, 45° by default. Larger lets a more diagonal drag change the brightness, and leaves less to the notification panel |

A slider moved on the settings screen moves the zone at once -- the service watches the same preferences file --
so aiming it with 領域を表示する on is a matter of dragging until the strip is where the thumb lands.

## Layout

- Language: Kotlin
- UI: Jetpack Compose (the settings screen only)
- applicationId: `io.github.aiya000.onlystatusbar` (`.debug` is appended to the debug build)
- minSdk 30 / targetSdk 35 / compileSdk 35

`minSdk` is 30 because `AccessibilityService.takeScreenshot()`, the `canTakeScreenshot` attribute and
`LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` all arrive there, and the app is nothing without them.

```
app/src/main/kotlin/io/github/aiya000/onlystatusbar/
├── ShotService.kt      -- the accessibility service: the overlay window, the shutter and the brightness
├── HotZoneView.kt      -- the transparent strip, and what it makes of the finger
├── ZonePlacement.kt    -- where the zone goes in landscape
├── Screenshots.kt      -- writing a silent screenshot to Pictures/Screenshots
├── Brightness.kt       -- reading and writing the system brightness
├── Settings.kt         -- the zone's shape, kept in SharedPreferences
├── MainActivity.kt     -- the settings screen, and the way into the system settings
├── SettingsScreen.kt   -- the settings screen itself
├── AppPickerScreen.kt  -- the grid of apps to choose from
└── Theme.kt            -- colors
```

## Building

Android Studio is not needed. An Android SDK (platform 35, build-tools) and JDK 17 are enough.

Point `local.properties` at the SDK.

```properties
sdk.dir=/path/to/Android/Sdk
```

With JDK 17 on `PATH`:

```console
$ ./gradlew :app:assembleDebug
```

This produces `app/build/outputs/apk/debug/app-debug.apk`.

When the JDK is managed by mise:

```console
$ mise exec java@17 -- ./gradlew :app:assembleDebug
```

## Installing

```console
$ adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The debug build uses its own application id, so it installs next to the release build. It is the one with the
orange launcher icon, labelled `OnlyStatusBar debug` -- in the accessibility settings as well, where the two
would otherwise be indistinguishable.

The release build is signed with a personal key whose location and passwords are read from
`~/.gradle/gradle.properties`, so this repository carries no secret. Where those properties are absent the
build still runs and produces an unsigned APK.

### Switching it on

The app does nothing until its accessibility service is enabled, and only the user can do that.

1. Open the app and press ユーザー補助の設定を開く, then enable **OnlyStatusBar**
2. If it is missing from the list, or its toggle is greyed out, that is Android's restricted-setting block on
   sideloaded apps: 設定 → アプリ → OnlyStatusBar → ⋮ → 制限付き設定を許可, and enable it again

## License

[MIT License](LICENSE)
