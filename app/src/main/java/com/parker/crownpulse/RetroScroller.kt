package com.parker.crownpulse

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The "8-bit side-scroller" scene (look style [STYLE]): footage of an original retro platform
 * game, generated from the song. It is not playable. Every pixel is a pure function of the
 * music time, the song's analysis and the look, so scrubbing, the preview and every export give
 * the same frame.
 *
 * It draws into a low-resolution ARGB buffer, [pixels], [W] game pixels wide (one game pixel =
 * [PIXEL] units of the 1080-wide frame). [VisualRenderer] scales it up with nearest-neighbour
 * filtering as the scene layer, then draws the look's symbol (the crown) as the HUD emblem and
 * the usual full-frame layers (flash, build-up, lyrics, titles, fades) on top. No Android
 * classes here, so JVM tests render it directly.
 *
 * What drives what:
 * - Scroll: the analysis' energy integral ([Analysis.flow]) times the tempo, so loud parts run
 *   faster and the world never stops or jumps when scrubbing.
 * - Beats: the hero jumps from one beat and lands on the next (bar lines and strong beats), and
 *   every beat has a coin that is collected exactly on it (at the top of a jump, or in stride).
 * - Kick / bass: the ground shakes with the kick, slimes walk in and get stomped on landings that
 *   carry a kick, the sun and the boss pulse with the bass.
 * - Hits (onsets) between beats: gems collected in mid-air. Hi-hats and highs: sparkles around
 *   the hero and twinkling stars. Snare: the floating blocks bump.
 * - Energy: decoration and floating-block density along the level, decided at the moment that
 *   spot of the level reaches the hero, so it never pops in and out.
 * - Bass notes: the height of the floating blocks.
 * - Sections (every sceneBars bars) and drops: the biome (palette and scenery). Upcoming ground
 *   already shows the next biome, like the end of a stage.
 * - Drops: a boss walks in during the build-up and bursts on the drop, coins rain, the hero powers
 *   up, "LEVEL UP!" shows and the world number goes up.
 * - Song time: the HUD level timer (time left) and the score.
 *
 * All art is original and defined in code.
 */
class RetroScroller {
    var width = 0
        private set
    var height = 0
        private set
    /** Unpremultiplied ARGB, row-major, [width] x [height]. Fully transparent where the sky is cleared. */
    var pixels = IntArray(0)
        private set

    // Inputs for the next [render], set by VisualRenderer from the look and this frame's levels.
    var seed = 0
    var speed = 1f
    /** BPM for the scroll speed and, with [fixedGrid], for the beat grid. */
    var tempo = 120f
    /** True for a manual tempo override: beats on a fixed 4/4 grid from 0 s, like the other looks. */
    var fixedGrid = false
    var sceneBars = 16
    /** False keeps one biome until the next drop ("Change scenes with the music" off). */
    var sceneChanges = true
    /** Song time the HUD timer counts down to (trim end or the song's end). */
    var end = 0f
    var bass = 0f
    var kick = 0f
    var snare = 0f
    var hat = 0f
    var high = 0f
    /** True when a photo, GIF or video background is chosen: the sky is left clear so it shows. */
    var clearSky = false

    private var gridOf: Analysis? = null
    private var gridKey = Float.NaN
    private var beatT = FloatArray(0)
    private var beatS = FloatArray(0)
    private var beatD = BooleanArray(0)
    private var downT = FloatArray(0)
    private var jump = BooleanArray(0)
    private var stompAt = BooleanArray(0)
    private var coinT = FloatArray(0)
    private var coinLift = FloatArray(0)
    private var gemT = FloatArray(0)
    private var gemLift = FloatArray(0)
    private var stompT = FloatArray(0)
    private var scrollK = 1f
    private val ink = IntArray(128)
    private val tileBiome = IntArray(32)

    init {
        java.util.Arrays.fill(ink, OUTLINE)
    }

    /** Renders the frame at music time [t] for a frame [frameHeight] units tall (1080 wide). */
    fun render(a: Analysis, t: Float, frameHeight: Float) {
        val h = ceil(frameHeight / PIXEL).toInt().coerceIn(1, 4096)
        if (width != W || height != h) {
            width = W
            height = h
            pixels = IntArray(W * h)
        }
        prepare(a)
        val bpm = if (tempo.isFinite() && tempo > 0f) tempo else 120f
        scrollK = PX_PER_FLOW * speed.coerceIn(.15f, 2.5f) * (bpm / 120f).coerceIn(.7f, 1.5f)
        val top = groundTop(h)
        val hudY = hudTop(h)
        val sc = scrollAt(a, t)
        val biome = biomeAt(a, t)
        val pal = BIOMES[biome]
        val tick30 = floor(t * 30f).toInt()
        val oy =
            if (kick > .08f)
                (kick.coerceIn(0f, 1.7f) * 2.4f).roundToInt() * (if (tick30 % 2 == 0) 1 else -1)
            else 0
        sky(pal, biome, top, t, sc)
        mountains(pal, top + oy, sc)
        hills(pal, top + oy, sc)
        ground(a, top + oy, sc)
        blocks(a, top + oy, sc, hudY + 22)
        decor(a, top + oy, sc, t)
        coins(a, t, sc, top + oy)
        gems(a, t, sc, top + oy)
        enemies(a, t, sc, top + oy)
        boss(a, t, sc, top + oy)
        val heroTop = hero(a, t, sc, top + oy)
        sparkles(t, heroTop)
        banner(a, t, top)
        hud(a, t, hudY)
    }

    /** World scroll in game pixels at time [t]; increases with time. Valid after a [render]. */
    fun scrollAt(a: Analysis, t: Float): Float = flowAt(a, t) * scrollK

    // ---- Song structure, computed once per song (and per manual tempo) ----

    private fun prepare(a: Analysis) {
        val grid = fixedGrid || a.beatTimes.isEmpty()
        val key = if (grid) (if (tempo.isFinite()) tempo.coerceAtLeast(0f) else 0f) else -1f
        if (gridOf === a && gridKey == key) return
        gridOf = a
        gridKey = key
        if (grid) {
            val period = BeatFx.period(key).let { if (it > 0f) it else .5f }
            val n = (a.duration / period).toInt() + 2
            beatT = FloatArray(n) { it * period }
            beatS = FloatArray(n) { .8f }
            beatD = BooleanArray(n) { it % 4 == 0 }
        } else {
            beatT = a.beatTimes
            beatS = FloatArray(a.beatStrengths.size) { a.beatStrengths[it].coerceIn(0f, 1f) }
            beatD = a.beatIsDownbeat
            // A grid without bar lines still changes biomes: every 4th beat starts a bar.
            if (beatD.none { it }) beatD = BooleanArray(beatT.size) { it % 4 == 0 }
        }
        val n = beatT.size
        val downs = ArrayList<Float>()
        for (i in 0 until n) if (beatD[i]) downs.add(beatT[i])
        downT = downs.toFloatArray()
        jump = BooleanArray(n)
        stompAt = BooleanArray(n)
        val stomps = ArrayList<Float>()
        for (i in 0 until n - 1) {
            val span = beatT[i + 1] - beatT[i]
            if (span < MIN_JUMP || span > MAX_JUMP) continue
            val stomp = a.value(beatT[i + 1], 5) > STOMP_KICK && (i % 2 == 1 || beatD[i + 1])
            stompAt[i] = stomp
            jump[i] = stomp || beatD[i] || (beatS[i] >= .75f && i % 2 == 0)
            if (stomp) {
                // The hero's feet meet the slime's head on the way down, just before the beat.
                val u = .5f + .5f * sqrt(max(0f, 1f - ENEMY_H / jumpHeight(i)))
                stomps.add(beatT[i] + u * span)
            }
        }
        stompT = stomps.toFloatArray()
        val ct = ArrayList<Float>()
        val cl = ArrayList<Float>()
        for (i in 0 until n) {
            if (jump[i]) {
                ct.add(.5f * (beatT[i] + beatT[i + 1]))
                cl.add(jumpHeight(i) + 8f)
            } else if (i == 0 || !stompAt[i - 1]) {
                ct.add(beatT[i])
                cl.add(8f)
            }
        }
        coinT = ct.toFloatArray()
        coinLift = cl.toFloatArray()
        val gt = ArrayList<Float>()
        val gl = ArrayList<Float>()
        var last = -1f
        for (k in a.onsetTimes.indices) {
            val time = a.onsetTimes[k]
            if (a.onsetStrengths[k] < GEM_STRENGTH || time - last < .2f) continue
            val j = BeatFx.lastAtOrBefore(beatT, time)
            val before = if (j >= 0) time - beatT[j] else 9f
            val after = if (j + 1 < n) beatT[j + 1] - time else 9f
            if (min(before, after) < .09f) continue
            gt.add(time)
            gl.add(liftAt(time) + 12f)
            last = time
        }
        gemT = gt.toFloatArray()
        gemLift = gl.toFloatArray()
    }

    private fun jumpHeight(i: Int): Float {
        val span = beatT[i + 1] - beatT[i]
        val h = 14f + 16f * beatS[i] + 10f * min(span, 1f) + (if (beatD[i]) 4f else 0f)
        return min(h, MAX_LIFT)
    }

    /** Height of the hero's feet above the ground at [t]. */
    private fun liftAt(t: Float): Float {
        val i = BeatFx.lastAtOrBefore(beatT, t)
        if (i < 0 || i + 1 >= beatT.size || !jump[i]) return 0f
        val u = ((t - beatT[i]) / (beatT[i + 1] - beatT[i])).coerceIn(0f, 1f)
        return jumpHeight(i) * 4f * u * (1f - u)
    }

    private fun flowAt(a: Analysis, t: Float): Float {
        val p = (t * a.fps).coerceIn(0f, (a.frames - 1).toFloat())
        val i = p.toInt()
        val j = min(i + 1, a.frames - 1)
        return a.flow[i] + (a.flow[j] - a.flow[i]) * (p - i)
    }

    /** Music time at which world position [x] (minus the hero's offset) passes the hero. */
    private fun timeAt(a: Analysis, x: Float): Float {
        val f = x / scrollK
        val fl = a.flow
        val last = a.frames - 1
        if (f <= fl[0]) return (f - fl[0]) / MIN_FLOW_RATE
        if (f >= fl[last]) return last / a.fps + (f - fl[last]) / MIN_FLOW_RATE
        var lo = 0
        var hi = last
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (fl[mid] <= f) lo = mid else hi = mid
        }
        val span = fl[hi] - fl[lo]
        val frac = if (span > 0f) (f - fl[lo]) / span else 0f
        return (lo + frac) / a.fps
    }

    private fun sectionAt(t: Float): Int {
        if (!sceneChanges) return 0
        val bars = BeatFx.lastAtOrBefore(downT, t) + 1
        return max(bars - 1, 0) / max(sceneBars, 1)
    }

    private fun dropsBefore(a: Analysis, t: Float) = BeatFx.lastAtOrBefore(a.dropTimes, t) + 1

    private fun biomeAt(a: Analysis, t: Float): Int =
        Math.floorMod(sectionAt(t) + dropsBefore(a, t) + seed, BIOMES.size)

    private fun rnd(n: Int, salt: Int): Float =
        BeatFx.hash01(n * -1640531535 + salt * 974634273 + seed * 668265263)

    // ---- Layers ----

    private fun sky(pal: IntArray, biome: Int, top: Int, t: Float, sc: Float) {
        if (clearSky) {
            java.util.Arrays.fill(pixels, 0)
        } else {
            val y1 = (top * .36f).toInt()
            val y2 = (top * .68f).toInt()
            for (y in 0 until height) {
                val row = y * width
                for (x in 0 until width) {
                    pixels[row + x] =
                        if (y < y2 - 3) dither(x, y, y1, pal[SKY_TOP], pal[SKY_MID])
                        else dither(x, y, y2, pal[SKY_MID], pal[SKY_LOW])
                }
            }
            if (biome == 1 || biome == 2 || biome == 4) {
                val tick = floor(t * 6f).toInt()
                val drift = (sc * .04f).toInt()
                val count = if (biome == 1) 14 else 40
                val reach = if (biome == 1) .3f else .55f
                val sparkle = hat.coerceIn(0f, 1f)
                for (i in 0 until count) {
                    if (BeatFx.hash01(i * 977 + tick * 131 + seed) > .72f + .28f * sparkle) continue
                    val x = Math.floorMod((rnd(i, 21) * width * 3).toInt() - drift, width)
                    val y = (rnd(i, 22) * top * reach).toInt()
                    val c = if (rnd(i, 23) < .3f + .4f * sparkle) WHITE else pal[SNOW]
                    put(x, y, c)
                    if (i % 9 == 0) plus(x, y, c)
                }
            }
            val r = 7 + (bass.coerceIn(0f, 1.8f) * 2.2f).roundToInt()
            val sx = (width * .78f).toInt()
            val sy = (top * (if (biome == 1) .58f else .2f)).toInt()
            disc(sx, sy, r, SUN[biome])
            if (biome == 2) disc(sx + r / 2, sy - r / 3, r - 1, pal[SKY_TOP])
        }
        // Clouds drift slowly on their own as well as with the scroll.
        val off = (sc * .22f + t * 2.5f).toInt()
        val q0 = Math.floorDiv(off - 40, CLOUDS)
        val q1 = Math.floorDiv(off + width + 40, CLOUDS)
        for (q in q0..q1) {
            if (rnd(q, 51) < .3f) continue
            val cx = q * CLOUDS + (rnd(q, 52) * 40f).toInt() - off
            val cy = (top * (.1f + .3f * rnd(q, 53))).toInt()
            val s = 3 + (rnd(q, 54) * 3f).toInt()
            val c = pal[CLOUD]
            disc(cx - s - 1, cy, s, c)
            disc(cx, cy - s / 2, s + 2, c)
            disc(cx + s + 2, cy, s, c)
            fill(cx - 2 * s - 1, cy, 4 * s + 6, s + 1, c)
        }
    }

    private fun dither(x: Int, y: Int, edge: Int, upper: Int, lower: Int): Int {
        val d = y - edge + 3
        if (d < 0) return upper
        if (d > 5) return lower
        return if (BAYER[(y and 3) * 4 + (x and 3)] < (d * 16 + 8) / 6) lower else upper
    }

    private fun mountains(pal: IntArray, base: Int, sc: Float) {
        val off = floor(sc * .18f).toInt()
        val scale = (base / 300f).coerceIn(.55f, 1.6f)
        val foot = base - 8
        for (x in 0 until width) {
            val wx = x + off
            val p = Math.floorDiv(wx, 44)
            var best = 0f
            for (q in p - 1..p + 1) {
                val px = q * 44 + 22 + ((rnd(q, 11) - .5f) * 14f).toInt()
                val v = (16f + rnd(q, 12) * 44f) * scale - abs(wx - px) * .9f
                if (v > best) best = v
            }
            val peak = foot - best.toInt()
            val snowy = best > 34f * scale
            for (y in max(peak, 0) until min(base, height)) {
                pixels[y * width + x] =
                    if (snowy && y < peak + 3 + (wx and 1)) pal[SNOW] else pal[FAR]
            }
        }
    }

    private fun hills(pal: IntArray, base: Int, sc: Float) {
        val off = floor(sc * .45f).toInt()
        val scale = (base / 300f).coerceIn(.6f, 1.5f)
        for (x in 0 until width) {
            val wx = x + off
            val p = Math.floorDiv(wx, 60)
            var best = 0f
            for (q in p - 1..p + 1) {
                val cx = q * 60 + 30 + ((rnd(q, 13) - .5f) * 16f).toInt()
                val r = 24f + rnd(q, 14) * 14f
                val d = (wx - cx) / r
                if (abs(d) >= 1f) continue
                val v = (8f + rnd(q, 15) * 20f) * scale * sqrt(1f - d * d)
                if (v > best) best = v
            }
            val crest = base - 2 - best.toInt()
            for (y in max(crest, 0) until min(base, height)) {
                val speck = ((wx + y * 3) and 7) == 0 && (y and 3) == 1
                pixels[y * width + x] = if (y == crest || speck) pal[HILL_DARK] else pal[HILL]
            }
        }
    }

    private fun ground(a: Analysis, top: Int, sc: Float) {
        val si = floor(sc).toInt()
        val t0 = Math.floorDiv(si, TILE)
        val tiles = min(width / TILE + 2, tileBiome.size)
        for (k in 0 until tiles) {
            val worldX = (t0 + k) * TILE + TILE / 2
            tileBiome[k] = biomeAt(a, timeAt(a, (worldX - HERO_X).toFloat()))
        }
        for (x in 0 until width) {
            val wx = x + si
            val b = tileBiome[(Math.floorDiv(wx, TILE) - t0).coerceIn(0, tiles - 1)]
            val pal = BIOMES[b]
            if ((b == 0 || b == 3) && rnd(wx, 61) < .25f) put(x, top - 1, pal[GRASS])
            for (y in max(top, 0) until height) {
                pixels[y * width + x] = groundColor(pal, b, wx, y - top)
            }
        }
    }

    private fun groundColor(pal: IntArray, b: Int, wx: Int, ty: Int): Int {
        if (ty == 0) return pal[GRASS_LIGHT]
        if (ty < 3) return if (ty == 2 && ((wx * 5) and 7) == 0) pal[GRASS_LIGHT] else pal[GRASS]
        if (ty == 3) return if (rnd(wx, 62) < .35f) pal[DIRT] else pal[GRASS]
        if (ty == 4) return pal[DIRT_DARK]
        val dy = ty - 5
        if (b == 2 || b == 4) {
            // Stone bricks.
            val row = dy / 8
            val bx = Math.floorMod(wx + (row and 1) * 8, 16)
            return when {
                dy % 8 == 7 || bx == 15 -> pal[DIRT_DARK]
                dy % 8 == 0 || bx == 0 -> pal[GRASS]
                else -> pal[DIRT]
            }
        }
        if (rnd(wx * 31 + dy, 63) < .07f) return pal[DIRT_DARK]
        if (dy % 12 == 6 && ((wx + dy) and 3) != 0) return pal[DIRT_DARK]
        return pal[DIRT]
    }

    private fun decor(a: Analysis, top: Int, sc: Float, t: Float) {
        val si = floor(sc).toInt()
        val q0 = Math.floorDiv(si - 24, DECOR)
        val q1 = Math.floorDiv(si + width + 24, DECOR)
        for (q in q0..q1) {
            val wx = q * DECOR + (rnd(q, 31) * 10f).toInt()
            val tq = timeAt(a, (wx - HERO_X).toFloat())
            val e = a.value(tq, 3).coerceIn(0f, 1f)
            if (rnd(q, 32) >= .16f + .5f * e) continue
            val b = biomeAt(a, tq)
            val x = wx - si
            if (rnd(q, 33) < .35f) tall(b, x, top, t) else small(b, x, top, q)
        }
    }

    private fun small(b: Int, x: Int, top: Int, q: Int) {
        val pal = BIOMES[b]
        when (b) {
            0 -> {
                disc(x - 4, top - 3, 4, OUTLINE)
                disc(x + 3, top - 3, 4, OUTLINE)
                disc(x, top - 5, 5, OUTLINE)
                disc(x - 4, top - 3, 3, pal[LEAF])
                disc(x + 3, top - 3, 3, pal[LEAF])
                disc(x, top - 5, 4, pal[LEAF])
                put(x - 1, top - 7, pal[GRASS_LIGHT])
                put(x - 2, top - 6, pal[GRASS_LIGHT])
                if (rnd(q, 34) < .6f) {
                    put(x + 6, top - 1, pal[FLOWER])
                    put(x + 6, top - 2, pal[FLOWER])
                }
            }
            1 -> {
                disc(x, top - 2, 4, OUTLINE)
                disc(x, top - 2, 3, pal[HILL_DARK])
                put(x - 1, top - 4, pal[GRASS_LIGHT])
            }
            2 -> {
                fill(x - 1, top - 4, 3, 4, MUSHROOM)
                disc(x, top - 6, 4, OUTLINE)
                disc(x, top - 6, 3, pal[FLOWER])
                fill(x - 4, top - 5, 9, 2, OUTLINE)
                put(x - 1, top - 8, WHITE)
            }
            3 -> {
                spike(x, top, 3, 9, OUTLINE)
                spike(x, top, 2, 8, pal[LEAF])
                spike(x + 4, top, 2, 5, pal[FLOWER])
                put(x, top - 6, WHITE)
            }
            else -> {
                disc(x, top - 2, 4, OUTLINE)
                disc(x, top - 2, 3, pal[HILL_DARK])
                put(x, top - 2, pal[SNOW])
                put(x + 1, top - 3, pal[SNOW])
            }
        }
    }

    private fun tall(b: Int, x: Int, top: Int, t: Float) {
        val pal = BIOMES[b]
        when (b) {
            0 -> {
                fill(x - 2, top - 12, 4, 12, OUTLINE)
                fill(x - 1, top - 12, 2, 12, pal[DIRT_DARK])
                disc(x, top - 18, 8, OUTLINE)
                disc(x, top - 18, 7, pal[LEAF])
                disc(x - 2, top - 20, 3, pal[GRASS])
                put(x - 3, top - 21, pal[GRASS_LIGHT])
            }
            1 -> {
                val c = pal[LEAF]
                fill(x - 1, top - 17, 3, 17, c)
                fill(x - 5, top - 12, 2, 5, c)
                fill(x - 5, top - 8, 5, 2, c)
                fill(x + 3, top - 14, 2, 5, c)
                fill(x + 1, top - 10, 4, 2, c)
                for (y in top - 16 until top step 3) put(x, y, pal[GRASS_LIGHT])
            }
            2 -> {
                fill(x, top - 18, 2, 18, OUTLINE)
                fill(x - 3, top - 24, 8, 7, OUTLINE)
                val glow = if (bass > .6f) WHITE else pal[FLOWER]
                fill(x - 2, top - 23, 6, 5, pal[FLOWER])
                fill(x, top - 22, 2, 3, glow)
            }
            3 -> {
                spike(x, top, 5, 20, OUTLINE)
                spike(x, top, 4, 19, pal[SNOW])
                spike(x - 1, top, 1, 14, WHITE)
                spike(x - 6, top, 2, 9, pal[LEAF])
            }
            else -> {
                fill(x, top - 8, 1, 8, pal[HILL_DARK])
                val flick = floor(t * 10f).toInt() and 1
                spike(x, top - 8, 3, 7 + flick, pal[LEAF])
                spike(x, top - 8, 1, 4 + flick, pal[FLOWER])
            }
        }
    }

    private fun blocks(a: Analysis, top: Int, sc: Float, hudBottom: Int) {
        val si = floor(sc).toInt()
        val q0 = Math.floorDiv(si - 64, BLOCKS)
        val q1 = Math.floorDiv(si + width + 12, BLOCKS)
        val bump = if (snare > .45f) -min(3, (snare * 3f).toInt()) else 0
        blockInk()
        for (q in q0..q1) {
            val wx = q * BLOCKS + 16
            val tq = timeAt(a, (wx - HERO_X).toFloat())
            if (a.value(tq, 3) < .42f || rnd(q, 41) > .6f) continue
            val n = 2 + (rnd(q, 42) * 3f).toInt()
            var y = top - 64 - 12 - pitchLift(a, tq, q)
            if (y < hudBottom + 3) y = hudBottom + 3
            if (y + 12 > top - (MAX_LIFT.toInt() + 16)) continue
            for (k in 0 until n) sprite(BLOCK, wx - si + k * 12, y + bump)
        }
    }

    /** The melody lifts the floating blocks: the latest bass note's pitch class, 0..16 px. */
    private fun pitchLift(a: Analysis, t: Float, q: Int): Int {
        val i = BeatFx.lastAtOrBefore(a.noteTimes, t)
        if (i >= 0 && t - a.noteTimes[i] < 2f)
            return (Math.floorMod(a.noteMidi[i], 12) * 1.4f).toInt()
        return (rnd(q, 43) * 12f).toInt()
    }

    private fun coins(a: Analysis, t: Float, sc: Float, top: Int) {
        coinInk()
        var k = BeatFx.lastAtOrBefore(coinT, t - POP) + 1
        while (k < coinT.size) {
            val ct = coinT[k]
            val x = (scrollAt(a, ct) + HERO_X - sc).roundToInt()
            if (x > width + 8) break
            val y = top - coinLift[k].roundToInt()
            if (t < ct) {
                sprite(COIN[COIN_SPIN[(floor(t * 8f).toInt() + k) and 3]], x - 4, y - 4)
            } else {
                val age = t - ct
                val rise = (age * 46f).toInt()
                if ((age * 30f).toInt() % 2 == 0)
                    sprite(COIN[COIN_SPIN[floor(t * 20f).toInt() and 3]], x - 4, y - 4 - rise)
                pop(x, y - rise / 2, age, COIN_LIGHT)
            }
            k++
        }
    }

    private fun gems(a: Analysis, t: Float, sc: Float, top: Int) {
        gemInk()
        var k = BeatFx.lastAtOrBefore(gemT, t - POP) + 1
        while (k < gemT.size) {
            val gt = gemT[k]
            val x = (scrollAt(a, gt) + HERO_X - sc).roundToInt()
            if (x > width + 8) break
            val y = top - gemLift[k].roundToInt()
            if (t < gt) {
                val bob = if ((floor(t * 4f).toInt() + k) % 2 == 0) 0 else 1
                sprite(GEM, x - 3, y - 3 + bob)
            } else {
                pop(x, y, t - gt, GEM_LIGHT)
            }
            k++
        }
    }

    private fun pop(x: Int, y: Int, age: Float, c: Int) {
        if (age >= POP) return
        val d = 2 + (age * 40f).toInt()
        put(x - d, y - d, c)
        put(x + d, y - d, c)
        put(x - d, y + d, c)
        put(x + d, y + d, c)
        if (age < POP * .5f) plus(x, y - d, WHITE)
    }

    private fun enemies(a: Analysis, t: Float, sc: Float, top: Int) {
        var k = BeatFx.lastAtOrBefore(stompT, t - .7f) + 1
        while (k < stompT.size) {
            val st = stompT[k]
            val ahead = max(0f, st - t)
            val x = (scrollAt(a, st) + HERO_X + WALK * ahead - sc).roundToInt()
            if (st > t && x > width + 12) break
            val pal = BIOMES[biomeAt(a, st)]
            ink['k'.code] = OUTLINE
            ink['e'.code] = pal[ENEMY]
            ink['E'.code] = pal[ENEMY_DARK]
            ink['w'.code] = WHITE
            if (t < st) {
                sprite(SLIME[floor(t * 6f).toInt() and 1], x - 6, top - 9)
            } else {
                val age = t - st
                if (age < .45f) {
                    sprite(SLIME_FLAT, x - 6, top - 9)
                } else if (age < .7f) {
                    val d = 3 + ((age - .45f) * 30f).toInt()
                    put(x - d, top - 2, WHITE)
                    put(x + d, top - 2, WHITE)
                    put(x - d + 1, top - 4, pal[GRASS_LIGHT])
                    put(x + d - 1, top - 4, pal[GRASS_LIGHT])
                }
            }
            k++
        }
    }

    private fun boss(a: Analysis, t: Float, sc: Float, top: Int) {
        for (d in a.dropTimes.indices) {
            val td = a.dropTimes[d]
            if (t < td - BOSS_LEAD || t > td + 1.4f) continue
            val bx = (scrollAt(a, td) + HERO_X + BOSS_GAP - sc).roundToInt()
            val power = if (d < a.dropStrengths.size) a.dropStrengths[d].coerceIn(.3f, 1f) else 1f
            if (t < td) {
                val hop = if (bass > .5f) ((bass - .5f) * 6f).toInt() else 0
                val tense = td - t < 1.5f && floor(t * 10f).toInt() % 2 == 0
                ink['k'.code] = OUTLINE
                ink['m'.code] = BOSS_MAIN
                ink['M'.code] = BOSS_DARK
                ink['x'.code] = BOSS_HORN
                ink['w'.code] = WHITE
                ink['r'.code] = if (tense) WHITE else BOSS_EYE
                sprite(BOSS, bx - 12, top - 20 - hop)
            } else {
                val age = t - td
                val cy = top - 10
                if (age < .7f) {
                    val r = age * 80f * (.6f + .4f * power)
                    val c = BURST[floor(t * 20f).toInt() % BURST.size]
                    for (j in 0 until 16) {
                        val ang = j / 16f * 6.2831855f
                        val px = bx + (cos(ang) * r).roundToInt()
                        val py = cy + (sin(ang) * r * .8f).roundToInt()
                        fill(px - 1, py - 1, 2, 2, c)
                    }
                    if (age < .12f) disc(bx, cy, 10 - (age * 50f).toInt(), WHITE)
                }
                coinInk()
                for (j in 0 until 10) {
                    val ang = (j + .5f) / 10f * 3.1415927f
                    val px = bx + (cos(ang) * 55f * age).roundToInt()
                    val py = cy + ((-sin(ang) * 85f - 30f) * age + 80f * age * age).roundToInt()
                    if (py < height)
                        sprite(COIN[COIN_SPIN[(floor(t * 12f).toInt() + j) and 3]], px - 4, py - 4)
                }
            }
        }
    }

    /** Draws the hero and returns the top row of its sprite. */
    private fun hero(a: Analysis, t: Float, sc: Float, top: Int): Int {
        val lift = liftAt(t)
        val y = top - 15 - lift.roundToInt()
        val i = BeatFx.lastAtOrBefore(beatT, t)
        val landing = i >= 1 && jump[i - 1] && !jump[i] && t - beatT[i] < .07f
        val frame =
            when {
                lift > .5f -> HERO_JUMP
                landing -> HERO_SQUASH
                else -> HERO_RUN[floor(sc / 5f).toInt() and 3]
            }
        // Power-up after a drop: the hood cycles colors and a sparkle trail follows.
        val d = BeatFx.lastAtOrBefore(a.dropTimes, t)
        val dropAge = if (d >= 0) t - a.dropTimes[d] else -1f
        val strength =
            if (d >= 0 && d < a.dropStrengths.size) a.dropStrengths[d].coerceIn(0f, 1f) else 0f
        val powered = dropAge >= 0f && dropAge < 2.5f + 2f * strength
        ink['k'.code] = OUTLINE
        ink['h'.code] = if (powered) POWER[floor(t * 12f).toInt() % POWER.size] else HOOD
        ink['H'.code] = HOOD_DARK
        ink['s'.code] = SKIN
        ink['c'.code] = SCARF
        ink['C'.code] = SCARF_DARK
        ink['b'.code] = TUNIC
        ink['B'.code] = TUNIC_DARK
        ink['l'.code] = BOOTS
        if (dropAge >= 0f && dropAge < .12f) for (ch in "hHscCbBl") ink[ch.code] = WHITE
        sprite(frame, HERO_X - 6, y)
        if (powered) {
            val tick = floor(t * 15f).toInt()
            for (j in 0 until 6) {
                val px = HERO_X - 8 - j * 5
                val py = y + 4 + ((BeatFx.hash01(tick * 31 + j * 17 + seed) - .5f) * 10f).toInt()
                put(px, py, if (j % 2 == 0) WHITE else POWER[(tick + j) % POWER.size])
            }
        }
        return y
    }

    private fun sparkles(t: Float, heroTop: Int) {
        val n =
            (hat.coerceIn(0f, 1.3f) * 5f + high.coerceIn(0f, 1.5f) * 2f).toInt().coerceAtMost(10)
        val tick = floor(t * 15f).toInt()
        for (j in 0 until n) {
            val x = HERO_X + ((BeatFx.hash01(tick * 73 + j * 7919 + seed) - .5f) * 40f).toInt()
            val y = heroTop + 7 + ((BeatFx.hash01(tick * 151 + j * 104729 + 3) - .5f) * 34f).toInt()
            plus(x, y, if (j % 2 == 0) WHITE else COIN_LIGHT)
        }
    }

    private fun banner(a: Analysis, t: Float, top: Int) {
        val d = BeatFx.lastAtOrBefore(a.dropTimes, t)
        if (d < 0) return
        val age = t - a.dropTimes[d]
        if (age > 1.6f || (age > 1.2f && floor(t * 10f).toInt() % 2 == 0)) return
        val words = "LEVEL UP!"
        text(words, (width - textWidth(words, 3)) / 2, (top * .4f).toInt(), 3, COIN_LIGHT)
    }

    private fun hud(a: Analysis, t: Float, y: Int) {
        val coins = BeatFx.lastAtOrBefore(coinT, t) + 1
        val gems = BeatFx.lastAtOrBefore(gemT, t) + 1
        val stomps = BeatFx.lastAtOrBefore(stompT, t) + 1
        val drops = dropsBefore(a, t)
        val score = min(999999, coins * 100 + gems * 50 + stomps * 200 + drops * 5000)
        text("SCORE", 10, y, 1, WHITE)
        text(score.toString().padStart(6, '0'), 10, y + 7, 2, WHITE)
        coinInk()
        sprite(COIN[COIN_SPIN[floor(t * 8f).toInt() and 3]], 64, y + 8)
        text("X" + (coins % 100).toString().padStart(2, '0'), 75, y + 7, 2, WHITE)
        val world = min(9, drops + 1)
        val stage = sectionAt(t) % 9 + 1
        text("WORLD", 166, y, 1, WHITE)
        text(world.toString() + "-" + stage, 166, y + 7, 2, WHITE)
        val left = max(0, ceil((if (end > 0f) end else a.duration) - t).toInt())
        val clock = (left / 60).toString() + ":" + (left % 60).toString().padStart(2, '0')
        val warn = left <= 10 && floor(t * 4f).toInt() % 2 == 0
        text("TIME", 222, y, 1, WHITE)
        text(clock, 222, y + 7, 2, if (warn) WARN else WHITE)
    }

    // ---- Pixel helpers (all clipped, no allocation) ----

    private fun put(x: Int, y: Int, c: Int) {
        if (x in 0 until width && y in 0 until height) pixels[y * width + x] = c
    }

    private fun plus(x: Int, y: Int, c: Int) {
        put(x, y, c)
        put(x - 1, y, c)
        put(x + 1, y, c)
        put(x, y - 1, c)
        put(x, y + 1, c)
    }

    private fun fill(x: Int, y: Int, w: Int, h: Int, c: Int) {
        val x0 = max(0, x)
        val x1 = min(width, x + w)
        val y0 = max(0, y)
        val y1 = min(height, y + h)
        for (yy in y0 until y1) {
            val row = yy * width
            for (xx in x0 until x1) pixels[row + xx] = c
        }
    }

    private fun disc(cx: Int, cy: Int, r: Int, c: Int) {
        if (r <= 0) {
            put(cx, cy, c)
            return
        }
        for (dy in -r..r) {
            val half = sqrt((r * r - dy * dy).toFloat() + r * .8f).toInt()
            fill(cx - half, cy + dy, 2 * half + 1, 1, c)
        }
    }

    /** A pointed triangle standing on [baseY], [half] pixels wide each side, [h] tall. */
    private fun spike(x: Int, baseY: Int, half: Int, h: Int, c: Int) {
        for (r in 0 until h) {
            val w = half * (h - r) / h
            fill(x - w, baseY - 1 - r, 2 * w + 1, 1, c)
        }
    }

    private fun sprite(s: Sprite, x0: Int, y0: Int) {
        for (y in 0 until s.h) {
            val py = y0 + y
            if (py < 0 || py >= height) continue
            for (x in 0 until s.w) {
                val code = s.data[y * s.w + x].toInt()
                if (code == 0) continue
                val px = x0 + x
                if (px < 0 || px >= width) continue
                pixels[py * width + px] = ink[code]
            }
        }
    }

    private fun text(s: String, x: Int, y: Int, scale: Int, c: Int) {
        glyphs(s, x + 1, y + 1, scale, OUTLINE)
        glyphs(s, x, y, scale, c)
    }

    private fun glyphs(s: String, x: Int, y: Int, scale: Int, c: Int) {
        var cx = x
        for (ch in s) {
            val bits = FONT[ch] ?: 0
            for (r in 0 until 5) {
                for (col in 0 until 3) {
                    if ((bits shr (14 - (r * 3 + col))) and 1 == 1)
                        fill(cx + col * scale, y + r * scale, scale, scale, c)
                }
            }
            cx += 4 * scale
        }
    }

    private fun coinInk() {
        ink['k'.code] = OUTLINE
        ink['y'.code] = COIN_MAIN
        ink['Y'.code] = COIN_LIGHT
        ink['o'.code] = COIN_DARK
    }

    private fun gemInk() {
        ink['k'.code] = OUTLINE
        ink['g'.code] = GEM_MAIN
        ink['G'.code] = GEM_LIGHT
        ink['n'.code] = GEM_DARK
    }

    private fun blockInk() {
        ink['k'.code] = OUTLINE
        ink['q'.code] = BLOCK_MAIN
        ink['Q'.code] = BLOCK_DARK
        ink['z'.code] = BLOCK_LIGHT
        ink['w'.code] = WHITE
    }

    /** A pixel sprite from rows of characters; '.' is transparent, other characters name inks. */
    class Sprite(rows: List<String>) {
        val w = rows[0].length
        val h = rows.size
        val data = ByteArray(w * h)

        init {
            for (y in 0 until h) {
                require(rows[y].length == w) { "Sprite row $y is not $w wide" }
                for (x in 0 until w) {
                    val ch = rows[y][x]
                    data[y * w + x] = if (ch == '.') 0 else ch.code.toByte()
                }
            }
        }
    }

    companion object {
        /** Look style that selects this scene. */
        const val STYLE = "Scroller"
        /** Game pixels across the frame. */
        const val W = 270
        /** Frame units (of the 1080-wide frame) per game pixel. */
        const val PIXEL = 4f
        /** Crown emblem size in the HUD (the symbol's size parameter in VisualRenderer). */
        const val CROWN_SIZE = 100f
        const val HERO_X = 70
        const val TILE = 16
        const val DECOR = 20
        const val BLOCKS = 72
        const val CLOUDS = 88
        const val PX_PER_FLOW = 46f
        /** Slowest rate of [Analysis.flow] per second (its constant term). */
        const val MIN_FLOW_RATE = .6f
        const val MAX_LIFT = 40f
        const val ENEMY_H = 9f
        const val MIN_JUMP = .18f
        const val MAX_JUMP = 1.6f
        const val STOMP_KICK = .5f
        const val GEM_STRENGTH = .55f
        const val WALK = 10f
        const val BOSS_LEAD = 5f
        const val BOSS_GAP = 26
        const val POP = .35f

        /** Top row of the ground for a buffer [h] game pixels tall. */
        fun groundTop(h: Int) = h - max(26, (h * .27f).toInt())

        /** Top row of the HUD; lower in tall frames, clear of the Reels/TikTok top bar. */
        fun hudTop(h: Int) = if (h > 300) 26 else 5

        /** Centre of the crown emblem slot in the HUD, in units of the 1080-wide frame. */
        fun crownY(frameHeight: Float) =
            (hudTop(ceil(frameHeight / PIXEL).toInt()) + 10) * PIXEL

        private fun rgb(v: Int) = v or (0xFF shl 24)

        val OUTLINE = rgb(0x14101E)
        val WHITE = rgb(0xFFFFFF)
        val WARN = rgb(0xFF5050)
        val MUSHROOM = rgb(0xD8D0E8)
        val HOOD = rgb(0x8A4FE0)
        val HOOD_DARK = rgb(0x55299A)
        val SKIN = rgb(0xF6C49A)
        val SCARF = rgb(0xF7C843)
        val SCARF_DARK = rgb(0xB8861E)
        val TUNIC = rgb(0x1F9C86)
        val TUNIC_DARK = rgb(0x136456)
        val BOOTS = rgb(0x5A3420)
        val COIN_MAIN = rgb(0xF7C843)
        val COIN_LIGHT = rgb(0xFFF2A8)
        val COIN_DARK = rgb(0xB07E1A)
        val GEM_MAIN = rgb(0x5CF2E0)
        val GEM_LIGHT = rgb(0xE8FFFB)
        val GEM_DARK = rgb(0x1E9A8E)
        val BLOCK_MAIN = rgb(0xC8803A)
        val BLOCK_DARK = rgb(0x8A4E1E)
        val BLOCK_LIGHT = rgb(0xF0C070)
        val BOSS_MAIN = rgb(0x5A4684)
        val BOSS_DARK = rgb(0x33275A)
        val BOSS_HORN = rgb(0xEDE4CC)
        val BOSS_EYE = rgb(0xFF3048)
        val POWER = intArrayOf(rgb(0xFF4D6D), rgb(0xFFD34D), rgb(0x5CF2E0), rgb(0xB28CFF))
        val BURST = intArrayOf(rgb(0xFFFFFF), rgb(0xFFE45C), rgb(0xFF7A2A), rgb(0xFF3048))

        // Biome palette slots.
        const val SKY_TOP = 0
        const val SKY_MID = 1
        const val SKY_LOW = 2
        const val FAR = 3
        const val SNOW = 4
        const val HILL = 5
        const val HILL_DARK = 6
        const val GRASS = 7
        const val GRASS_LIGHT = 8
        const val DIRT = 9
        const val DIRT_DARK = 10
        const val LEAF = 11
        const val FLOWER = 12
        const val CLOUD = 13
        const val ENEMY = 14
        const val ENEMY_DARK = 15

        private fun palette(vararg v: Int) = IntArray(v.size) { rgb(v[it]) }

        /** Meadow, dusk desert, night ruins, crystal ice, volcano: 16 colors each. */
        val BIOMES =
            arrayOf(
                palette(
                    0x3B6FD8, 0x5A8FEA, 0x8DB8F2, 0x5C6FA8, 0xDDE6F5, 0x3E9E5A, 0x2A7444, 0x58C24A,
                    0x9BE36A, 0x9A5B34, 0x6B3A22, 0x2F8A3E, 0xF25C8A, 0xF4F7FF, 0xE8603C, 0x9A2E1E,
                ),
                palette(
                    0x3A1F5C, 0x8C3B6E, 0xF0885A, 0x6A2E52, 0xF6B26B, 0xC4683E, 0x8E4428, 0xE8B05A,
                    0xF7D68C, 0xB8743E, 0x7E4A26, 0x4E9A52, 0xFF5E5E, 0xF9C1A0, 0x3AA6A0, 0x1E6B67,
                ),
                palette(
                    0x070A1E, 0x101A3E, 0x24305E, 0x1A2148, 0x49558C, 0x22305A, 0x151E3C, 0x5C6A8A,
                    0x8C9AB8, 0x3A4260, 0x262B44, 0x3D5A7A, 0xFFD95C, 0x3A4878, 0xE0503C, 0x8A2A1E,
                ),
                palette(
                    0x0E4A6E, 0x1F7FA6, 0x7FD3E6, 0x2E6E94, 0xEAFBFF, 0x7CC6DE, 0x4E9AB8, 0xD8F4FF,
                    0xFFFFFF, 0x5FA8C8, 0x3A7898, 0xB28CFF, 0xFF8CE0, 0xFFFFFF, 0xF27A2E, 0x9E4614,
                ),
                palette(
                    0x1A0606, 0x4A0E0A, 0xA8321C, 0x3A1410, 0xFF7A2A, 0x5A1E14, 0x3A120C, 0x6A5A58,
                    0x9A8A84, 0x3E2E2C, 0x261A18, 0xFF9A2E, 0xFFE45C, 0x6A3A34, 0x6CD04A, 0x3A8A24,
                ),
            )
        val SUN = intArrayOf(rgb(0xFFE58A), rgb(0xFFB060), rgb(0xF2F0D8), rgb(0xFFFFFF), rgb(0xFF5A2A))

        /** 4x4 ordered-dither thresholds (0..15) for the sky bands. */
        private val BAYER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)

        private val HEAD =
            listOf(
                "....kkkkk...",
                "...khhhhhk..",
                "..khhhhhhhk.",
                "..khHsssssk.",
                "..khHsssksk.",
                "..khHsssssk.",
                ".ckhhksssk..",
            )
        private val BODY_A =
            listOf(
                "cCckccccck..",
                ".c.kbbbbbk..",
                "...kbBbbssk.",
                "...kbBbbbk..",
                "...kBBBBBk..",
            )
        private val BODY_B =
            listOf(
                "CcckcccCck..",
                "c..kbbbbbk..",
                "...kbBbbssk.",
                "...kbBbbbk..",
                "...kBBBBBk..",
            )
        private val BODY_UP =
            listOf(
                "cCckcccckss.",
                "cc.kbbbbbk..",
                "...kbBbbbk..",
                "...kbBbbbk..",
                "...kBBBBBk..",
            )
        val HERO_RUN =
            arrayOf(
                Sprite(HEAD + BODY_A + listOf("..kllk.kllk.", ".kllk...kllk", ".kkk.....kkk")),
                Sprite(HEAD + BODY_B + listOf("...kllllk...", "...kllkk....", "...kkk......")),
                Sprite(HEAD + BODY_A + listOf("...kllkllk..", "..kllk.kllk.", "..kkk...kkk.")),
                Sprite(HEAD + BODY_B + listOf("...kllllk...", "....kkllk...", "......kkk...")),
            )
        val HERO_JUMP =
            Sprite(HEAD + BODY_UP + listOf("...kllkllk..", "...kllk.kk..", "....kk......"))
        val HERO_SQUASH =
            Sprite(
                listOf("............", "............") +
                    HEAD +
                    listOf(
                        "cCckccccck..",
                        "...kbBbbssk.",
                        "...kBBBBBk..",
                        ".kllk..kllk.",
                        "kkkk....kkkk",
                    )
            )

        val COIN =
            arrayOf(
                Sprite(
                    listOf(
                        "..kkkk..",
                        ".kyYYyk.",
                        "kyYyyyok",
                        "kyYyyyok",
                        "kyYyyyok",
                        "kyyyyook",
                        ".kyoook.",
                        "..kkkk..",
                    )
                ),
                Sprite(
                    listOf(
                        "...kk...",
                        "..kYyk..",
                        ".kYyyok.",
                        ".kYyyok.",
                        ".kYyyok.",
                        ".kyyook.",
                        "..kook..",
                        "...kk...",
                    )
                ),
                Sprite(
                    listOf(
                        "...kk...",
                        "...Yk...",
                        "...yk...",
                        "...yk...",
                        "...yk...",
                        "...yk...",
                        "...ok...",
                        "...kk...",
                    )
                ),
            )
        val COIN_SPIN = intArrayOf(0, 1, 2, 1)

        val GEM =
            Sprite(
                listOf(
                    "...k...",
                    "..kGk..",
                    ".kGggk.",
                    "kGgggnk",
                    ".kggnk.",
                    "..knk..",
                    "...k...",
                )
            )

        val SLIME =
            arrayOf(
                Sprite(
                    listOf(
                        "....kkkk....",
                        "..kkeeeekk..",
                        ".keeeeeeeek.",
                        "kewkewkeeeek",
                        "kekkekkeeeek",
                        "keeeeeeeeEek",
                        "keeeeeeeEEek",
                        ".kEEEEEEEEk.",
                        "..kkkkkkkk..",
                    )
                ),
                Sprite(
                    listOf(
                        "............",
                        "....kkkk....",
                        ".kkeeeeeekk.",
                        "kewkewkeeeek",
                        "kekkekkeeeek",
                        "keeeeeeeeEek",
                        "keEEEEEEEEEk",
                        "kEEEEEEEEEEk",
                        ".kkkkkkkkkk.",
                    )
                ),
            )
        val SLIME_FLAT =
            Sprite(
                listOf(
                    "............",
                    "............",
                    "............",
                    "............",
                    "............",
                    ".kkkkkkkkkk.",
                    "kekkekeeeeek",
                    "keEEEEEEEEek",
                    ".kkkkkkkkkk.",
                )
            )

        val BOSS =
            Sprite(
                listOf(
                    "..kk................kk..",
                    ".kxxk..............kxxk.",
                    ".kxxk..............kxxk.",
                    "..kxxk............kxxk..",
                    "...kxxkkkkkkkkkkkkxxk...",
                    "....kkmmmmmmmmmmmmkk....",
                    "...kmmmmmmmmmmmmmmmmk...",
                    "..kmmmMMmmmmmmmmMMmmmk..",
                    "..kmmkrrkmmmmmmkrrkmmk..",
                    "..kmmkrrkmmmmmmkrrkmmk..",
                    "..kmmmkkmmmmmmmmkkmmmk..",
                    "..kmmmmmmmmmmmmmmmmmmk..",
                    "..kmmmkwkwkwkwkwkmmmmk..",
                    "..kmmmkkkkkkkkkkkmmmmk..",
                    ".kmmmmmmmmmmmmmmmmmmmmk.",
                    "kmMmmmmmmmmmmmmmmmmmmMmk",
                    "kmMMmmmmmmmmmmmmmmmmMMmk",
                    ".kkMMmmmmkkkkkkmmmmMMkk.",
                    "..kMMMMk......kMMMMk....",
                    "..kkkkkk......kkkkkk....",
                )
            )

        val BLOCK =
            Sprite(
                listOf(
                    "kkkkkkkkkkkk",
                    "kzzzzzzzzzQk",
                    "kzqqqqqqqqQk",
                    "kzqqqqkqqqQk",
                    "kzqqqkwkqqQk",
                    "kzqqkwwwkqQk",
                    "kzqqqkwkqqQk",
                    "kzqqqqkqqqQk",
                    "kzqqqqqqqqQk",
                    "kzqqqqqqqqQk",
                    "kQQQQQQQQQQk",
                    "kkkkkkkkkkkk",
                )
            )

        /** 3x5 pixel font: 15 bits per glyph, rows top to bottom. */
        private val FONT: Map<Char, Int> =
            mapOf(
                    '0' to "111101101101111",
                    '1' to "010110010010111",
                    '2' to "111001111100111",
                    '3' to "111001111001111",
                    '4' to "101101111001001",
                    '5' to "111100111001111",
                    '6' to "111100111101111",
                    '7' to "111001001010010",
                    '8' to "111101111101111",
                    '9' to "111101111001111",
                    'A' to "010101111101101",
                    'B' to "110101110101110",
                    'C' to "011100100100011",
                    'D' to "110101101101110",
                    'E' to "111100110100111",
                    'L' to "100100100100111",
                    'I' to "111010010010111",
                    'M' to "101111111101101",
                    'O' to "010101101101010",
                    'P' to "110101110100100",
                    'R' to "110101110101101",
                    'S' to "011100010001110",
                    'T' to "111010010010010",
                    'U' to "101101101101111",
                    'V' to "101101101101010",
                    'W' to "101101101111101",
                    'X' to "101101010101101",
                    '!' to "010010010000010",
                    ':' to "000010000010000",
                    '-' to "000000111000000",
                )
                .mapValues { it.value.toInt(2) }

        fun textWidth(s: String, scale: Int) = s.length * 4 * scale - scale
    }
}
