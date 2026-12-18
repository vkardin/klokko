<div align="center">

<img src=".github/assets/banner-en.png" alt="Klokko: A calm clock while your phone charges" width="100%">

**A calm standby screen for Android while the phone is charging.**

Clock faces, widgets, now playing with synced lyrics, weather, air raid alerts and the power outage schedule for Ukraine.<br>
Pure black, smooth and light on battery.

**[Website](https://vkardin.github.io/klokko/) ([RU](https://vkardin.github.io/klokko/ru/), [UA](https://vkardin.github.io/klokko/uk/)) · [Releases](https://github.com/vkardin/klokko/releases) · [Report a bug](https://github.com/vkardin/klokko/issues)**

[![License: MIT](https://img.shields.io/badge/license-MIT-FF9E7A.svg)](LICENSE)
![Android](https://img.shields.io/badge/Android-8.0%2B-7A5CFF.svg)
[![Release](https://img.shields.io/github/v/release/vkardin/klokko?include_prereleases&color=FF9E7A)](https://github.com/vkardin/klokko/releases)
![Java](https://img.shields.io/badge/made%20with-Java-B07219.svg)

</div>

## Why Klokko

- **Calm.** True black, soft colors and a dim red night mode that won't keep you awake.
- **Opens by itself.** Over the lock screen as soon as the phone goes on the charger, or always, like an always-on display.
- **Light on battery.** Redraws only as often as the face needs; the saver style kicks in on battery.
- **Small.** No libraries at all: one view drawn on a canvas, plain Android framework.

## Pages

Swipe sideways to switch pages, up and down to change the style of the page.

| Page | What it shows |
| --- | --- |
| Clock | 32 faces: analog, digital, flip, LED, in words, binary, moon, day progress and more, plus your own: pick the font, colour and layout |
| Widgets | 18 widgets: calendar, events, battery, weather, alarm, world clock, notifications, exchange rates, air quality, sun and moon. Two flip-through halves, or any layout: long press to move and resize them right on the screen |
| Weather | Three views: everything, big, and sky |
| Music | Lyrics, the cover over the whole screen, the queue, vinyl, spectrum or glow, with big buttons, like, shuffle, repeat and seeking |
| Ukraine | Air raid alerts for your region or district with a map, and the outage schedule for your group |
| Photos | A photo frame with a clock, full screen, side by side or as instant film |
| Timer | Timer and stopwatch |
| On the way | Orders, rides and routes: Glovo, Bolt, Wolt, Uklon, Google Maps, Waze and Android 16 live updates |

Music and On the way show up only while something plays or an order, ride or route is active. Meanwhile the live card
with its progress sits at the bottom of every other page.

## More

- Notification cards with quick replies, Do Not Disturb while Klokko is on screen, and its own vibration.
- Sunrise before the alarm: the screen slowly warms up and gets brighter.
- Its own rotation, even with auto-rotate off, and room for the camera cutout.
- Burn-in protection, pocket detection, a Quick Settings tile and a screen saver mode.
- Colors that follow the wallpaper, or your own.
- English, Ukrainian and Russian.

## Install

Download `Klokko-<version>.apk` from the [latest release](https://github.com/vkardin/klokko/releases/latest)
and open it on your phone. Android asks to allow installs from your browser or file manager the first time.
A Google Play listing is planned.

If a switch in **Access** is greyed out, open **App info → ⋮ → Allow restricted settings** and try again.
Android applies this to every app installed from a file.

## Permissions

| Permission | Why |
| --- | --- |
| Notification access | Now playing, lyrics, notification cards and delivery status |
| Calendar | Upcoming events next to the clock |
| Sound reaction | Bars and glow follow the playing music; Klokko never listens to the microphone |
| Notifications, full-screen notifications | Opening over the lock screen when the phone is charging |
| Display over other apps, no battery restrictions | Optional, make the auto start instant and reliable |
| Internet | Weather, lyrics, exchange rates, alerts and outage schedules |

Nothing is collected or sent anywhere else. Settings stay on the phone.

## Data sources

Weather, geocoding and air quality by [Open-Meteo](https://open-meteo.com), lyrics by [LRCLIB](https://lrclib.net),
exchange rates by the National Bank of Ukraine, air raid alerts by [siren.pp.ua](https://siren.pp.ua)
(or [alerts.in.ua](https://alerts.in.ua) with your own token, and [ubilling.net.ua](https://ubilling.net.ua) as a backup),
outage schedules from the open data of
[Коли Є](https://vkardin.github.io/koly/). Sunrise, sunset and the moon phase are calculated on the phone.

## Building from source

No Gradle: `build.sh` runs aapt2, javac (Java 8), d8, aligns and signs the APK.
You need a JDK, `android.jar` (API 34), `aapt2`, `d8.jar` and `apksigner.jar` in one folder, and Python 3.

```sh
git clone https://github.com/vkardin/klokko
cd klokko
TOOLS=/path/to/android-tools KS=/path/to/release.jks KS_PASS=... ./build.sh
```

The APK is written to `build/Klokko-<version>.apk`.

### Project layout

| Path | Contents |
| --- | --- |
| `src/main/java/.../StandbyRoot.java` | The only view: pages, gestures, cards, rotation and the cutout |
| `StandbyActivity`, `NoctaDream` | Full-screen standby over the lock screen and the screen saver |
| `ChargeWatcher`, `LaunchTile` | Auto start on the charger and the Quick Settings tile |
| `NoctaListener` | Notifications, media sessions and delivery status |
| `Clocks*.java`, `Widgets.java`, `WeatherFaces.java`, `Music*.java` | Faces, widgets and page styles |
| `Custom.java`, `Tiles.java`, `LiveCard.java` | Own clock faces, the free widget layout with its editor, and the live card |
| `Ua*.java` | Alerts, the region map and outage schedules |
| `SettingsActivity`, `Prefs.java` | Settings and their keys |
| `bridge/` | A tiny app that hands settings over from the old package name; not published |

## Contributing

Bug reports and ideas are welcome in [Issues](https://github.com/vkardin/klokko/issues).

## License

[MIT](LICENSE) © vkardin

Klokko bundles the Outfit, Onest, Unbounded, Bebas Neue, DM Serif Display and JetBrains Mono
typefaces, licensed under the SIL Open Font License.

<!-- project-family:start -->

[**vkardin / tools — all projects ↗**](https://vkardin.github.io/)
## More tools by vkardin

| Project | Description |
| --- | --- |
| **[Video Glow](https://vkardin.github.io/video-glow/)** | Ambient light around web videos. Soft glow, LED strips and room colour. [GitHub](https://github.com/vkardin/video-glow) |
| **[Leveler](https://vkardin.github.io/leveler/)** | Even loudness, clearer dialogue, an equalizer and playback speed controls. [GitHub](https://github.com/vkardin/leveler) |
| **[Snapt](https://vkardin.github.io/snapt/)** | Fast, lightweight screenshot tool for Windows, macOS and Linux. [GitHub](https://github.com/vkardin/snapt) |
| **[Video Drift](https://vkardin.github.io/video-drift/)** | Floating video with subtitles, saved playback positions and timestamped notes. [GitHub](https://github.com/vkardin/video-drift) |
| **[Коли Є](https://vkardin.github.io/koly/)** | Power outage schedules for every region of Ukraine: status now, a countdown, today and tomorrow. [GitHub](https://github.com/vkardin/koly) |
| **[BlackoutMode](https://vkardin.github.io/blackoutmode/)** | Keeps a laptop alive through power outages: cuts the draw, counts the time left on battery and power bank. Windows. [GitHub](https://github.com/vkardin/blackoutmode) |
| **[Tukk](https://vkardin.github.io/tukk/)** | Phone gestures for everyday actions: shake for the flashlight, flip for silence. Android. [GitHub](https://github.com/vkardin/tukk) |
| **[UNI](https://vkardin.github.io/uni-homebot/)** | Your home server in Telegram: apps, monitoring, notifications and a Mini App. [GitHub](https://github.com/vkardin/uni-homebot) |

[github.com/vkardin](https://github.com/vkardin) · Independent tools · open source
<!-- project-family:end -->
