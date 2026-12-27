# Jellyshift

A Jellyfin client for watching movies and shows on an Android Auto display, only while parked. There is no music side
and no driving mode.

**It plays in the Desktop Head Unit, but hasn't been tested in a real car yet.** Android Auto only opens games as parked
apps for now, so Jellyshift says it's one to get on the car's screen. See [docs/android-auto.md](docs/android-auto.md).

## Requirements

- JDK 17 or newer, and the Android SDK with platform 37.2. `local.properties` holds the SDK path.
- A phone or emulator with Android 15 or newer.
- A Jellyfin 12 server with HTTPS and a certificate the phone trusts. Older servers get a warning and are untested.

## Build and test (Windows PowerShell)

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug   # build, local tests, lint
.\gradlew.bat assembleRelease                             # unsigned release APK

# On-device tests need a phone or emulator. They uninstall the debug app when they finish.
$env:ANDROID_AVD_HOME = "E:\Android\avd"
Start-Process E:\Android\Sdk\emulator\emulator.exe "-avd jellyshift"
.\gradlew.bat connectedDebugAndroidTest

.\gradlew.bat installDebug                                # install on the connected phone or emulator
```

GitHub runs the build, local tests and lint on every push (`.github/workflows/build.yml`). It only compiles the
on-device tests, so run those here.

The debug APK is at `app\build\outputs\apk\debug\app-debug.apk`.

## Use

1. Open **Jellyshift** and sign in with your server's address (including any path, such as
   `https://media.example.com/jellyfin`). Use a password or Quick Connect.
2. Open **Jellyshift preview** (debug builds only), choose **Parked**, and pick something to watch.
3. Choose **Driving** or **Disconnected** to see playback stop.

The version is at the bottom of the phone app, and **Updates** in its settings looks for a newer one on this repo's releases.
**Versions to check for** picks between full releases and pre-releases. It asks GitHub once per app start or when you tap it,
sends nothing about you or your server, and only links to the download page.

## How it stays parked-only

`PlaybackCoordinator` owns the only player. It plays only while the host says the car is parked, the activity is resumed
and the video surface exists. Losing any of these releases the player before the call returns; saving and reporting the
position come after. Only pressing Play starts it again.

Play, pause and seek buttons on the car, headphones or a watch go through the same checks, and only work while a video is
open.

| Package | Purpose |
| --- | --- |
| `auth` | Sign-in, encrypted session, authorization for media requests |
| `catalog` | Home, library, search and details |
| `playback` | Coordinator, ExoPlayer, stream negotiation, progress reports, local checkpoints |
| `host` | What the car permits. The simulated car is in `src/debug` |
| `ui` | `parked` for the car display, `phone` for setup |

## Look

The icon comes from `design/Jellyshift-Mark.svg`. Text on the car screen is smaller than the 24sp Google suggests for its
top quality tier. All sizes are in `ui/theme/Theme.kt`.

**Car screen** in the phone's settings changes the Home rows, the video controls, the color and the text size. Changes show
on the car right away.

The page of a movie or episode has its audio, subtitles and quality, so they can be set before it starts. They begin on
what would play anyway, and a pick is remembered for that video until the app closes.

- Font: [DM Sans](https://github.com/googlefonts/dm-fonts) (SIL Open Font License)
- Icons: [Lucide](https://lucide.dev) (ISC License)
- Photo: Nadezhda Moryak on [Pexels](https://www.pexels.com/photo/8676964/), with the number plate blurred

The font and icon licenses ship with the app, in `app/src/main/assets/licenses`.

## Manual checks on your phone and car

Do these with the car stationary.

1. Install the debug APK on the phone and sign in to your server. Use **Test connection** on Wi-Fi and on mobile data.
2. In the preview, resume something you started in another Jellyfin app. It should start at the same place.
3. Try an anime episode: change audio, then subtitles. ASS subtitles lose their styling unless you turn on
   **Keep full anime subtitle styling** on the phone.
4. Set quality to 4 Mbps and check that the Jellyfin dashboard shows a transcode. Press **Driving**. Picture and sound
   should stop at once, and the dashboard entry should disappear.
5. Check the new position in another Jellyfin app.
6. Lock the phone or switch apps while playing. Playback should stop and stay stopped when you return.
7. With Bluetooth headphones, pause and resume using their buttons. Press **Driving**, then play on the headphones.
   Nothing should start, even after you press **Parked** again.
8. Test it with the Desktop Head Unit before the car, the steps are in `docs/android-auto.md`. Shifting out of Park has to
   stop the picture and sound right away.
