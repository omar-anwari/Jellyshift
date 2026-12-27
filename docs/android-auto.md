# Android Auto support

Checked on 27 December 2026. **Jellyshift can't play on a car display yet.** Release builds never permit
playback, on purpose, until Google opens a documented route for video apps on Android Auto.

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

- `UnsupportedHostAccessMonitor` is the only host in release builds. It always answers "unknown", which blocks playback.
- The manifest has no `CAR_LAUNCHER` activity and doesn't claim to be a game.
- `MediaControls` provides the media session. It exists only while a video is open, and its buttons go through
  `PlaybackCoordinator`, so they can't start video outside Park or bring it back afterwards.
- The simulated car is in `app/src/debug` and isn't compiled into release builds.

## Next step

1. Use the "early access partner" link on the [video page](https://developer.android.com/training/cars/parked/video).
2. If accepted, follow the instructions that come with it. In the code, that means a new `HostAccessMonitor` in
   `app/src/release/.../HostIntegration.kt`, a parked activity that shows `ParkedApp`, and the documented manifest entries.
   The coordinator, the screens and their tests don't need to change.
3. Test with the Desktop Head Unit before the car. The [guide](https://developer.android.com/training/cars/testing/dhu)
   lists `restrict all` to simulate driving, `restrict none` to lift it, and `gear 100` / `gear 101` for Drive / Park.
   It's installed at `E:\Android\Sdk\extras\google\auto\desktop-head-unit.exe`.
