# Verification

SoundWaive is tested on device by Christian, in real time, on his Pixel (Tensor G5). Every build from 1.0 through 1.11 was tested that way and passed. Issues he reported were fixed in later builds, as noted below. Builds he has not tested yet are marked awaiting his device test.

CI results are recorded separately. They are not a substitute for a device test.

## 1.0 through 1.11

| Version | Date | Device test | Notes |
| --- | --- | --- | --- |
| 1.0.0 | 2026-11-13 | Tested on device by Christian in real time; passed | Original CrownPulse build. |
| 1.0.1 | 2026-11-13 | Tested on device by Christian in real time; passed | SoundWaive repository integration. |
| 1.1.0 | 2026-11-17 | Tested on device by Christian in real time; passed | Beat grid and onset timing. |
| 1.2.0 | 2026-11-17 | Tested on device by Christian in real time; passed | Photo, GIF and video backgrounds. |
| 1.3.0 | 2026-11-18 | Tested on device by Christian in real time; passed | First pass at the half-tempo BPM bug (a 140 BPM track could read as about 70, or 68.3 on a short preview). Remaining straight-140 case fixed in 1.3.1. Also added a faster GPU export path. |
| 1.3.1 | 2026-11-18 | Tested on device by Christian in real time; passed | Fixed the half-tempo BPM bug: straight 140 BPM songs with a strong 1 and 3 no longer read as 70. |
| 1.4.0 | 2026-11-18 | Tested on device by Christian in real time; passed | Beat effects (rings, punch-in, snare color split). Looks saved before 1.4 picked up the new effects; that compatibility issue was fixed in 1.4.1. |
| 1.4.1 | 2026-11-18 | Tested on device by Christian in real time; passed | Old-looks compatibility fix: looks saved before 1.4 open with the beat effects off, as they were made. Includes 1.3.1. |
| 1.5.0 | 2026-11-18 | Tested on device by Christian in real time; passed | Note color glow and hi-hat sparkles. |
| 1.6.0 | 2026-11-18 | Tested on device by Christian in real time; passed | Ripple on hits and rainbow edge. |
| 1.7.0 | 2026-11-18 | Tested on device by Christian in real time; passed | Flash on drops and light rays. |
| 1.8.0 | 2026-11-18 | Tested on device by Christian in real time; passed | Build-up before drops and tilt on beats. |
| 1.9.0 | 2026-11-18 | Tested on device by Christian in real time; passed | Bounce on beats and orbit dots. |
| 1.10.0 | 2026-11-18 | Tested on device by Christian in real time; passed | Sound blob and star warp. |
| 1.11.0 | 2026-11-18 | Tested on device by Christian in real time; passed | Sound wave line and ring. |

### Issues found in device testing

- **Half-tempo BPM**, fixed in 1.3.1. A 140 BPM track could read as about 70, or 68.3 on a short preview. 1.3.0 added an octave check so half-time grooves and the short preview no longer landed on the half tempo. 1.3.1 finished the fix: straight 140 BPM songs with a strong 1 and 3 no longer read as 70.
- **Old-looks compatibility**, fixed in 1.4.1. Looks saved before 1.4 picked up the new beat effects (rings, punch-in and snare color split). 1.4.1 keeps those looks as they were made, with the new effects off.

Everything else Christian tested on 1.0 through 1.11 worked smoothly.

## 1.12.x through 1.19.0

These builds are awaiting Christian's device test.

| Version | Date | Device test | Notes |
| --- | --- | --- | --- |
| 1.19.0 | 2026-12-16 | Awaiting Christian's device test | Neon-city side-scroller with a per-track LevelSpec (city, boss, one rule), boss gating on build-up drops and energy peaks, lyric cues from the 8-bit library and an optional CRT pass. Compile-checked and JVM-tested on the development box; two 15 s sample exports rendered from the demo song. Awaiting CI and Christian's on-device test. |
| 1.18.0 | 2026-12-15 | Awaiting Christian's device test | 8-bit side-scroller preset: an original pixel-art platformer generated from the beat grid, kick, hits, energy, sections and drops, drawn as the scene layer through the shared renderer (preview, CPU and GPU export, Release Pack). Not built or run locally; awaiting CI and Christian's on-device test. |
| 1.12.0 | 2026-11-19 | Awaiting Christian's device test | GPU effects pass and zero-copy video backgrounds. The 1.12.0 GitHub Actions run failed while downloading the Gradle classpath (a Maven flake). |
| 1.12.1 | 2026-11-21 | Awaiting Christian's device test | Retrigger of the 1.12 work; no app change. CI green. |
| 1.13.0 | 2026-11-19 | Awaiting Christian's device test | AI background sharpening (LiteRT). The 1.13.0 GitHub Actions run failed to compile because LiteRT 2.3.0's Kotlin metadata is newer than the bundled compiler. |
| 1.13.1 | 2026-11-21 | Awaiting Christian's device test | Adds `-Xskip-metadata-version-check` so that LiteRT compile can proceed, and includes 1.12.1. Not yet compiled, because of a CI download flake. |
| 1.14.0 | 2026-11-21 | Awaiting Christian's device test | Background export: a `mediaProcessing` foreground service so a render keeps going when the app leaves the screen. |
| 1.15.0 | 2026-11-26 | Awaiting Christian's device test | Release Pack: one tap renders YouTube 16:9 (4K or 1080p), three distinct 15 s verticals, a 30 s reel, a square promo and a silent 8 s looping Spotify Canvas to Movies/SoundWaive/<song>/. Not built or run locally; awaiting CI and Christian's on-device test. |
| 1.16.0 | 2026-11-22 | Awaiting Christian's device test | Android 8+ support across four ARM and Intel ABIs. |
| 1.17.5 | 2026-11-27 | Awaiting Christian's device test | Manual Export › Clear cache only, on an allowlist of temp dirs; never deletes finished MP4s. Automatic launch/export sweeps removed after they deleted videos. Not built or run locally. |
| 1.17.1 | 2026-11-27 | Awaiting Christian's device test | Fixes Align lyrics failing because Android's asset packager stripped the `.gz` suffix from the pronunciation dictionary. The dictionary is bundled as `cmudict-nostress.dict` and copied to the `cmudict-nostress.txt.gz` name the engine already reads. Not built with Gradle or run locally; awaiting Christian's device test. |
| 1.17.0 | 2026-11-26 | Awaiting Christian's device test | Word-timed karaoke lyrics: offline Rust aligner (tract ONNX), tap-to-fix, lyrics layer above the crown in preview, CPU and GPU export and every Release Pack shape (off on the Canvas by default). Not built with Gradle or run locally; awaiting CI and Christian's on-device test. |

GitHub Actions history for a given commit is at the [Android workflow runs](https://github.com/thekidd0329/SoundWaive/actions/workflows/android.yml).

## 1.16.0 compatibility checks

Before the Release Pack integration, the compatibility branch's local build passed 24 Rust tests, 53 JVM tests and Android lint with zero errors. The debug APK, release APK and release AAB contain the Rust analysis engine and the appropriate offline sharpening libraries for all four ABIs. An API 26 x86 emulator imported the demo, exported an H.264/AAC MP4 after leaving the activity and checked the AAC timing against a reference pulse.

The Android workflow runs the background export, AAC priming and photo sharpening tests on AOSP images for APIs 26, 34 and 35. Each device job publishes its instrumentation results. The rebased build also checks saving a completed MP4 through the Release Pack storage path and rendering a silent loop through the adaptive AVC encoder. These new combined checks, the AVC/AAC fallback changes and the rebased build are awaiting CI; earlier results are historical.

## 1.17.0 lyrics checks

Done on the development box before the pull request, without Gradle or a device:

- `cargo test` on the host engine (27 tests, including the lyric-word mapping and PCM mixdown tests) and `cargo fmt --check` pass.
- Release `cargo build --lib` of the engine with the `lyrics` feature for all four Android targets (aarch64, armv7, i686, x86_64) with NDK r27c at API 26; the JNI symbols `alignLyrics`, `lyricsAvailable` and `analyze` are exported. CI builds with the pinned NDK 28.2.13676358.
- On a private reference song (not committed), the vendored aligner called through the engine's lyrics entry gives word onsets identical (0.0 ms) to the standalone port's CLI: 460 words, 4.2 s on the box's CPU with the stability check.

Still to check on the phone, by Christian: the Lyrics tab, alignment time and memory on the Pixel, dictation, tap-to-fix and calibration, and the lyrics layer above the crown in the preview, a normal export (GPU path) and a Release Pack.

## 1.17.1 lyrics dictionary packaging — November 27, 2026

- Align lyrics on the 1.17.0 Pixel build failed with "Couldn't finish: lyrics/cmudict-nostress.txt.gz". Android's AAPT/AGP asset packager strips a trailing `.gz` from asset filenames, so `context.assets.open("lyrics/cmudict-nostress.txt.gz")` threw FileNotFoundException before the models were copied and before the aligner ran. The dictionary is now stored as `app/src/main/assets/lyrics/cmudict-nostress.dict` and copied to `cmudict-nostress.txt.gz` in the no-backup model folder. The copy still runs when the app's last-update stamp changes, so installing this update replaces the 1.17.0 partial copy.
- Nothing was compiled, tested, rendered or run on a phone for this change.
- Awaiting Christian's device test.

## 1.19.0 Neon-city side-scroller — December 16, 2026

- Compile check: every main Kotlin source was compiled once with kotlinc 2.1.21 against the Android 37 platform jar (no Gradle, no AGP). The only errors were in files this change does not touch and that need the Gradle dependencies (LiteRT in `AiUpscale.kt`, the generated `R` in `ExportService.kt`) or a newer SDK nullability (`AvcEncoder.kt`, `VideoExporter.kt`). The same set appears at 1.18.0. `RetroScroller`, `LevelSpec`, `RetroLibrary`, `VisualRenderer`, `Models` and `MainActivity` compiled with no errors or warnings. Lint was not run.
- JVM tests: `RetroScrollerTest` and `LevelSpecTest` were run once with JUnit 4.13.2 against the same sources: 13 tests, all passed. The full Gradle `check` (the other unit tests and lint) was not run locally.
- Sample exports: two 15-second 1920x1080 30 fps clips were rendered by the real `RetroScroller` from the committed demo song's real analysis (`generated-demo.analysis`, 120 BPM, drops at 6.78 s, 16.76 s and 24.78 s). Both use the window 6.76–21.76 s, muxed with the matching slice of `generated-demo.m4a`. Only the 16.76 s drop qualified for the boss: it comes after the bar-15 breakdown, and the drop-finder loudness rises from 0.382 over the build to 0.443 after the drop, just above the 0.05 rise threshold. The 6.78 s drop has no build (loudness falls) and 24.78 s rises only 0.011, so neither gets a boss.
  - Level A: Neon Violet, Thruster skull, Snare swarm.
  - Level B: Amber Smog, Shield eye, Mirror world.
  - The clips were composited off-device: nearest-neighbour game pixels, the crown asset at a fixed size and the CRT mask. They do not include the device symbol pass (bounce, punch), the drop flash, the build-up darkening, the preset vignette, lyrics or titles. The demo song has no lyrics, so no lyric cues appear in them. The clips are not committed.
- Still to check on the phone, by Christian:
  - The preset in the live preview (smoothness and scrubbing) and the new settings section (City, Boss, Rule, CRT screen).
  - A normal export and a Release Pack, and lyric cues on a song with timed lyrics.
  - The look with a photo or video background, and the other presets and New variation as before.
- Awaiting Christian's device test.

## 1.18.0 8-bit side-scroller — December 15, 2026

- Nothing was compiled, tested, rendered or run on a phone on the development box for this change (no JDK, Gradle or emulator there, by choice). The Kotlin was checked by reading it against the existing renderer, analysis and export code. The sprite sheets were rasterized from their source rows with a short script to check their shapes and widths; that is not the app's renderer.
- CI runs `RetroScrollerTest` with the other JVM tests: the same moment gives the same pixels in any render order and on a fresh renderer; the world always scrolls forward; 9:16, 4:5, 1:1 and 16:9 frames are fully drawn. The test writes sample frames of a synthetic 128 BPM song to `app/build/reports/side-scroller/` (the CI `checks-<sha>` artifact). Those frames are the game layer from the real `RetroScroller` code with the crown asset pasted into its HUD slot; they do not include the device symbol pass (bounce, punch), the drop flash, the build-up darkening, lyrics or titles.
- Still to check on the phone, by Christian: the preset in the live preview (smoothness and scrubbing), a normal export and a Release Pack with it, the look with a photo or video background, and that the other eight presets and New variation look and export as before.
- Awaiting Christian's device test.

## Original 1.0 emulator checks

Before on-device testing, the original CrownPulse 1.0 build was also checked on an Android 11 emulator on 13 November 2026, using the full independent `losingmymindvlc.flac` (261.47 seconds, stereo, 44.1 kHz). That private test song is not committed.

The detailed emulator report and numerical export measurements are in [ORIGINAL-VERIFICATION.md](ORIGINAL-VERIFICATION.md) and [export-verification.json](export-verification.json). Those figures are from the original emulator checks, not from later on-device tests, and they are not a claim that every flow was rerun for the SoundWaive rename.

Beat and bass pitches remain approximate animation inputs, not music transcription.
