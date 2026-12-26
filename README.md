<div align="center">

# Glow HUD

**Turn an Android phone into a head-up display for any car.**

Lay it flat under the windshield and read your speed and next turn in the glass,<br>straight from Google Maps.

![Android 8+](https://img.shields.io/badge/Android-8%2B-55FF8C?style=flat-square&labelColor=0b0f0d)
![APK 76 KB](https://img.shields.io/badge/APK-76_KB-3DEBFF?style=flat-square&labelColor=0b0f0d)
![No libraries](https://img.shields.io/badge/libraries-none-FFC533?style=flat-square&labelColor=0b0f0d)
![Java 17](https://img.shields.io/badge/Java-17-FF5CB6?style=flat-square&labelColor=0b0f0d)

<a href="docs/glow-hud.mp4"><img src="docs/film.gif" width="800" alt="A night drive: a phone on the dashboard lights up, and speed, turns and a flyover sign appear in the windshield"></a>

[**▶ Watch the video, with sound**](docs/glow-hud.mp4)

<sub>The city is computer-made and the image in the glass is shown larger than life. The display itself is drawn by the app.</sub>

[**Download the app**](../../releases/latest) · [How to use it](#use-it-with-google-maps) · [How it works](#how-it-works) · [Build it](#build)

</div>

## What you get

- **Google Maps in the glass.** Next turn, distance, street and arrival time, read from Maps' own navigation notification. Waze is read the same way.
- **The road ahead, drawn live.** Real streets and bends from OpenStreetMap, with your route lit up.
- **Flyovers and underpasses.** A sign and a voice tell you to **go up**, **go down**, **stay up** or **stay down** before the road splits.
- **Speed limits, speed cameras and bumps**, where OpenStreetMap has them.
- **Acceleration and braking** in g, from the phone's own sensors. It learns which way the car points, however the phone lies.
- **Live car data**, if you have a Bluetooth ELM327 adapter: revs, throttle, coolant and battery.
- **Its own navigation** with search, lanes and voice, for when you don't want to use Maps.
- **Updates itself** from this page, when you say so.
- **76 KB.** No libraries, no account, no ads, no tracking.

<div align="center">
<img src="docs/demo.gif" width="640" alt="The display itself, approaching a left turn: speed, limit, lanes, distance and the road ahead">
</div>

## Four styles, any colour

| Runway | Classic |
| :---: | :---: |
| <img src="docs/runway.png" alt="Runway style: large speed, 3D road, lanes and an underpass sign"> | <img src="docs/classic.png" alt="Classic style: speed in the middle, turn on the left, map on the right"> |
| **Sport** | **Street** |
| <img src="docs/sport.png" alt="Sport style: revs on the left, acceleration on the right, road in the middle"> | <img src="docs/street.png" alt="Street style: round speed gauge, mini map and turn panel"> |

These pictures are from the built-in demo drive, so the streets and car data are made up.

| On the HUD | Does |
| --- | --- |
| Swipe sideways | Change style |
| Swipe up or down | Change colour |
| Double tap | Mirror on or off, for the windshield or for looking at the phone itself |

## Install

1. On the phone, open [the newest release](../../releases/latest), download `GlowHUD.apk` and open it. Android asks once to
   allow installs from your browser.
2. Open Glow HUD and tap **Allow notification access**. If the switch is greyed out (Android 13 and newer), go to
   **App info**, tap the three dots, choose **Allow restricted settings**, and try again.
3. Tap **Turn off Maps' floating window**, so that Maps' small picture does not cover the HUD.

Not in the car? Tap **Try a demo drive**.

### Updates

The start screen says when a newer version is out. Tap **Update**, and Android asks you to confirm. The first time, Android
also asks you to allow Glow HUD to install apps. The app only installs a file that is complete, newer, and signed with the
same key. It looks at most twice a day, never while the HUD is on, and you can switch it off at the bottom of the start screen.

## Use it with Google Maps

Start navigation in Google Maps on the same phone, then open Glow HUD and tap **Start HUD**.

Google Maps only tells other apps its **next** step. To see the whole route ahead, and the flyover signs, give Glow HUD
the destination too:

- In Google Maps, tap the place, then **Share**, and choose **Glow HUD**. Then choose **With Google Maps**.
- Or search for it under **Where to?** in Glow HUD, and choose **With Google Maps**.

> [!NOTE]
> The road beyond Maps' next turn comes from OSRM, a different route planner, so it can differ from Maps further on.
> If the two disagree, follow Google Maps and the road signs.

## How it works

```mermaid
flowchart LR
    maps["Google Maps<br>notification"] --> nav["Read the words<br>and the arrow picture"]
    phone["GPS, motion and<br>air pressure sensors"] --> engine
    osm["OpenStreetMap<br>streets"] --> match["Which street,<br>and which level?"]
    osrm["OSRM route"] --> match
    obd["ELM327 adapter<br>(optional)"] --> engine
    nav --> engine["Engine"]
    match --> engine
    engine --> hud["HUD, mirrored<br>for the glass"]
    engine --> voice["Voice"]
```

| Shown | Source |
| --- | --- |
| Speed | GPS |
| Next turn, distance, arrival time | Google Maps' or Waze's notification, or the built-in route |
| Up or down at flyovers | OpenStreetMap along your route; air pressure helps tell the levels apart |
| Limits, street names, streets, cameras, bumps | OpenStreetMap, through Overpass |
| Search, and the route with lanes and voice | Photon and OSRM |
| Acceleration and braking | Motion sensor and GPS |
| Song | Android's media sessions |
| Revs, throttle, coolant, battery | Bluetooth ELM327 adapter |

Android has no way for one app to read another's route, so Glow HUD reads the notification that Maps shows while it
navigates: the text in many languages, and the turn arrow from its pixels.

## Privacy

There is no Glow HUD server, account, or analytics. Notification access technically covers every notification; the app only
uses those from Google Maps and Waze, and the song that is playing. To work, it asks these public services:

| Service | Receives |
| --- | --- |
| Overpass | The area around you, to load its streets |
| OSRM | Your position and destination, to plan a route |
| Photon | What you search for, and your position to about 1 km |
| GitHub | Only the question whether there is a newer version |

A place shared from Google Maps may also be looked up through its link and through Android's own address search.

## Good to know

- Limits, cameras and bumps are only as complete as OpenStreetMap is in your area.
- Drivers may not use speed camera warnings in Germany. They start switched off there, and you decide. In Switzerland and
  France they stay off.
- Google can change its notification at any time, and the reading may then need an update.
- This is a young project. The car adapter and Waze support have not yet been tried with the real thing. Reports are welcome.

> [!WARNING]
> Set everything up before you drive, keep your eyes on the road, and check that a windshield display is legal where you are.

## Build

You need JDK 17 and the Android SDK (platform 34).

```bash
./gradlew assembleRelease   # app/build/outputs/apk/release/app-release.apk
tests/run.sh                # 336 checks for the logic that needs no phone
```

Without the project's private key the build is signed with your own debug key. It works the same, but Android only installs
it after you remove a copy signed with another key. To use your own key, put a `keystore.properties` next to `build.gradle`:

```properties
storeFile=my.jks
storePassword=...
keyAlias=...
```

### Publish a new version

The app compares the release's tag with its own version, and downloads the `.apk` attached to the release.

1. Raise `versionCode` and `versionName` in `app/build.gradle`.
2. Build with the project's key, and name the file `GlowHUD.apk`.
3. `gh release create v1.5 GlowHUD.apk --title "Glow HUD 1.5" --notes "What is new"`, with the same number as `versionName`.

A fork should put its own repository in `REPO` in `app/build.gradle`, so that it does not look for updates here.

## Credits

Map data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), through
[Overpass](https://overpass-api.de), [Photon](https://photon.komoot.io) and [OSRM](https://project-osrm.org).
The idea was inspired by Halo HUD. Glow HUD is an independent project, not connected with Google, Waze or Halo HUD.

## Licence

[MIT](LICENSE). Use it, change it and share it, as long as you keep the licence text.
