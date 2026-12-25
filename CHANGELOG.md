# Changelog

## 3.2.1

- Fixed: on newer Android with a camera cutout the clock at the top of the settings was small, and the date ran into the battery.

## 3.2.0

- Fixed: on some phones with Android 11 and older the outage hours and the Kyiv clock were two or three hours off.
- **Klokko updates itself.** A new version installs itself while neither the settings nor the clock is on the screen, on any network. Android asks once to allow it.
- Where the phone wants a confirmation (Xiaomi, Redmi and POCO with MIUI or HyperOS, Android 11 and older), a notification tells about the new version and leads to it.
- Settings, Behaviour: the update switch now turns the automatic updates on and off.

## 3.1.1

- Corrected wording in the Russian texts.

## 3.1.0

- **Settings wear the colour of your clock.** The ground is a deep shade of the colour you picked, the
  clock itself runs from edge to edge at the top, headings are larger and rows no longer sit in boxes.
- Fixed: on Xiaomi, Redmi and POCO phones the update ended with "INSTALL_FAILED_ABORTED". They do not
  let an app update itself silently, so there the installer's own window opens.

## 3.0.1

- **Calls no longer hang on screen.** Messengers often leave their call notification behind after
  the call ends; Klokko used to keep showing the incoming call card or the green pill because of
  it. Now a call is shown only while the phone is really ringing or talking, and Klokko checks it
  again every few seconds until it is gone.
- Alarms: a running timer or a snoozed alarm is no longer taken for a ringing one.
- **Notification cards leave with the notification.** Once it is read, swiped away or answered on
  another device, the card at the top goes at once instead of staying for its full time.
- Silent and minimised notifications, and quiet updates of ones already shown (counters, "3 new
  messages"), no longer pop up a card. Minimised ones are left out of the icon row too.
- **Sales are not orders.** Discounts, promo codes and news from Rozetka, Bolt, Glovo and other
  shop or taxi apps no longer show up as a delivery on **On the way**. An app's notification
  counts only when it looks like an order, a parcel or a ride.
- Yandex apps other than taxi and food, and Rocket.Chat, are no longer taken for delivery apps.

## 3.0.0

- **Arrange the screen yourself.** Long press the widgets page and it turns into an editor: drag
  widgets around, pull a corner to make them bigger or smaller, tap one to swap it, add new ones or
  remove them. Widgets snap to a grid that turns with the phone. **Two halves** brings back the
  classic flip-through stacks.
- **Live card.** A delivery, a taxi ride or a route in Google Maps, Waze and other navigators now
  shows up as a big card at the bottom of every page, with the arrival time and progress; the page
  above makes room for it. Android 16 live updates are read too, with their coloured trip legs,
  stops and the moving car on the bar. The arrow folds the card into a small pill in the corner;
  a new order or trip opens it again. The delivery page is now called **On the way**.
- **New player styles.** **Cover** puts the album art over the whole screen, slowly drifting, with
  the line being sung over it; the buttons come up with a tap. **Queue** shows what plays next with
  covers; tap a track to jump to it. Both are added to your music styles.
- **Your own clock faces.** **Clocks → My faces → Create a face**: choose one of eleven fonts, a
  colour (gradient, accent, two colours, white or your own hue), a layout (centre, hours over
  minutes, corner, with an info column), the size, date, seconds and info line. Up to six faces,
  each with a live preview.
- New settings: **Music → On the way → Live card** and **Navigation**.

## 2.5.0

- Calls show up on Klokko. An incoming call opens a full-screen card with the caller's name and
  photo and big **Answer** and **Decline** buttons, for the phone app and for messengers that use
  Android's call style. During a call a small green pill with its length stays in the corner; tap
  it to return to the call.
- Ringing alarms and timers from other apps get the same card, with their own buttons (snooze,
  stop) and a bell.
- Klokko's quiet mode no longer silences callers. While Klokko is on screen, calls from anyone,
  repeat callers and alarms always get through; your own Do not disturb rules are put back when
  Klokko closes. Without access to those rules Klokko does not turn on quiet mode at all.
- A ringing call or alarm wakes Klokko from the dark pocket and timeout state.
- Klokko no longer opens by itself during a call (phone or app) or while an alarm rings, for
  example when the screen turns off near your ear.
- Klokko updates itself. Once a release is out on GitHub, the settings show a card with what is
  new and an **Update** button; Klokko downloads the APK, checks its SHA-256 and signing key, and
  hands it to Android to install. It checks twice a day at most and can be turned off in
  **Behaviour → Updates**. From now on there is no need to download APKs by hand.
- New: notification icons. While notifications are waiting, small monochrome app icons sit at the
  bottom edge of the screen, one per app, so you can see at a glance what has come in. Tap an icon
  to read the newest one. Turn it off in **Widgets → Notification icons**.

## 2.3.0

- New option **Auto start → Only on a wireless charger**. With it on, Klokko opens by itself only
  on MagSafe and other wireless stands; on a cable the phone locks and sleeps as usual, and the
  screen saver steps aside too. You can still open Klokko by hand from the app or the tile.
- Klokko is now signed with a new key. Uninstall the old Klokko before installing 2.3.0 and set
  it up again; settings cannot move over from 2.2.x or from the old Nocta app.

## 2.2.1

- Air raid alerts come from siren.pp.ua, down to districts and communities. A region turns red
  only for a region-wide or district alert; long community alerts, like the shelling of Nikopol,
  are listed under it and no longer keep the alert on all day.
- Pick your district in **Ukraine and morning → District** to see only the alerts that concern you.
- If no fresh alert data arrives for five minutes, Klokko stops showing the old state.
- The screen no longer switches to the alert page by itself. The alert pill and vibration stay.

## 2.2.0

- New name and package: Klokko. Settings move over from the old version on the first start.
