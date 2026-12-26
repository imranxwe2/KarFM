# KarFM research and reliability

## Comparable products

The following are publicly described product features. No third-party code or artwork is included.

| Product | Useful idea | KarFM implementation |
| --- | --- | --- |
| [Speed Comp](https://play.google.com/store/apps/details?id=com.expressdevel.speedcompensatedvolume) | Adjustable speed thresholds and Bluetooth volume compensation | Editable speed curve, gradual changes and an automatic ceiling |
| [Musicolet](https://musicolet.net/) | Offline playback, output-specific EQ and sleep timer | Local file library, Bluetooth/wired/speaker EQ profiles and sleep timer |
| [Poweramp](https://powerampapp.com/) | Per-output sound settings and EQ headroom | Output profiles, dB editing, presets and positive-gain headroom |

These are design references. KarFM does not implement every feature of these products. Its output profiles are grouped by route type, so two Bluetooth cars currently share one Bluetooth profile.

## Failure behavior

| Situation | Behavior |
| --- | --- |
| GPS missing or stale | Return to base volume after 10 seconds without a fresh speed fix |
| Sudden speed change | Smooth speed and limit automatic volume changes every two seconds |
| Bluetooth route lost | Pause when Android reports an audio disconnect or a previously observed Bluetooth route is lost |
| Car ignores phone volume | Offer in-app gain mode and a Bluetooth setup guide |
| Unreadable audio | Try the next track, stop after one pass through the library |
| Audio focus interrupted | Pause, and resume after a transient interruption if focus returns |
| Playback interrupted | Save track and position periodically; pressing Play after reopening resumes where possible |
| EQ unavailable | Continue playback and show the EQ status |
| Excessive automatic boost | Cap automatic increases at the configured ceiling without lowering the manual base |
| Sleep timer expires | Pause playback |

Android may kill the process without calling cleanup. In system-volume mode this can leave the media stream at its most recent volume. In-app gain mode avoids changing the system stream and is recommended when that matters. No app can guarantee control of an independent car amplifier or detect every head unit’s volume behavior.

## Device test checklist

- Pair and disconnect a real car, checking for unexpected phone-speaker playback.
- Test both gain modes and check whether other apps’ volume changes in system mode.
- Disable GPS, enter a tunnel or deny location permission and verify base-volume recovery.
- Try missing files, revoked file access and an unsupported codec in a mixed queue.
- Test a call or navigation interruption, lock-screen controls and background playback.
- Change output routes and verify EQ settings return for each route type.
- Test with a low automatic ceiling and with a manual base above the ceiling.
- Check timer expiration and playback resume after app restart.
- Repeat on Android 8/9 and a recent Android version, including a phone with separate Bluetooth volume controls.

These checks require an Android device and compatible car or Bluetooth receiver.
