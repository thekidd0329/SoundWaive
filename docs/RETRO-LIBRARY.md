# The 8-bit library (lyric cues for the side-scroller)

The **8-bit side-scroller** look lets the song's words trigger moments in the game. When a timed lyric word matches an entry in the library, its event fires on screen at that word's start time, using the same word timings as the lyrics overlay. If a song has no timed lyrics, nothing fires and the level plays from the music alone.

The library is a small JSON file in the app:
`app/src/main/assets/retro/library.json`

```json
{
  "version": 1,
  "entries": [
    { "event": "flame", "words": ["fire", "flame", "burn"] },
    { "event": "coin_rain", "words": ["money", "cash", "rich"] }
  ]
}
```

## Events

| event | On screen | Lasts |
| --- | --- | --- |
| `flame` | Three flame columns burst up from the platform just ahead of the hero | 1.4 s |
| `coin_rain` | Coins rain down across the screen | 2.2 s |
| `crown` | A pixel crown drops onto the hero's head, then the hero powers up | 2.6 s |
| `rain` | Rain over the whole city | 4 s |
| `hearts` | Hearts float up from the hero | 1.8 s |
| `big_blast` | The hero fires a full-width energy blast | 0.9 s |
| `speed` | Speed lines, and the world scrolls faster (+45 px/s for 2 s) | 2 s |
| `pit` | A pit opens in the platform where the hero is at that moment; the hero jumps it | 1.2 s |
| `lights_out` | The city goes dark and only the neon stays lit | 2.6 s |

## How matching works

- Case and punctuation are ignored: `Fire!`, `FIRE` and `fire,` all match `fire`. Apostrophes are dropped too, so `king's` matches `kings` and then `king`.
- Two-word phrases are tried first, so `lights out` wins over `lights`. A phrase uses the first word's time.
- Simple endings are tried next: `-s`, `-es`, `-ing`, `-ed`, including a dropped `e` and a doubled last letter. `flames` matches `flame`, `burning` matches `burn`, `running` matches `run`, and `loved` matches `love`. Irregular forms (`fell`, `shot`) need their own entry.
- The same event does not repeat within 2 seconds, and two cues are at least 0.4 seconds apart. That way a hook that repeats "fire" eight times gives a few bursts instead of filling the screen.
- A word belongs to the first entry that lists it. Later duplicates are ignored.

## Adding entries

1. Open `app/src/main/assets/retro/library.json`.
2. Add words or two-word phrases to an existing entry's `words` list, or add an entry with one of the event names above.
3. Prefer distinctive words. Very common words (`go`, `down`, `baby`, `you`) would fire on nearly every song.
4. Rebuild the app. `LevelSpecTest` reads this file and checks that every event still has words.

An entry with an event name the app does not know is skipped, so an older build ignores newer events. To add a **new event**, add it to `RetroEvent` in `RetroLibrary.kt` (its JSON key and lifetime). Then draw it in `RetroScroller.cueEffects`, or in `flames`, `hero` or `platform` for events that change the world, and add a row to the table above.
