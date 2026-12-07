# Changelog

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
