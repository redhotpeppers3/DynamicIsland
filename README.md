# Island — iPhone-style Dynamic Island for Android

A native Android app (Kotlin + Jetpack Compose) that draws a Dynamic Island over your
status bar, around the front camera, and shows live activities in it with iOS-style
spring morphing.

## What it does

| State | Compact (around camera) | Expanded (long-press / swipe down) |
|---|---|---|
| **Now playing** (any app with a MediaSession: Spotify, YT Music, podcasts…) | Album art left, waveform right, tinted with the art's colour | Art, title, artist, scrubbable progress bar, ⏮ ⏯ ⏭ |
| **Calls** (phone + VoIP using call notifications) | Green phone + running timer, green waveform | Caller, timer, hang-up button |
| **Incoming call** | Expands on its own | Caller with Decline / Accept |
| **Music + call together** | Island splits off a small circle for the music, like iOS | — |
| **Notifications** | Drops down as a banner for 4.5 s (avatar, app badge, title, text) | Tap opens it, swipe up dismisses |
| **Charging** | "Charging  84% 🔋" pill for 3 s | — |
| **Low battery** | "Low Battery / 20% remaining" banner | — |
| **Silent / vibrate / ring** | Red bell that wiggles + "Silent" | — |

Gestures follow iOS: **tap** opens the app, **long-press** (with a haptic) or **swipe down**
expands, **swipe up** or **tap anywhere else** collapses. The island also bounces slightly
when you press it.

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

* Android can't put content *under* the camera hole, so the island is drawn around it.
  On a centred punch-hole it looks like the iPhone. On a corner camera, move it with the sliders.
* Fullscreen video: the island stays visible in portrait unless you turn it off. It hides in
  landscape by default.
* Answer/Decline for calls uses the dialer's own notification buttons. Most dialers
  (Google Phone, Samsung, WhatsApp, Telegram) expose them.
