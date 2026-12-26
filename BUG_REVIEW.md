# KarFM functional bug review

## Verified

- Android debug APK compiled and packaged successfully with JDK 17, Gradle 8.9 and Android SDK 35.
- Android lint completed with **0 errors and 1 warning**. The remaining warning concerns Android backup data-extraction rules.
- Standalone Java volume tests passed, including 4,434,150 combinations of volume ranges, base levels, ceilings and boosts.
- The generated APK is at `app/build/outputs/apk/debug/app-debug.apk`.
- The HTML lint report is at `app/build/reports/lint-results-debug.html`.

## Fixes

- Restore system volume only when KarFM still owns the automatic adjustment. Preserve changes made by the user or a newly selected output.
- Reject invalid GPS speeds and use the fix timestamp to determine staleness.
- Cancel unfinished playback when paused and time out stalled file preparation.
- Handle failed seek, audio-focus and location operations without crashing the player.
- Keep the playback service during transient audio interruptions, and deactivate the media session when stopped.
- Cache track titles in the player UI and avoid redrawing the graph when its values have not changed.
- Improve graph accessibility, cache drawing objects and move dynamic labels into string resources.

## Still requires device testing

No Android phone, emulator or car was available for interactive testing. In particular, Bluetooth routing, actual head-unit volume behavior, audio effects, foreground-service behavior on manufacturer builds and the visual layout remain unverified on hardware. Use the checklist in [RESEARCH.md](RESEARCH.md).
