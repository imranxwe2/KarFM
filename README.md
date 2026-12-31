# KarFM – Android Car Music Player with Speed-Linked Remix

**[Visit the KarFM landing page](https://imranxwe2.github.io/KarFM/)** · **[Download Android APK 1.2](https://imranxwe2.github.io/KarFM/KarFM-1.2-debug.apk)** · **[Drive Mode guide](https://imranxwe2.github.io/KarFM/drive-mode.html)**

The downloadable APK is a debug build for testing. The web page includes an interactive speed, intensity and gain simulation.

KarFM is an Android car music player with speed-linked remixing and automatic volume based on GPS driving speed. Drive Mode is on by default and asks for precise location permission. You can turn it off at any time.

The neon interface separates **Player**, **Drive Mode**, **Sound** and **Library**. Drive Mode adds a continuous, speed-linked remix and a parked test console.

See [RESEARCH.md](RESEARCH.md) for comparable products, reliability behavior and a device test checklist.

## Build

Install JDK 17, Gradle 8.9 and Android SDK Platform 35 with the Android SDK build tools. Android Studio can manage the SDK and provide the JDK. Configure `ANDROID_HOME` or create a local `local.properties` containing `sdk.dir` pointing to your SDK directory.

From the project folder, run

```powershell
gradle :app:assembleDebug
```

The APK will be at `app/build/outputs/apk/debug/app-debug.apk`. Install it on an Android 8.0 or newer phone. The project uses Android Gradle Plugin 8.7.3. The first build requires internet access for build dependencies.

## Website

The static landing page lives in `docs/`. Open `docs/index.html` locally or serve the folder with `python -m http.server --directory docs`. GitHub Pages can publish the `main` branch’s `/docs` folder.

## Use

1. Pair the phone with the car using the phone’s Bluetooth settings and select the car’s Bluetooth media input.
2. Open **Library → Add music folder** and select a folder in Android’s document picker. Subfolders are included. You can still use **Add audio files** for individual tracks.
3. Select a track and set the base volume. Playback continues in the background and supports media controls.
4. Drive Mode is on by default. Grant precise location permission when prompted and enable device location. The **Legacy volume boost** control in Player is mutually exclusive with Drive Mode.
5. Drag the intensity graph points vertically. The grid marks every 5 km/h, while playback uses a continuous curve. Enable **Parked speed test** to simulate speed while stationary. Leaving the screen ends the simulation.
6. Folder tracks play normally until analysis completes. The Library shows each track’s estimated tempo, energy bands, pitch estimates and selected sections, or its flat status.

## Drive Mode behavior

The default curve eases from calm playback through the build to the high-energy section near 100 km/h. Intensity and volume stop rising at 120 km/h. The player’s gain moves from 85% of the chosen level at 0 km/h to 90% at 100 and 100% at 120. Changes are eased, with a dwell and a dead band around section changes. A flat track keeps its original tempo and arrangement and receives only the volume curve. Missing GPS or unfinished analysis falls back to normal playback.

Analysis decodes audio locally and estimates tempo from onsets, low/mid/high energy and pitch proxies, and four-bar section energy. It selects a calmer region, a rising region and a high-energy region. Section changes use a second player and a crossfade at the next estimated bar boundary. Existing high frequencies are gently emphasized and a quiet, synthesized noise accent follows the estimated beat. No song files are included in the app.

These are signal-based estimates. The analyzer assumes 4/4 and estimates beat phase without identifying a reliable musical downbeat. A selected high-energy section may not be a genuine beat drop. Android playback, audio effects and Bluetooth latency vary by device, so exact beat alignment and inaudible transitions require listening tests on the target phone and car. The percussion is generated separately and may drift on some routes. Use the test slider only while parked.

## Folder access and background work

KarFM uses Android’s Storage Access Framework with a persisted read-only tree grant. It never edits source files. It rescans on provider notifications, while the service is active, and through a periodic Android job. File size and modification time identify changes. If a provider omits those fields, KarFM hashes the file to detect changes. A failed scan retains the previous library snapshot until access returns.

Android may restrict selection of storage roots, Downloads and other protected locations. Providers may revoke grants, omit change notifications, or require network access to open cloud files. Reading a cloud-backed file may download it. Android can defer or stop background jobs, and force-stopping the app prevents jobs until it is opened again. Completed analysis is cached and unfinished tracks can be processed on a later run. Remove and re-add a folder if its permission is revoked.

## How it works

The phone’s GPS supplies speed directly. No Google Maps account or API key is needed. GPS can be inaccurate indoors or in tunnels. KarFM returns to the base volume after speed data becomes stale. Automatic changes are limited to one device volume step or three in-app gain percentage points every two seconds. The output is capped at the maximum.

KarFM adjusts Android’s media stream volume. Whether this also changes the car’s physical volume depends on the phone, Bluetooth absolute-volume support and the head unit. Some cars keep independent volume controls or ignore phone volume changes. Test the connection while parked. Set a comfortable base volume and avoid excessive listening levels.

## Bluetooth compatibility and fallback

Pair the phone in Android settings and select Bluetooth audio on the car. KarFM uses Android’s media route and displays the reported output during playback on Android 9 and newer.

If the car’s volume does not follow the phone, turn on **In-app gain mode**. This changes KarFM’s own playback level from 0 to 100%, and the speed curve works in that mode too. It can reduce the source level and raise it back toward 100%. It cannot turn up the car’s amplifier or amplify beyond the original source level. Set a comfortable upper listening level on the car while parked, then use the app’s base gain and curve.

To try separate phone and car volume controls:

1. Open Android **Settings → About phone** and tap **Build number** seven times. Some phones place it under Software information.
2. Open **Settings → System → Developer options**. Look for **Disable absolute volume**, sometimes under Bluetooth or Networking.
3. Turn **Disable absolute volume** on, if available. Disconnect and reconnect Bluetooth, then test the phone and car controls at low volume.
4. If the result is worse, turn the setting off and reconnect. Availability and behavior vary by manufacturer and Android version. Some phones have a per-device volume synchronization setting instead.

If the car lacks Bluetooth media playback, KarFM cannot add that capability to the head unit. An appropriate Bluetooth-to-AUX receiver can provide an audio input if the car has an AUX input. A compatible wired connection is another option. Select the matching input on the car.

## Equalizer

Select a track to detect the device’s available EQ bands, then enable **Equalizer**. Each slider displays its center frequency and gain in dB. Tap the frequency label to enter a whole-number dB value directly. Settings persist locally and **Reset EQ to 0 dB** flattens the bands. The app limits adjustments to the device’s supported range, up to ±12 dB, and reduces player gain to leave headroom for positive boosts.

The Android audio effect may be unavailable or bypassed on some devices and routes. Check the status in KarFM and test while parked. The car’s own EQ remains independent.

The app stores the selected file references and curve locally. It does not upload location or audio. Supported audio formats depend on the device’s Android media decoders. The app uses a foreground service during playback and pauses when Android reports an audio-output disconnect.

## Checks

With a JDK installed, run the standalone curve tests in PowerShell

```powershell
New-Item -ItemType Directory -Force "$env:TEMP\karfm-test" | Out-Null
javac -d "$env:TEMP\karfm-test" app/src/main/java/app/karfm/VolumeCurve.java tests/VolumeCurveTest.java
java -cp "$env:TEMP\karfm-test" VolumeCurveTest
```

For device testing, verify file selection survives a restart, playback and pause work with Bluetooth controls, the graph persists after reopening, and volume returns to the base when GPS is lost or automatic volume is disabled. Check speed behavior as a passenger or in a controlled test environment.
