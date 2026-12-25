<div align="center">

# BLOOM

**Live wallpapers where the time stands behind the picture, in real 3D.**

[![Release](https://img.shields.io/github/v/release/amit-tiwari26/bloom?color=8e3bff&label=release)](https://github.com/amit-tiwari26/bloom/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/amit-tiwari26/bloom/total?color=c9a3ff&label=downloads)](https://github.com/amit-tiwari26/bloom/releases)
[![Licence](https://img.shields.io/badge/licence-MIT-3a2a5c)](LICENSE)
![Android](https://img.shields.io/badge/Android-8%2B-5b2bb5)

### [Download Bloom.apk](https://github.com/amit-tiwari26/bloom/releases/latest/download/Bloom.apk)

43 MB. Free, no ads, no account, no internet permission.

</div>

<div align="center">
<img src="docs/img/opening1.webp" width="220" alt="Purple light and lightning"> <img src="docs/img/opening2.webp" width="220" alt="The word BLOOM lit by lightning">
</div>

## One design, three scenes

The always-on scene opens into the lock scene, and the lock scene opens into home.

| Always-on | Lock | Home |
|:---:|:---:|:---:|
| <img src="docs/img/pride_0.webp" width="220" alt="A lion in the dark with a tall glass clock behind its mane"> | <img src="docs/img/pride_1.webp" width="220" alt="A second lion in warm light, the clock behind its mane"> | <img src="docs/img/pride_2.webp" width="220" alt="A roaring lion with a small clock above"> |

## Ten wallpapers inside

| Ember Fox | Night Owl | Red Street |
|:---:|:---:|:---:|
| <img src="docs/img/emberfox_1.webp" width="220" alt="A fox whose ears cover the feet of the clock"> | <img src="docs/img/nightowl_1.webp" width="220" alt="An owl stepping over a tall stacked clock"> | <img src="docs/img/street_1.webp" width="220" alt="An arctic fox in front of a sideways clock on red and black"> |

| Swing | Misty Walk | Green Eyes |
|:---:|:---:|:---:|
| <img src="docs/img/swing_1.webp" width="220" alt="A roaring lion under a tilted clock with orange stripes"> | <img src="docs/img/misty_1.webp" width="220" alt="A lioness in front of an orange clock"> | <img src="docs/img/greeneyes_1.webp" width="220" alt="A cat in front of a green neon clock"> |

| Grizzly | Dusk Halo | The Thinker |
|:---:|:---:|:---:|
| <img src="docs/img/grizzly_1.webp" width="220" alt="A bear in front of a frosted glass clock"> | <img src="docs/img/duskstripe_1.webp" width="220" alt="A tiger under a glass clock with an orange halo"> | <img src="docs/img/thinker_1.webp" width="220" alt="A lion in front of a chrome clock in Hindi numerals"> |

## What it does

- **3D scenes.** Every photo has its own depth map. Tilt the phone and the subject, the clock and the background move apart.
- **Your own photos.** Pick one, three (always-on, lock, home), many at once, or a ZIP. Bloom cuts out the subject and looks for a place where the clock stays readable.
- **Eight poster styles**, then change anything: 23 fonts, eight materials (solid, liquid glass, frosted, neon, outline, chrome, clay, prism), any colour, size, turn, fade and background.
- **Hours and minutes** can have their own colours. Hindi numerals too.
- **Date, battery, alarm, world clock** or your own words beside the time.

## Set it up

1. Open the APK and tap **Install**. If Play Protect says "App scan recommended", tap **Scan app**, wait a few seconds, then **Install**. ("Don't install app" ends in "App not installed".)
2. Open a wallpaper and tap **Use → Everywhere → Set wallpaper**.
3. On the **Always-on** page, allow the three things it lists. If "Display over other apps" is greyed out, open App info, tap ⋮, then **Allow restricted settings**.

On some phones (OPPO, Xiaomi, vivo and others) you may also have to allow auto-start or showing on the lock screen.

## Good to know

- Bloom has been tested on an Android emulator only, not yet on real phones. If something is off on yours, please [open an issue](https://github.com/amit-tiwari26/bloom/issues/new) with the phone model and Android version.
- Android does not let apps draw on the phone's built-in always-on display. Bloom keeps the screen on and dims it instead, which uses more battery than the built-in one.
- Your PIN or fingerprint still does the unlocking.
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

The code is [MIT](LICENSE). Photos, fonts and the depth model have their own licences: see [THIRD_PARTY.md](THIRD_PARTY.md).
