# KarFM

**[Visit the KarFM landing page](https://imranxwe2.github.io/KarFM/)** · **[Download Android APK](https://imranxwe2.github.io/KarFM/KarFM-1.0-debug.apk)**

The downloadable APK is a debug build for testing. The web page includes an interactive speed-volume simulation.

An Android local music player with Bluetooth media playback and optional GPS-based volume adjustment.

The neon interface separates **Drive**, **Sound** and **Library**. Drive contains playback and the speed curve, Sound contains the equalizer and Bluetooth options, and Library manages local files.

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
2. Open KarFM and select **Add audio files**. Choose downloaded audio from the device’s file picker.
3. Select a track and set the base volume. Playback continues in the background and supports media controls.
4. Turn on **Automatic volume** and grant precise location permission. GPS speed is used while music plays. Device location must be enabled.
5. Drag the graph points or use the point sliders. Each point specifies extra volume as a percentage of the phone’s full media-volume range at the indicated speed in km/h. Values between points are interpolated. Points remain nondecreasing.
6. Turn automatic volume off to restore the base volume. A base volume of zero remains muted.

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
