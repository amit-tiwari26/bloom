<div align="center">

# BLOOM

**Live wallpapers where the time stands behind the picture, in real 3D.**

[![Release](https://img.shields.io/github/v/release/amit-tiwari26/bloom?color=8e3bff&label=release)](https://github.com/amit-tiwari26/bloom/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/amit-tiwari26/bloom/total?color=c9a3ff&label=downloads)](https://github.com/amit-tiwari26/bloom/releases)
[![Licence](https://img.shields.io/badge/licence-MIT-3a2a5c)](LICENSE)
![Android](https://img.shields.io/badge/Android-5%2B-5b2bb5)

### [Download Bloom.apk](https://github.com/amit-tiwari26/bloom/releases/latest/download/Bloom.apk)

40 MB. Free, no ads, no account, no internet permission.

</div>

## One design, three scenes

Home dims into always-on when the screen turns off. One touch there brings the phone's own fingerprint or PIN, and the picture opens back into home.

| Always-on | Lock | Home |
|:---:|:---:|:---:|
| <img src="docs/img/frost_0.webp" width="220" alt="An anime boy with wolf ears glowing in the dark, a tall clock behind him"> | <img src="docs/img/frost_1.webp" width="220" alt="The same picture in falling snow with a glass clock behind the ears"> | <img src="docs/img/frost_2.webp" width="220" alt="The same picture with a small clock above"> |

## Anime wallpapers inside

| Kitsune | Root | Crimson |
|:---:|:---:|:---:|
| <img src="docs/img/kitsune_1.webp" width="220" alt="A fox girl in front of a full moon, the clock behind her ears"> | <img src="docs/img/penguin_1.webp" width="220" alt="A girl in a penguin hood under a dark clock on bright blue"> | <img src="docs/img/crimson_1.webp" width="220" alt="The wolf-eared boy on red with a white clock behind him"> |

Also inside: **Skybound**, **Synthwave**, **Fire Peak** and **Liquid Chrome**.

For Goku, Luffy or anyone else, add your own pictures: **Create → Add many photos**. Bloom makes a wallpaper from each one.

## The app

| Walls | Create | 1 Photo | 3 Scenes |
|:---:|:---:|:---:|:---:|
| <img src="docs/img/app_home.webp" width="180" alt="A full-screen wallpaper with a small glass dock"> | <img src="docs/img/app_create.webp" width="180" alt="Two tiles, 1 Photo and 3 Scenes, above an always-on switch"> | <img src="docs/img/app_one.webp" width="180" alt="One phone preview with font, size, place and colour below"> | <img src="docs/img/app_three.webp" width="180" alt="Three phone previews side by side: always-on, lock screen and home screen"> |

- **Walls**: swipe for the next wallpaper, then tap **Use**.
- **Create → 1 Photo**: pick a photo, change the clock, tap **Set wallpaper**. For home and lock, or only home.
- **Create → 3 Scenes**: a photo each for always-on, lock and home, all on one page.
- **Create → Always-on**: on or off, and how bright.
- **Settings**: themes, timing and the rest.

## Themes for the app

| Sakura | Cosmos | Diwali |
|:---:|:---:|:---:|
| <img src="docs/img/theme_sakura.webp" width="220" alt="Settings on pink glass under a branch of cherry blossom"> | <img src="docs/img/theme_cosmos.webp" width="220" alt="Settings on violet glass with a ringed planet and stars"> | <img src="docs/img/theme_diwali.webp" width="220" alt="Settings on warm glass under hanging lanterns"> |

Eight in all, in **Settings → Theme**: Wallpaper (takes its colours from your picture), Sakura, Ocean, Cosmos, Diwali, Jungle, Retro and Pearl.

## What it does

- **3D scenes.** Every photo has its own depth map. Tilt the phone and the subject, the clock and the background move apart.
- **Your own photos.** Pick one, three (always-on, lock, home), many at once, or a ZIP. Bloom cuts out the subject and looks for a place where the clock stays readable.
- **Eight poster styles**, then change anything: 23 fonts, eight materials (solid, liquid glass, frosted, neon, outline, chrome, clay, prism), any colour, size, turn, fade and background.
- **Hours and minutes** can have their own colours. Hindi numerals too.
- **Date, battery, alarm, world clock** or your own words beside the time.

## Set it up

1. Open the APK and tap **Install**. If Play Protect says "App scan recommended", tap **Scan app**, wait a few seconds, then **Install**. ("Don't install app" ends in "App not installed".)
2. Swipe to a wallpaper and tap **Use → Everywhere → Set wallpaper**.
3. In **Create**, on the **Always-on** card, tap **Allow** until nothing is left. If "Display over other apps" is greyed out, open App info, tap ⋮, then **Allow restricted settings**.

On some phones (OPPO, Xiaomi, vivo and others) you may also have to allow auto-start or showing on the lock screen.

## Good to know

- Bloom installs on Android 5 and later, but it has only been run on an Android 15 emulator, not yet on real phones or older versions. If something is off on yours, please [open an issue](https://github.com/amit-tiwari26/bloom/issues/new) with the phone model and Android version.
- Android does not let apps draw on the phone's built-in always-on display. Bloom keeps the screen on and dims it instead, which uses more battery than the built-in one.
- Your PIN or fingerprint still does the unlocking. On always-on, touch the screen once first; in-display readers have not been tested on a real phone yet.
- The first time you add a photo, Google Play services downloads its cutout tool once. Without it, Bloom uses the depth map.

## Privacy

Bloom has no internet permission. Your photos are processed on the phone.

## Build

Needs JDK 17 or newer and the Android SDK. The depth model is too large for this repository, so fetch it first:

```bash
mkdir -p app/src/main/assets/model
curl -L -o app/src/main/assets/model/depth.onnx https://github.com/amit-tiwari26/bloom/releases/download/v1.0.0/depth.onnx
./gradlew assembleDebug
```

## Licence

The code is [MIT](LICENSE). Pictures, fonts and the depth model have their own licences: see [THIRD_PARTY.md](THIRD_PARTY.md).
