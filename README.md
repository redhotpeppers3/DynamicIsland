# Island — iPhone-style Dynamic Island for Android

A native Android app (Kotlin + Jetpack Compose) that draws a Dynamic Island over your
status bar, around the front camera, and shows live activities in it with iOS-style
spring morphing.

## What it does

When nothing is happening the island hides inside your camera hole. Anything that happens
**grows out of the camera** with iOS-style springs, then shrinks back into it.

**Live activities**: up to two show at once (the second splits off as a small circle).
Expand one and swipe sideways to page through the rest.

| Activity | Compact | Expanded |
|---|---|---|
| Now playing (any media app) | Album art + waveform in the album's colour | Art, title, scrubber, ⏮ ⏯ ⏭ |
| Calls (phone + VoIP) | Green phone + timer | Caller, timer, hang up / Decline + Accept |
| Timers & stopwatches | Orange timer counting | Big timer + the app's buttons (Pause, Cancel…) |
| Navigation (Maps etc.) | Turn arrow + distance | Next instruction |
| Downloads & progress | Progress ring | Title, % and bar |
| Other ongoing apps (opt-in) | App icon + title | Title, text and the app's buttons |

**Alerts**: notifications (previews hidden when locked), charging, low battery,
silent/vibrate, Bluetooth headphones with battery, Do Not Disturb.

**Lock screen**: a Face ID-style scan when the screen turns on locked, which turns into a
checkmark (and your photo, if you set one) when you unlock. A padlock appears otherwise.
It's an animation only; your phone's own lock does the unlocking.

**Search**: swipe down from the camera for Spotlight-style search covering apps, settings
shortcuts, a calculator and web search.

**Gestures**: tap opens the app. Long-press or swipe down expands. Swipe sideways switches
activities. Tap the circle to swap. Swipe up or tap outside closes.

**Settings**: camera auto-alignment with fine nudges (or manual placement), idle style,
sizes, bounce and speed, timings, every activity and alert on or off, lock-screen photo and
name, search engine and sources, and per-app on/off.

## Build

Open the folder in Android Studio (Ladybug or newer) and press Run, or from a terminal:

```bash
./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk
```

Push the folder to GitHub and the included workflow (`.github/workflows/build.yml`) builds
the APK for you. Download it from the run's **Artifacts**.

## Set up on the phone

1. Install the APK and open **Island**.
2. **Island overlay → Enable**: turn on *Dynamic Island* under Accessibility.
   On Android 13+ a sideloaded app's toggle may be greyed out. Go to *App info → ⋮ →
   Allow restricted settings*, then try again. The settings screen has a button for this.
3. **Notifications & media → Enable**: allow notification access.
4. Tap **Fit to camera** to centre the island on your punch-hole camera, then fine-tune
   with the sliders. The island updates live while you drag.
5. Use the **Try it** buttons to see every state.

## Why these permissions

* **Accessibility service.** On Android, only an accessibility overlay can draw *on top of*
  the status bar and inside the camera cutout. The service is set to
  `canRetrieveWindowContent=false`, so it cannot read your screen.
* **Notification access.** This is the only way to read other apps' MediaSessions
  (now playing), call notifications and notification alerts. Nothing leaves the device,
  and the app has no internet permission.

## Code map

```
app/src/main/java/com/island/dynamic/
  data/        IslandModels (media, call, alerts), IslandRepository (state), IslandSettings
  service/     IslandAccessibilityService (hosts window), NotificationService,
               MediaSessionTracker, SystemEventsMonitor (charger, battery, ringer)
  overlay/     IslandOverlay: WindowManager window that sizes itself to the island
  ui/island/   DynamicIsland (morph and gestures), IslandViews (every layout), IslandActions
  ui/          MainActivity (setup and settings), Demo
```

Tuning the feel: the springs are `WidthSpring` / `HeightSpring` at the top of
`DynamicIsland.kt`, and the sizes for each state are in `IslandContent.size()`.

## Limitations

* The camera position comes from the cutout your phone reports (exact on Android 12+).
  If yours reports nothing, turn off "Follow camera automatically" and place it by hand.
* With a corner camera, wide views slide toward the middle so they stay on screen.
* Fullscreen video: the island stays visible in portrait unless you turn it off. It hides in
  landscape by default.
* Answer/Decline for calls uses the dialer's own notification buttons. Most dialers
  (Google Phone, Samsung, WhatsApp, Telegram) expose them.
