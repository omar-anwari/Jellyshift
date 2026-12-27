# Android Auto support

Checked on 27 December 2026. **Google hasn't opened Android Auto to video apps.** Jellyshift gets on the
car's screen by saying it's a game, and it plays in the Desktop Head Unit in all three setups below
(Android Auto 18.3, Android 17). `restrict all` hid the app and stopped the sound right away, and it stayed stopped until
Play was pressed again. It hasn't been tested in a real car.

## What Google's pages say

| Question | Finding | Source |
| --- | --- | --- |
| Which parked apps can Android Auto run? | "Games are the only parked app category supported by Android Auto at this time." | [Parked apps on Android Auto](https://developer.android.com/training/cars/parked/auto) |
| Is video listed for Android Auto? | No. Video is listed for Android Automotive OS (apps installed in the car) only. | [Category table](https://developer.android.com/training/cars), [parked overview](https://developer.android.com/training/cars/parked), [quality guidelines](https://developer.android.com/docs/quality-guidelines/car-app-quality) |
| Is it coming? | "The video category is coming to Android Auto in beta." The page invites developers to nominate themselves as early access partners. | [Video apps](https://developer.android.com/training/cars/parked/video) |
| Which phones and cars? | Phones with Android 17 or higher and "compatible vehicles", rolling out "later this year" (written 19 May 2026). | [Announcement](https://developer.android.com/blog/posts/whats-new-in-android-for-cars-unifying-platforms-and-unlocking-premium-experiences) |
| What must sound do? | It must stop when the user starts driving and can't be resumed while driving (DD-2). | [Quality guidelines](https://developer.android.com/docs/quality-guidelines/car-app-quality) |
| Does it need a media session? | Yes, for video apps: play/pause or stop, plus a title and thumbnail for every item (MC-1). | [Quality guidelines](https://developer.android.com/docs/quality-guidelines/car-app-quality) |

## Still unknown

- Whether the beta has started, and whether a personal, self-hosted client would be accepted.
- The required Android Auto version and the list of compatible vehicles. A 2023 RAV4 LE isn't confirmed either way.
- The manifest entries for projected video. The guide documents `CAR_LAUNCHER` for parked apps, but says only games are supported.
- What happens to a video activity when the car leaves Park, and which signal the app gets.

Android 17 on the phone doesn't settle any of these.

## What the app does

- `CarScreenActivity` has the `CAR_LAUNCHER` entry and runs on the car's own display. It isn't screen mirroring.
- The manifest says `appCategory="game"` because that's the only parked category Android Auto opens. It isn't true, so
  **don't submit this to Google Play**. Change it back to `video` once Google opens that category.
- `AndroidAutoHost` allows playback only while the car screen is open, it's on a display other than the phone's, and
  `CarConnection` says the phone is projecting. That's the check in Google's
  [guide](https://developer.android.com/training/cars/parked/auto), which also warns that it isn't always accurate, for
  example when some other display is connected too.
- Android Auto has no signal for Park that an app can read. We rely on it opening parked apps only while parked and
  hiding them when the car moves. Losing the screen, the display or the connection stops the player right away, and only
  pressing Play starts it again.
- `MediaControls` provides the media session. It exists only while a video is open, and its buttons go through
  `PlaybackCoordinator`, so they can't start video outside Park or bring it back afterwards.
- Android 17 needs a permission to reach a server on the home network. The phone asks for it, the car only says to go do that.
- The simulated car is in `app/src/debug` and isn't compiled into release builds.

## Test it with the Desktop Head Unit

Needs a phone with Android 15 or newer and the full Android Auto app, the emulator only has a placeholder.

1. Install Jellyshift and sign in.
2. In the phone's Android Auto settings, tap the version until developer mode turns on. In its developer settings turn on
   **Unknown sources**, then pick **Start head unit server** from the menu.
3. Connect the phone with USB debugging on, then run this from the project folder. Swap `small` for `wide` or `portrait`:

   ```powershell
   .\docs\dhu\start.ps1 small
   ```

   The wide and portrait ones need version 2.1 of the head unit, it's still in the SDK's beta channel.
4. Open Jellyshift there and play something. Then type `restrict all` in the head unit's console to act like the car is
   driving. **Picture and sound have to stop right away and stay stopped** after `restrict none`. If they don't, don't use
   it in a car.
