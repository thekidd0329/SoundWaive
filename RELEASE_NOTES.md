# SoundWaive release notes

## 1.19.0 — Neon city, bosses and lyric cues

**What's new**
- **The 8-bit side-scroller is now a neon night city.** Your hero runs across a metal skyway past glowing towers, shooting blue blasts at purple drones. Every kick takes one down. A CRT screen effect gives it the old-monitor look (you can switch it off).
- **Every song gets its own level:** a city, a boss and one rule that changes how the level plays. Rules include low gravity, a wall that chases you, a snare-only drone swarm, a mirror world after the drop and a bass-line staircase. Leave them on Auto, or pick them under **8-bit side-scroller** in the look settings.
- **The boss has to earn it.** A boss only shows up when the song really builds into a drop, or hits a big sustained peak. Its health bar drains with the beat, and it explodes exactly on the drop, followed by **STAGE CLEAR!** and fireworks. Songs without a real build get a mini-boss or none.
- **Lyrics can trigger moments.** With timed lyrics, words like *fire*, *money*, *king*, *rain*, *love*, *shoot*, *run*, *fall* and *night* set off flames, coin rain, a crown power-up, rain, hearts, a big blast, a speed burst, a pit or lights-out, right on the word.

**Good to know**
- Without lyrics, the level plays from the music alone.
- The same song and settings always play the same level, in the preview and in every export.

## 1.18.0 — 8-bit side-scroller

**What's new**
- **A new look: 8-bit side-scroller.** Pick it under Preset. Your song turns into footage of a retro platform game: a little hooded hero runs through a level that never stops scrolling, past mountains, hills and scenery, with a score, coins, world and timer across the top.
- The game follows your music. The hero jumps on the beat and lands on the next one and grabs a coin on every beat. The ground shakes with the kick, slimes get stomped on the big hits and gems pop between beats. Sparkles come with the hi-hats, and the level runs faster when the song gets louder.
- The world changes every few bars: meadow, dusk desert, night ruins, crystal ice and volcano. When the song drops, a boss bursts, coins rain down and **LEVEL UP!** flashes.
- Your crown sits in the middle of the game's top bar and still bounces to the beat.
- It's the same every time. Scrubbing, the preview and the exported video show the same frames, and the same song always plays the same level.

**Good to know**
- All of the game art is original pixel art made for SoundWaive.
- A photo or video background shows through the game's sky.
- Lyrics and titles show on top of the game like on any other look.

## 1.17.5 — Cache cleanup

**What's new**
- **Clear cache** is on the Export screen, under Storage. It shows how much temporary cache the app is using (imported audio you are not listening to, export scratch and AI video frames) and lets you free it. It does not remove saved looks, artwork, backgrounds, the demo or finished videos.
- Cache is only cleared when you tap that button. It does not run when you open the app or when an export finishes.

**Good to know**
- A later export of the same AI-sharpened video background can reuse the frame cache until you tap Clear cache. That cache can use a few hundred megabytes until then.
- The song you currently have open is kept, so you don't have to import it again.
- **Clear cache** is turned off while an export is running.
- Finished videos in Movies, your gallery, or the file you picked stay put, including after you clear cache and reopen the app.

## 1.17.1 — Lyrics dictionary fix

- Align lyrics failed right away with a missing-file message for the pronunciation dictionary. Android was dropping the `.gz` ending from that bundled file when it packaged the app. This release ships the dictionary under a name that stays intact, then copies it to the name the aligner already expects. Update and tap Align lyrics again; no Wi-Fi is needed.

## 1.17.0 — Word-timed lyrics

**What's new**
- **Karaoke lyrics on your videos.** Open the new **Lyrics** tab, paste the words (or dictate them a line at a time), and tap **Align lyrics**. SoundWaive times every word to your song, right on your phone, with no internet.
- The current line shows over the video. Words light up as they're sung, and the next line waits underneath.
- Lyrics now sit **above the crown**, so they're never hidden behind it. The crown itself moves exactly as before.
- **Fix flagged words.** Words the app isn't sure about are listed. Tap **Fix flagged words**, listen, and tap when you hear each one. SoundWaive snaps your tap to the start of the sound. **Calibrate taps** first makes it even more accurate.
- Every Release Pack video gets lyrics framed for its shape. The Spotify Canvas leaves them off unless you turn on **Lyrics on the Spotify Canvas loop**, since Spotify shows its own.

**Where to find it**
- **Lyrics** tab: text, Align, Fix, Calibrate, and how lyrics look (on/off, position, size, colors).

**Good to know**
- Timing takes a few seconds per minute of music. **Skip instrumental parts** is slower but helps around solos and long intros.
- Lyrics are saved with each song, so they're there the next time you import it.
- Dictation is only for typing the lyrics. Android asks for the microphone the first time you use it.
- The app is about 40 MB larger because of the lyrics models.

## 1.16.0 — Android device compatibility

SoundWaive now installs on Android 8.0 and newer across 32-bit and 64-bit ARM and Intel devices. Background sharpening uses the available GPU or CPU, with optional Tensor G5 acceleration. Exports continue when you leave the app. When the phone needs a lower video setting, the completed export shows what it used.

## 1.15.0 — Release Pack

**What's new**
- **Release Pack: seven videos from one song.** Import a song, set up your look, then tap **Render Release Pack**. SoundWaive makes:
  - the full song for YouTube (16:9, 4K when your phone can, otherwise 1080p)
  - three different 15-second vertical promos
  - a 30-second Instagram reel
  - a square promo (30 seconds, or 15 or 60)
  - an 8-second looping Spotify Canvas with no sound
- Clips start on the beat at the song's strongest parts, the main chorus or drop, the hook before it, and another lift later on, with short fades so nothing cuts off hard. The three vertical promos use different color variations.
- The Canvas loops cleanly. Its length is a whole number of bars, and the end blends into the start.
- Everything is saved to **Movies/SoundWaive/<song name>**, with clear names like `MySong_Reel_30s.mp4`. When it's done, each video has Play and Share buttons, and there's Share all.

**Where to find it**
- **Export › Release Pack**. You can pick the YouTube resolution and the square promo length there.

**Good to know**
- One notification shows the overall progress and lets you cancel. You can leave the app while it renders. If you cancel, videos that already finished stay saved.
- The start and end times on the Export screen don't apply to the pack, since it picks its own sections.
- The crown is reframed for each shape and stays centered in the wide YouTube video. Backgrounds fill every shape, with no black bars.
- For a sharper 4K video, set render quality to **Full (original)**. It takes longer.


## 1.14.0 — Export in the background

**What's new**
- **Exports keep running when you leave the app.** You no longer have to keep SoundWaive on screen while a video renders. A notification shows the percentage, and you can cancel from there.
- When the video is ready (or if it stops), you get a notification. Opening the app brings back the usual "Your video is ready" message.

**Good to know**
- Android may ask for permission to show notifications when you first export. You can still export if you decline, but the progress notification may be harder to see.
- Android allows this kind of background video work for 6 hours in a 24-hour period. Opening the app resets that timer. A several-minute song is well inside the limit.
- Beat analysis still needs the app to stay open. Only the video export can run in the background.


## 1.13.1 — Build fix

- The 1.13.0 package did not finish building on GitHub because LiteRT's Kotlin library is newer than the compiler bundled with the Android Gradle Plugin. This release compiles with that difference allowed; the app itself is unchanged.

## 1.13.0 — AI-sharpened backgrounds

**What's new**
- **Sharper, cleaner backgrounds.** A new switch, **Sharpen & clean up background (AI)**, makes small or blurry background photos and videos sharp and removes noise and blocky compression. It runs on the Pixel's AI chip (TPU) when it can, otherwise on the graphics chip.
- When your video is ready, the message tells you which chip did the work.

**Where to find it**
- Studio › **Background**, when the background is a photo or a video. It's on for new looks.

**Good to know**
- A photo is sharpened once when you pick it, so the preview and every export use the sharp version.
- Video backgrounds are sharpened while exporting, so the first export with a low-resolution video takes longer. Exporting the same clip again reuses the work.
- Looks you saved before 1.13 keep their background exactly as it was (the switch is off).
- This version needs Android 12 or newer on a 64-bit phone (it's built for your Pixel).

## 1.12.1 — Build fix

- No changes to the app. The 1.12.0 package did not finish building on GitHub because a Maven download failed; this release is that same 1.12 work, rebuilt.

## 1.12.0 — Faster export on the GPU

**What's new**
- **Faster exports.** The vignette, film grain, flash on drops, build-up darkening, titles and fades are now added by your phone's graphics chip in one step while the video is written, instead of being painted one layer at a time.
- **Much faster video backgrounds.** A video background now goes straight from the phone's video decoder to the graphics chip without being copied in between. Exports with a video background should be the biggest speed-up.

**Good to know**
- Your videos should look the same as before, and saved looks are unchanged.
- If your phone can't use the fast path, the export still works the old way, and the "Your video is ready" message says so in one line.
- The preview on screen works the same as before.

## 1.11.0 — Sound wave line and ring

**What's new**
- **A sound wave ring around your symbol.** The actual shape of your song's sound wraps around the crown as a glowing loop. It wiggles with every sound (vocals, synths, hi-hats, not just the beat) and gets thicker when the bass hits.
- **A sound wave line across the screen.** The classic oscilloscope look: your song's sound wave as a glowing line running across the video behind the crown. Steady notes hold still instead of sliding around.

**Where to find it**
- Studio › **Beat effects**: one switch for each. The ring is on for new looks. The line is off unless you turn it on, or pick **Spectrum city** or **Ink storm**.
- Tap **More options** to make either one taller or flatter.

**Good to know**
- Looks you saved before 1.11 open exactly as before, with both off.
- These use sound data the app already had, so analysis is not any slower.
- Minimal pulse skips both.

## 1.10.0 — Sound shape and star warp

**What's new**
- **A shape that moves with the sound.** A soft glowing shape sits behind the crown and its edge dances with the music: the bass moves the bottom, the highs move the top, and the whole shape swells when the bass hits.
- **Star warp.** Streaks of light fly out from behind the crown to the edges of the screen, like flying through space. They race in the loud parts, surge on kicks and drift slowly in the quiet parts.

**Where to find it**
- Studio › **Beat effects**: one switch for each. They are on for new looks and presets.
- Tap **More options** to make either one stronger or softer.

**Good to know**
- Looks you saved before 1.10 open exactly as before, with these two effects off. Turn them on in **Beat effects** if you want them.
- On **Battery saver** the preview shows fewer stars; the exported video always has all of them.
- Minimal pulse skips both new effects.

## 1.9.0 — Bounce and orbit dots

**What's new**
- **Bounce on beats.** The crown squashes down on every beat, springs back up and settles, like it's landing on the beat. Right before the next beat it stretches up a little, so each hit lands with a snap.
- **Dots that orbit on the beat.** Four little dots circle the crown and jump forward on every beat, so you can see the beat even with the sound off. They go all the way around every two bars and get bigger on the first beat of each bar.

**Where to find it**
- Studio › **Beat effects**: one switch for each. They are on for new looks and presets.
- Tap **More options** to make the bounce stronger or softer, or the dots bigger or smaller.

**Good to know**
- Looks you saved before 1.9 open exactly as before, with these two effects off. Turn them on in **Beat effects** if you want them.
- Only the crown bounces; the rings, rays, background and titles stay put.
- Minimal pulse skips both new effects.

## 1.8.0 — Build-up and beat tilt

**What's new**
- **Build-up before drops.** In the few seconds before a drop, the picture slowly pushes in on the crown, the screen gets a little darker and rings start falling into the crown on every beat. It all tightens right up to the drop, then lets go as the flash hits.
- **Tilt on beats.** The crown and its effects lean a little on each beat, left then right, like the camera is rocking with the song.

**Where to find it**
- Studio › **Beat effects**: one switch for each. They are on for new looks and presets.
- Tap **More options** to make the build-up or the tilt stronger or softer.

**Good to know**
- Looks you saved before 1.8 open exactly as before, with these two effects off. Turn them on in **Beat effects** if you want them.
- The build-up only shows before the drops SoundWaive finds, so songs without a clear drop won't have one. It works even if you turned **Flash on drops** off.
- Your background and titles stay level when the picture tilts.
- Minimal pulse skips both new effects.

## 1.7.0 — Drop flash and light rays

**What's new**
- **Flash on drops.** When your song hits a drop or a big loud section, the screen flashes and a big wave rushes out from the crown. It finds the drops on its own and lines them up with the beat.
- **Light rays on bass.** Beams of light fan out from behind the crown when the bass comes in, and get brighter and wider the harder it hits.

**Where to find it**
- Studio › **Beat effects**: one switch for each. They are on for new looks and presets.
- Tap **More options** to make the flash or the rays stronger or softer.

**Good to know**
- Looks you saved before 1.7 open exactly as before, with these two effects off. Turn them on in **Beat effects** if you want them.
- Songs without a clear jump in loudness may have no flash at all, and there is never more than one flash every 6 seconds.
- Minimal pulse skips both new effects.

## 1.6.0 — Ripples and rainbow edges

**What's new**
- **Ripple on hits.** Big kicks and snares send a wave rolling through the crown, like dropping a pebble in water. It settles in about half a second.
- **Rainbow edge on bright sounds.** Cymbals, airy synths and other bright sounds give the crown a red and blue edge that grows with the sound. Darker, quieter parts stay clean.

**Where to find it**
- Studio › **Beat effects**: one switch for each. They are on for new looks and presets.
- Tap **More options** to make the ripple or the rainbow edge stronger or softer.

**Good to know**
- Looks you saved before 1.6 open exactly as before, with these two effects off. Turn them on in **Beat effects** if you want them.
- The ripple bends the crown and your own artwork. Simple outline shapes (Ring, Star and so on) get the rainbow edge but don't ripple.
- Ink storm keeps the ripple but skips the rainbow edge; Minimal pulse skips both.

## 1.5.0 — Color glow and sparkles

**What's new**
- **A glow that follows the music.** A soft glow sits behind the crown and slowly changes color with the notes in your song. When the chords change, the color drifts with them. The bass makes it brighter.
- **Sparkles on hi-hats.** Tiny star glints pop around the crown on busy hi-hats and cymbals. Quiet parts stay clean.
- **Slightly faster.** The vignette and film grain do less work every frame, which helps preview and export on the phone.

**Where to find it**
- Studio › **Beat effects**: one switch for each. They are on for new looks and presets.
- Tap **More options** to make the glow stronger or softer, or to get more or fewer sparkles.

**Good to know**
- Looks you saved before 1.5 open exactly as before, with these two effects off. Turn them on in **Beat effects** if you want them.
- The black and white looks (Ink storm, Minimal pulse) skip the colored glow.
- Film grain specks are in slightly different spots than before; it looks the same overall.

## 1.4.1 — Saved looks stay as they were

- Looks you saved before 1.4 now open exactly as you made them, with the beat effects off. Turn them on in Studio › **Beat effects** if you want them. New looks and presets still start with the effects on.
- Straight 140 BPM songs with a strong 1 and 3 no longer read as 70.

## 1.4.0 — Beat effects

Your videos now hit harder on the beat, without any new settings to learn.

**What's new**
- **Rings on every beat.** A thin ring flies out of the crown on every beat, and a bigger double ring marks the first beat of each bar.
- **Punch in on the 1.** The picture zooms in a touch on the first beat of each bar and eases back, like a camera punch-in. Your background and titles stay still.
- **Color split on snares.** Loud snare hits split the crown into red and cyan copies for a split second. Quiet parts stay clean.
- **Bass sensitivity is on the main screen**, right under Beat sensitivity.

**Where to find it**
- Studio › **Beat effects**: one switch per effect. They are on by default.
- Tap **More options** under them to make each effect stronger or softer.

**Good to know**
- The effects follow the beats and bars SoundWaive finds in your song, so the preview and the exported video match exactly.
- If you typed a tempo override, the effects follow that tempo instead.
- Your saved looks still work and keep their original appearance (from 1.4.1): looks saved before 1.4 open with the beat effects off.
- No flashing: the effects are thin rings, a small zoom and a colored edge, not full-screen strobes.
