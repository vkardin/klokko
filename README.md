<!-- header:start -->
<p align="center"><img src=".github/assets/banner-en.png" alt="Klokko: A calm clock while your phone charges" width="100%"></p>

<p align="center">
<a href="https://github.com/vkardin/klokko/releases/latest"><img src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/button-klokko-download-en.svg" height="46" alt="Download"></a>
<a href="https://vkardin.github.io/klokko/"><img src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/button-klokko-site-en.svg" height="46" alt="Website"></a>
</p>

<p align="center">Android 8 and newer · free · MIT<br>
<b>English</b> · <a href="README.ru.md">Русский</a> · <a href="README.uk.md">Українська</a></p>
<!-- header:end -->

**Klokko** is a calm standby screen for Android while the phone is charging: clock faces, widgets, music with synced lyrics, weather, air raid alerts and the power outage schedule for Ukraine. Pure black, smooth and light on battery.

## Install

Download `Klokko-<version>.apk` from the [latest release](https://github.com/vkardin/klokko/releases/latest)
and open it on your phone. Android asks to allow installs from your browser or file manager the first time.
A Google Play listing is planned.
After that the app updates itself while it is closed; Android asks once to allow it.

If a switch in **Access** is greyed out, open **App info → ⋮ → Allow restricted settings** and try again.
Android applies this to every app installed from a file.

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

## Feedback and support

- Bugs and ideas: [GitHub Issues](https://github.com/vkardin/klokko/issues)
- The program is free. If it helps you, you can support it on [Ko-fi](https://ko-fi.com/vkardin) or [Donatello](https://donatello.to/vkardin). A star here helps too.

## License

[MIT](LICENSE) © vkardin

Klokko bundles the Outfit, Onest, Unbounded, Bebas Neue, DM Serif Display and JetBrains Mono
typefaces, licensed under the SIL Open Font License.

<!-- project-family:start -->
## More programs

<p><a href="https://vkardin.github.io/video-glow/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-video-glow-en.svg" alt="Video Glow: Soft light around the video, in the colours of the picture"></a><a href="https://vkardin.github.io/leveler/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-leveler-en.svg" alt="Leveler: You hear the dialogue, explosions don’t blast"></a><a href="https://vkardin.github.io/snapt/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-snapt-en.svg" alt="Snapt: A screenshot in one key, arrows right on top"></a><a href="https://vkardin.github.io/video-drift/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-video-drift-en.svg" alt="Video Drift: Video in a small window above everything else"></a><a href="https://vkardin.github.io/koly/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-koly-en.svg" alt="Коли Є: When the power goes off, and when it is back"></a><a href="https://vkardin.github.io/porih/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-porih-en.svg" alt="Поріг: A courier’s route right to the door, with the intercom code"></a><a href="https://vkardin.github.io/blackoutmode/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-blackoutmode-en.svg" alt="BlackoutMode: Your laptop lasts until the power is back"></a><a href="https://vkardin.github.io/tukk/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-tukk-en.svg" alt="Tukk: Shake the phone, the flashlight is on"></a><a href="https://vkardin.github.io/uni-homebot/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-uni-homebot-en.svg" alt="UNI: Your home server answers in Telegram"></a></p>

<p align="center"><a href="https://vkardin.github.io/">All programs</a> · <a href="https://github.com/vkardin">github.com/vkardin</a></p>
<!-- project-family:end -->
