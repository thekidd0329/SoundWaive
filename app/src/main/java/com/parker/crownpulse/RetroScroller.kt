package com.parker.crownpulse

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The "8-bit side-scroller" scene (look style [STYLE]): footage of an original neon-city
 * run-and-gun platformer where the song is the controller. Not playable. Every pixel is a pure
 * function of the music time, the song's analysis, the [LevelSpec] (city, boss, rule) and the
 * lyric [cues], so scrubbing, the preview and every export give the same frame.
 *
 * It draws into a low-resolution ARGB buffer, [pixels], [W] game pixels wide (one game pixel =
 * [PIXEL] units of the 1080-wide frame). [VisualRenderer] scales it up with nearest-neighbour
 * filtering as the scene layer, can lay the [crtMask] over it, then draws the look's symbol
 * (the crown) as the HUD emblem and the usual full-frame layers on top. One camera: the world
 * scrolls past a hero who stays near the left; there are no cutaways. No Android classes here,
 * so JVM tests and the sample renderer use this exact code.
 *
 * What drives what:
 * - Scroll: the analysis' energy integral ([Analysis.flow]) times the tempo.
 * - Beats: jumps (bar lines and strong beats) and rapid blasts (beats and hits).
 * - Kicks: each kick peak is a drone shot down exactly on it (snare peaks under the snare swarm
 *   rule). Drones burst into particles and a heart.
 * - Bass: the boss's hover and thruster flames, neon signs. Hi-hats and highs: sparkles, stars.
 * - Energy: scroll speed and the chasing wall's pressure.
 * - Boss: only when the song earns it (a drop with a real build-up, or a sustained energy peak);
 *   its HP drains with the hits through the fight and it dies exactly on the drop or the peak's
 *   bar line, after the hero's beam. Otherwise a mini-boss on the strongest drop, or none.
 * - Lyrics: words matched by the 8-bit library ([RetroLibrary]) fire their moment on the word.
 * - Song time: the HUD timer and the score.
 *
 * All art is original and defined in code.
 */
class RetroScroller {
    var width = 0
        private set
    var height = 0
        private set
    /** Unpremultiplied ARGB, row-major, [width] x [height]. Transparent where the sky is cleared. */
    var pixels = IntArray(0)
        private set

    // Inputs for the next [render], set by VisualRenderer from the look and this frame's levels.
    var spec = LevelSpec(RetroCity.NEON_VIOLET, RetroBoss.THRUSTER_SKULL, RetroRule.SNARE_SWARM, 0)
    var cues = RetroCues.EMPTY
    var seed = 0
    var speed = 1f
    /** BPM for the scroll speed and, with [fixedGrid], for the beat grid. */
    var tempo = 120f
    /** True for a manual tempo override: beats on a fixed 4/4 grid from 0 s, like the other looks. */
    var fixedGrid = false
    var sceneBars = 16
    var sceneChanges = true
    /** Song time where the clip starts (trim start); the level card shows there. */
    var start = 0f
    /** Song time the HUD timer counts down to (trim end or the song's end). */
    var end = 0f
    var bass = 0f
    var kick = 0f
    var snare = 0f
    var hat = 0f
    var high = 0f
    /** True when a photo, GIF or video background is chosen: the sky is left clear so it shows. */
    var clearSky = false

    // ---- The level plan, computed once per song, grid, spec and lyric cues ----
    private var planOf: Analysis? = null
    private var planGrid = Float.NaN
    private var planSpec: LevelSpec? = null
    private var planCues: RetroCues? = null
    private var planBars = -1
    private var planScenes = true
    private var beatT = FloatArray(0)
    private var beatS = FloatArray(0)
    private var beatD = BooleanArray(0)
    private var downT = FloatArray(0)
    private var stepH = FloatArray(0)
    private var arcT0 = FloatArray(0)
    private var arcT1 = FloatArray(0)
    private var arcB0 = FloatArray(0)
    private var arcB1 = FloatArray(0)
    private var arcPeak = FloatArray(0)
    private var arcFloat = BooleanArray(0)
    private var killT = FloatArray(0)
    private var killX = FloatArray(0)
    private var killH = FloatArray(0)
    private var shotT = FloatArray(0)
    private var shotHit = FloatArray(0)
    private var shotX0 = FloatArray(0)
    private var shotH0 = FloatArray(0)
    private var shotX1 = FloatArray(0)
    private var shotH1 = FloatArray(0)
    private var speedT = FloatArray(0)
    private var pitT = FloatArray(0)
    /** The planned fight, valid after a [render]: 0 no boss, 1 mini-boss, 2 boss. */
    var bossKind = 0
        private set
    var bossStart = 0f
        private set
    /** When the boss dies: the drop, or the bar line of the energy peak. */
    var bossDeath = 0f
        private set
    private var beamStart = 0f
    private var bossHitT = FloatArray(0)
    private var mirrorT0 = -1f
    private var mirrorT1 = -1f
    private var barLen = 2f
    private var scrollK = 1f
    private val ink = IntArray(128)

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
        val bpm = if (tempo.isFinite() && tempo > 0f) tempo else 120f
        scrollK = PX_PER_FLOW * speed.coerceIn(.15f, 2.5f) * (bpm / 120f).coerceIn(.7f, 1.5f)
        prepare(a)
        val pal = spec.city.palette
        val top = groundTop(h)
        val hudY = hudTop(h)
        val sc = scrollAt(a, t)
        val dark = eventLevel(t, RetroEvent.LIGHTS_OUT)
        sky(pal, top, t, sc)
        towers(pal, top, sc, t)
        if (dark > 0f) darken(top, 1f - .7f * dark)
        signs(pal, top, sc, t)
        if (spec.rule == RetroRule.BASS_LADDER) ladder(a, pal, top, sc, t)
        platform(a, pal, top, sc)
        flames(a, t, sc, top)
        val hx = heroX(a, t)
        heroXNow = hx
        drones(t, top)
        boss(a, pal, t, top)
        shots(t, top)
        val heroTop = hero(t, hx, top, sc)
        if (spec.rule == RetroRule.CHASING_WALL) wall(a, t, hx, heroTop)
        sparkles(t, hx, heroTop)
        cueEffects(pal, t, hx, heroTop, top)
        fireworks(pal, t, top)
        if (t >= mirrorT0 && t < mirrorT1) mirror()
        banners(a, t, top)
        bossBar(t)
        hud(a, t, hudY)
    }

    /** World scroll in game pixels at time [t]; increases with time. Valid after a [render]. */
    fun scrollAt(a: Analysis, t: Float): Float {
        var x = flowAt(a, t) * scrollK
        // Lyric speed-ups add 45 px/s for 2 s each; cues of one kind are at least 2 s apart.
        val i = BeatFx.lastAtOrBefore(speedT, t)
        if (i >= 0) x += 90f * i + 45f * min(t - speedT[i], 2f)
        return x
    }

    // ---- The plan ----

    private fun prepare(a: Analysis) {
        val grid = fixedGrid || a.beatTimes.isEmpty()
        val key = if (grid) (if (tempo.isFinite()) tempo.coerceAtLeast(0f) else 0f) else -1f
        if (planOf === a && planGrid == key && planSpec == spec && planCues === cues &&
            planBars == sceneBars && planScenes == sceneChanges
        ) return
        planOf = a
        planGrid = key
        planSpec = spec
        planCues = cues
        planBars = sceneBars
        planScenes = sceneChanges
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
            if (beatD.none { it }) beatD = BooleanArray(beatT.size) { it % 4 == 0 }
        }
        val n = beatT.size
        val downs = ArrayList<Float>()
        for (i in 0 until n) if (beatD[i]) downs.add(beatT[i])
        downT = downs.toFloatArray()
        barLen = if (downT.size >= 2) ((downT.last() - downT[0]) / (downT.size - 1)).coerceIn(.8f, 8f)
        else 4f * (if (n >= 2) (beatT[n - 1] - beatT[0]) / (n - 1) else .5f)
        // Lyric cues that change the world.
        val sp = ArrayList<Float>()
        val pits = ArrayList<Float>()
        for (k in cues.times.indices) {
            if (cues.events[k] == RetroEvent.SPEED.ordinal) sp.add(cues.times[k])
            if (cues.events[k] == RetroEvent.PIT.ordinal) pits.add(cues.times[k])
        }
        speedT = sp.toFloatArray()
        pitT = pits.toFloatArray()
        planBoss(a)
        planArcs(a)
        planDrones(a)
        planShots(a)
        planMirror(a)
    }

    /** The boss has to earn its place: a drop with a real build-up, or a sustained energy peak. */
    private fun planBoss(a: Analysis) {
        bossKind = 0
        var death = -1f
        var best = -1f
        for (d in a.dropTimes.indices) {
            val td = a.dropTimes[d]
            val strength = if (d < a.dropStrengths.size) a.dropStrengths[d] else 0f
            var s0 = td - BeatFx.BUILD_TIME
            if (d > 0) s0 = max(s0, a.dropTimes[d - 1] + BeatFx.DROP_LIFE)
            s0 = max(s0, 0f)
            val built = td - s0 >= BeatFx.BUILD_MIN && strength >= BOSS_DROP && td >= MIN_FIGHT &&
                meanEnergy(a, td, td + 2f) - meanEnergy(a, s0, td) >= BOSS_RISE
            if (built && strength > best) {
                best = strength
                death = td
            }
        }
        if (death < 0f) {
            val peak = sustainedPeak(a, true)
            if (peak >= MIN_FIGHT) death = peak
        }
        if (death >= 0f) {
            bossKind = 2
            bossDeath = death
            bossStart = max(1f, death - (4f * barLen).coerceIn(5f, 12f))
            beamStart = death - min(barLen, 2f)
        } else {
            var strongest = -1
            for (d in a.dropTimes.indices) {
                if (a.dropTimes[d] < MIN_FIGHT) continue
                if (strongest < 0 || a.dropStrengths[d] > a.dropStrengths[strongest]) strongest = d
            }
            if (strongest >= 0) {
                bossKind = 1
                bossDeath = a.dropTimes[strongest]
                bossStart = max(1f, bossDeath - (2f * barLen).coerceIn(3f, 6f))
                beamStart = bossDeath
            }
        }
        val hits = ArrayList<Float>()
        if (bossKind > 0) {
            val from = bossStart + ENTRY
            val until = beamStart - .05f
            var last = -1f
            var i = 0
            var k = 0
            while (i < beatT.size || k < a.onsetTimes.size) {
                val takeBeat = k >= a.onsetTimes.size || (i < beatT.size && beatT[i] <= a.onsetTimes[k])
                val time: Float
                if (takeBeat) {
                    time = beatT[i]
                    i++
                } else {
                    time = a.onsetTimes[k]
                    val strong = a.onsetStrengths[k] >= .4f
                    k++
                    if (!strong) continue
                }
                if (time < from || time > until || time - last < .1f) continue
                hits.add(time)
                last = time
            }
        }
        bossHitT = hits.toFloatArray()
    }

    /** Bar line where the loudest 4 bars start, when it clearly rises above the 4 bars before. */
    private fun sustainedPeak(a: Analysis, strict: Boolean): Float {
        var best = -1f
        var bestMean = 0f
        for (j in downT.indices) {
            val t0 = downT[j]
            val mean = meanEnergy(a, t0, t0 + 4f * barLen)
            if (mean > bestMean) {
                bestMean = mean
                best = t0
            }
        }
        if (!strict) return best
        if (best < 0f || bestMean < PEAK_ENERGY) return -1f
        val before = meanEnergy(a, max(0f, best - 4f * barLen), best)
        return if (bestMean - before >= PEAK_RISE) best else -1f
    }

    /** Mean loudness over [t0, t1): the same mix of energy and bass the drop finder uses. */
    fun meanEnergy(a: Analysis, t0: Float, t1: Float): Float {
        val f0 = (t0 * a.fps).toInt().coerceIn(0, a.frames - 1)
        val f1 = (t1 * a.fps).toInt().coerceIn(0, a.frames)
        if (f1 <= f0) return level(a, f0)
        var sum = 0f
        for (f in f0 until f1) sum += level(a, f)
        return sum / (f1 - f0)
    }

    private fun level(a: Analysis, f: Int) = .6f * a.data[f * a.stride + 3] + .4f * a.data[f * a.stride]

    private fun planArcs(a: Analysis) {
        val n = beatT.size
        val t0 = ArrayList<Float>()
        val t1 = ArrayList<Float>()
        val b0 = ArrayList<Float>()
        val b1 = ArrayList<Float>()
        val pk = ArrayList<Float>()
        val fl = ArrayList<Boolean>()
        fun add(s: Float, e: Float, from: Float, to: Float, peak: Float, floaty: Boolean) {
            for (p in pitT) if (s < p + .32f && e > p - .32f) return
            t0.add(s)
            t1.add(e)
            b0.add(from)
            b1.add(to)
            pk.add(peak)
            fl.add(floaty)
        }
        for (p in pitT) {
            t0.add(p - .32f)
            t1.add(p + .32f)
            b0.add(0f)
            b1.add(0f)
            pk.add(26f)
            fl.add(false)
        }
        stepH = FloatArray(n)
        when (spec.rule) {
            RetroRule.LOW_GRAVITY -> {
                for (k in downT.indices) {
                    val e = if (k + 1 < downT.size) downT[k + 1] else downT[k] + barLen
                    if (e - downT[k] in .8f..6f) add(downT[k], e, 0f, 0f, LOW_PEAK, true)
                }
            }
            RetroRule.BASS_LADDER -> {
                var inBar = 0
                for (i in 0 until n) {
                    inBar = if (beatD[i]) 0 else inBar + 1
                    stepH[i] = (inBar % 4) * 9f + pitchClass(a, beatT[i]) * 1.2f
                }
                for (i in 0 until n - 1) {
                    val span = beatT[i + 1] - beatT[i]
                    if (span in MIN_JUMP..MAX_JUMP) add(beatT[i], beatT[i + 1], stepH[i], stepH[i + 1], 8f, false)
                }
            }
            else -> {
                for (i in 0 until n - 1) {
                    val span = beatT[i + 1] - beatT[i]
                    if (span < MIN_JUMP || span > MAX_JUMP) continue
                    if (beatD[i] || (beatS[i] >= .75f && i % 2 == 0)) {
                        val h = 14f + 14f * beatS[i] + 8f * min(span, 1f) + (if (beatD[i]) 4f else 0f)
                        add(beatT[i], beatT[i + 1], 0f, 0f, min(h, MAX_LIFT), false)
                    }
                }
            }
        }
        val order = t0.indices.sortedBy { t0[it] }
        arcT0 = FloatArray(order.size) { t0[order[it]] }
        arcT1 = FloatArray(order.size) { t1[order[it]] }
        arcB0 = FloatArray(order.size) { b0[order[it]] }
        arcB1 = FloatArray(order.size) { b1[order[it]] }
        arcPeak = FloatArray(order.size) { pk[order[it]] }
        arcFloat = BooleanArray(order.size) { fl[order[it]] }
    }

    private fun pitchClass(a: Analysis, t: Float): Int {
        val i = BeatFx.lastAtOrBefore(a.noteTimes, t + .05f)
        return if (i >= 0 && t - a.noteTimes[i] < 2f) Math.floorMod(a.noteMidi[i], 12) else 0
    }

    /** Height of the hero's feet above the platform at [t]. */
    private fun liftAt(t: Float): Float {
        val i = BeatFx.lastAtOrBefore(arcT0, t)
        if (i >= 0 && t <= arcT1[i]) {
            val u = ((t - arcT0[i]) / (arcT1[i] - arcT0[i]).coerceAtLeast(.001f)).coerceIn(0f, 1f)
            val shape = if (arcFloat[i]) sin(PI.toFloat() * u).pow(.6f) else 4f * u * (1f - u)
            return arcB0[i] + (arcB1[i] - arcB0[i]) * u + arcPeak[i] * shape
        }
        if (spec.rule == RetroRule.BASS_LADDER) {
            val b = BeatFx.lastAtOrBefore(beatT, t)
            if (b >= 0) return stepH[b]
        }
        return 0f
    }

    /** Peaks of an envelope column of the analysis (5 kick, 6 snare) above [level]. */
    private fun peaks(a: Analysis, k: Int, level: Float, gap: Float): FloatArray {
        val out = ArrayList<Float>()
        var last = -1e9f
        for (f in 1 until a.frames - 1) {
            val v = a.data[f * a.stride + k]
            if (v < level || v < a.data[(f - 1) * a.stride + k] || v <= a.data[(f + 1) * a.stride + k]) continue
            val time = f / a.fps
            if (time - last < gap) continue
            out.add(time)
            last = time
        }
        return out.toFloatArray()
    }

    private fun planDrones(a: Analysis) {
        val swarm = spec.rule == RetroRule.SNARE_SWARM
        val times = if (swarm) peaks(a, 6, .5f, .25f) else peaks(a, 5, .45f, .18f)
        val kt = ArrayList<Float>()
        val kx = ArrayList<Float>()
        val kh = ArrayList<Float>()
        for ((k, td) in times.withIndex()) {
            if (bossKind > 0 && td > bossStart - .5f && td < bossDeath + 1.5f) continue
            val hx = heroX(a, td)
            val room = (W - 24 - hx - 56f).coerceAtLeast(10f)
            kt.add(td)
            kx.add(hx + 56f + rnd(k, 71) * room)
            kh.add(16f + rnd(k, 72) * (if (swarm) 54f else 44f))
        }
        killT = kt.toFloatArray()
        killX = kx.toFloatArray()
        killH = kh.toFloatArray()
    }

    private fun droneSpeed() = if (spec.rule == RetroRule.SNARE_SWARM) 15f else 38f

    private fun droneX(k: Int, t: Float) = killX[k] + (killT[k] - t) * droneSpeed()

    private fun droneLift(k: Int, t: Float) = killH[k] + sin((t + k * .7f) * 3f) * 3f

    /** Screen x and height above the platform of the boss's centre. Uses raw analysis values. */
    private fun bossX(t: Float) = W - 56f + sin(t * 1.3f) * 6f

    private fun bossLift(a: Analysis, t: Float): Float {
        val e = ((t - bossStart) / ENTRY).coerceIn(0f, 1f)
        val drop = (1f - e) * (1f - e) * 170f
        return BOSS_LIFT + sin(t * 2.2f) * 4f + a.value(t, 0).coerceIn(0f, 1f) * 3f + drop
    }

    private fun planShots(a: Analysis) {
        val f = ArrayList<Float>()
        val hit = ArrayList<Float>()
        val x0 = ArrayList<Float>()
        val h0 = ArrayList<Float>()
        val x1 = ArrayList<Float>()
        val h1 = ArrayList<Float>()
        fun aimed(at: Float, tx: Float, th: Float) {
            val mx0 = heroX(a, at) + 6f
            val fire = at - ((tx - mx0) / BLAST_SPEED).coerceAtLeast(.03f)
            f.add(fire)
            hit.add(at)
            x0.add(heroX(a, fire) + 6f)
            h0.add(liftAt(fire) + 6f)
            x1.add(tx)
            h1.add(th)
        }
        for (k in killT.indices) aimed(killT[k], droneX(k, killT[k]), droneLift(k, killT[k]))
        for (at in bossHitT) aimed(at, bossX(at) - 10f, bossLift(a, at))
        // Free blasts on beats and strong hits outside the boss fight.
        var last = -1f
        val free = (beatT.toList() + a.onsetTimes.indices.filter { a.onsetStrengths[it] >= .4f }.map { a.onsetTimes[it] }).sorted()
        for (time in free) {
            if (time - last < .1f) continue
            if (bossKind > 0 && time > bossStart && time < bossDeath + .5f) continue
            last = time
            f.add(time)
            hit.add(-1f)
            x0.add(heroX(a, time) + 6f)
            h0.add(liftAt(time) + 6f)
            x1.add(-1f)
            h1.add(-1f)
        }
        val order = f.indices.sortedBy { f[it] }
        shotT = FloatArray(order.size) { f[order[it]] }
        shotHit = FloatArray(order.size) { hit[order[it]] }
        shotX0 = FloatArray(order.size) { x0[order[it]] }
        shotH0 = FloatArray(order.size) { h0[order[it]] }
        shotX1 = FloatArray(order.size) { x1[order[it]] }
        shotH1 = FloatArray(order.size) { h1[order[it]] }
    }

    private fun planMirror(a: Analysis) {
        mirrorT0 = -1f
        mirrorT1 = -1f
        if (spec.rule != RetroRule.MIRROR_WORLD) return
        var at = if (bossKind > 0) bossDeath else -1f
        if (at < 0f) at = sustainedPeak(a, false)
        if (at < 0f) at = a.duration * .5f
        mirrorT0 = at
        mirrorT1 = at + 8f * barLen
    }

    // ---- Song structure helpers ----

    private fun flowAt(a: Analysis, t: Float): Float {
        val p = (t * a.fps).coerceIn(0f, (a.frames - 1).toFloat())
        val i = p.toInt()
        val j = min(i + 1, a.frames - 1)
        return a.flow[i] + (a.flow[j] - a.flow[i]) * (p - i)
    }

    private fun sectionAt(t: Float): Int {
        if (!sceneChanges) return 0
        val bars = BeatFx.lastAtOrBefore(downT, t) + 1
        return max(bars - 1, 0) / max(sceneBars, 1)
    }

    /** 0..1 progress through the current section. */
    private fun sectionProgress(a: Analysis, t: Float): Float {
        val sec = sectionAt(t)
        val bars = max(sceneBars, 1)
        val i0 = sec * bars
        val s0 = if (sceneChanges && i0 < downT.size && i0 > 0) downT[i0] else 0f
        val i1 = (sec + 1) * bars
        val s1 = if (sceneChanges && i1 < downT.size) downT[i1] else a.duration
        return ((t - s0) / (s1 - s0).coerceAtLeast(.5f)).coerceIn(0f, 1f)
    }

    /** The chasing wall's width in game pixels (0 for other rules). */
    private fun wallWidth(a: Analysis, t: Float): Float {
        if (spec.rule != RetroRule.CHASING_WALL) return 0f
        val u = sectionProgress(a, t)
        return 6f + W * .42f * u.pow(1.6f) * (.6f + .4f * a.value(t, 4).coerceIn(0f, 1f))
    }

    private fun heroX(a: Analysis, t: Float): Float = max(HERO_X.toFloat(), wallWidth(a, t) + 18f)

    private fun rnd(n: Int, salt: Int): Float =
        BeatFx.hash01(n * -1640531535 + salt * 974634273 + (seed + spec.variant) * 668265263)

    /** 0..1 strength of the newest cue of [e] still playing (ramps in and out). */
    private fun eventLevel(t: Float, e: RetroEvent): Float = eventAge(t, e).let {
        if (it < 0f) 0f else min(1f, min(it / .2f, (e.life - it) / .4f)).coerceIn(0f, 1f)
    }

    /** Seconds since the newest cue of [e] that is still playing, or -1. */
    private fun eventAge(t: Float, e: RetroEvent): Float {
        var i = BeatFx.lastAtOrBefore(cues.times, t)
        while (i >= 0 && t - cues.times[i] < 4.5f) {
            if (cues.events[i] == e.ordinal) {
                val age = t - cues.times[i]
                return if (age < e.life) age else -1f
            }
            i--
        }
        return -1f
    }

    // ---- City ----

    private fun sky(pal: IntArray, top: Int, t: Float, sc: Float) {
        if (clearSky) {
            java.util.Arrays.fill(pixels, 0)
            return
        }
        val y1 = (top * .4f).toInt()
        val y2 = (top * .78f).toInt()
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                pixels[row + x] =
                    if (y < y2 - 3) dither(x, y, y1, pal[SKY_TOP], pal[SKY_MID])
                    else dither(x, y, y2, pal[SKY_MID], pal[SKY_LOW])
            }
        }
        val tick = floor(t * 6f).toInt()
        val sparkle = hat.coerceIn(0f, 1f)
        val drift = (sc * .03f).toInt()
        for (i in 0 until 46) {
            if (BeatFx.hash01(i * 977 + tick * 131 + seed) > .75f + .25f * sparkle) continue
            val x = Math.floorMod((rnd(i, 21) * width * 3).toInt() - drift, width)
            val y = (rnd(i, 22) * top * .5f).toInt()
            val c = if (rnd(i, 23) < .3f + .4f * sparkle) WHITE else pal[STAR]
            put(x, y, c)
            if (i % 11 == 0) plus(x, y, c)
        }
        // A band of slow clouds.
        val off = (sc * .06f + t * 2f).toInt()
        val q0 = Math.floorDiv(off - 40, 70)
        val q1 = Math.floorDiv(off + width + 40, 70)
        for (q in q0..q1) {
            if (rnd(q, 51) < .25f) continue
            val cx = q * 70 + (rnd(q, 52) * 30f).toInt() - off
            val cy = (top * (.22f + .2f * rnd(q, 53))).toInt()
            val s = 3 + (rnd(q, 54) * 4f).toInt()
            val c = pal[CLOUD]
            disc(cx - s - 2, cy, s, c)
            disc(cx, cy - s / 2, s + 2, c)
            disc(cx + s + 3, cy, s, c)
            fill(cx - 2 * s - 2, cy, 4 * s + 8, s, c)
        }
    }

    private fun dither(x: Int, y: Int, edge: Int, upper: Int, lower: Int): Int {
        val d = y - edge + 3
        if (d < 0) return upper
        if (d > 5) return lower
        return if (BAYER[(y and 3) * 4 + (x and 3)] < (d * 16 + 8) / 6) lower else upper
    }

    private fun towers(pal: IntArray, top: Int, sc: Float, t: Float) {
        val city = spec.city
        val hs = (top / 110f).coerceIn(.7f, 2.6f) * city.height
        val beat = BeatFx.lastAtOrBefore(beatT, t)
        layer(pal[FAR], 0, pal, top, sc * .12f, 14, 8, 13, 22f * hs, 62f * hs, 1, beat)
        layer(pal[MID], 1, pal, top, sc * .3f, 22, 12, 20, 30f * hs, 84f * hs, 2, beat)
        layer(pal[NEAR], 2, pal, top, sc * .55f, city.towerMax + 6, city.towerMin, city.towerMax, 26f * hs, 76f * hs, 3, beat)
    }

    private fun layer(
        body: Int,
        depth: Int,
        pal: IntArray,
        top: Int,
        scroll: Float,
        slot: Int,
        wMin: Int,
        wMax: Int,
        hMin: Float,
        hMax: Float,
        style: Int,
        beat: Int,
    ) {
        val off = floor(scroll).toInt()
        val q0 = Math.floorDiv(off - slot, slot)
        val q1 = Math.floorDiv(off + width + slot, slot)
        val salt = 100 + depth * 10
        for (q in q0..q1) {
            val w = wMin + (rnd(q, salt) * (wMax - wMin + 1)).toInt()
            val x0 = q * slot + (rnd(q, salt + 1) * (slot - w).coerceAtLeast(1)).toInt() - off
            val h = (hMin + rnd(q, salt + 2) * (hMax - hMin)).toInt()
            val y0 = top - h
            fill(x0, y0, w, h, body)
            // Roof: a stepped crown, a spire with a beacon, or flat.
            val roof = rnd(q, salt + 3)
            if (roof < spec.city.spires) {
                val sx = x0 + w / 2
                fill(sx, y0 - 6 - depth * 2, 1, 6 + depth * 2, body)
                if (depth > 0 && (beat + q) % 2 == 0) put(sx, y0 - 7 - depth * 2, pal[HAZARD])
            } else if (roof < spec.city.spires + .25f) {
                fill(x0 + 2, y0 - 3, w - 4, 3, body)
            }
            if (style == 1) {
                for (y in y0 + 3 until top - 2 step 4) for (x in x0 + 1 until x0 + w - 1 step 3)
                    if (rnd(q * 977 + y * 31 + x, salt + 4) < spec.city.windows * .5f) put(x, y, pal[WINDOW_A])
            } else {
                val gapX = if (style == 2) 3 else 4
                val gapY = if (style == 2) 3 else 4
                val size = if (style == 2) 1 else 2
                for (y in y0 + 3 until top - 3 step gapY) {
                    for (x in x0 + 2 until x0 + w - 2 step gapX) {
                        val r = rnd(q * 977 + y * 31 + x, salt + 4)
                        var lit = r < spec.city.windows
                        if (r < .06f) lit = (beat + x + y) % 2 == 0
                        if (lit) fill(x, y, size, size, if (r < spec.city.windows * .4f) pal[WINDOW_B] else pal[WINDOW_A])
                    }
                }
            }
        }
    }

    private fun darken(top: Int, k: Float) {
        for (y in 0 until min(top, height)) {
            val row = y * width
            for (x in 0 until width) {
                val c = pixels[row + x]
                if (c ushr 24 == 0) continue
                val r = (((c shr 16) and 255) * k).toInt()
                val g = (((c shr 8) and 255) * k).toInt()
                val b = ((c and 255) * k).toInt()
                pixels[row + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    /** Neon signs on the near towers; they blink on the beat and glow with the bass. */
    private fun signs(pal: IntArray, top: Int, sc: Float, t: Float) {
        val city = spec.city
        val slot = city.towerMax + 6
        val off = floor(sc * .55f).toInt()
        val q0 = Math.floorDiv(off - slot, slot)
        val q1 = Math.floorDiv(off + width + slot, slot)
        val beat = BeatFx.lastAtOrBefore(beatT, t)
        val hs = (top / 110f).coerceIn(.7f, 2.6f) * city.height
        for (q in q0..q1) {
            if (rnd(q, 140) >= city.signs) continue
            val w = city.towerMin + (rnd(q, 120) * (city.towerMax - city.towerMin + 1)).toInt()
            val x0 = q * slot + (rnd(q, 121) * (slot - w).coerceAtLeast(1)).toInt() - off
            val h = (26f * hs + rnd(q, 122) * 50f * hs).toInt()
            val on = (beat + q) % 4 != 3 || bass > .7f
            val c = if (rnd(q, 141) < .5f) pal[NEON_A] else pal[NEON_B]
            if (rnd(q, 142) < .5f) {
                val sx = x0 + w - 3
                val sy = top - h + 6
                fill(sx - 1, sy - 1, 4, 14, OUTLINE)
                if (on) fill(sx, sy, 2, 12, c)
            } else {
                val sy = top - h + 4
                fill(x0 + 1, sy - 1, w - 2, 5, OUTLINE)
                if (on) {
                    fill(x0 + 2, sy, w - 4, 3, c)
                    for (x in x0 + 3 until x0 + w - 3 step 3) put(x, sy + 1, WHITE)
                }
            }
        }
    }

    // ---- Foreground ----

    private fun pitAt(wx: Int, sc: Float, a: Analysis): Boolean {
        for (p in pitT) {
            val cx = scrollAt(a, p) + HERO_X
            if (abs(wx - cx) < 12f) return true
        }
        return false
    }

    private fun platform(a: Analysis, pal: IntArray, top: Int, sc: Float) {
        val si = floor(sc).toInt()
        for (x in 0 until width) {
            val wx = x + si
            if (pitT.isNotEmpty() && pitAt(wx, sc, a)) {
                for (y in max(top, 0) until height) pixels[y * width + x] = if (y == top) pal[HAZARD] else OUTLINE
                continue
            }
            for (y in max(top, 0) until height) {
                val ty = y - top
                pixels[y * width + x] =
                    when {
                        ty == 0 -> pal[PLATFORM_LIGHT]
                        ty < 3 -> if (Math.floorMod(wx, 8) == 0 && ty == 1) pal[PLATFORM_LIGHT] else pal[PLATFORM]
                        ty < 5 -> if (Math.floorDiv(wx + ty, 4) % 2 == 0) pal[HAZARD] else OUTLINE
                        ty == 5 -> pal[PLATFORM_DARK]
                        else -> girder(pal, wx, ty - 6)
                    }
            }
        }
    }

    private fun girder(pal: IntArray, wx: Int, gy: Int): Int {
        val cell = Math.floorMod(wx, 24)
        val band = gy % 12
        if (cell == 0 || cell == 1) return pal[PLATFORM]
        if (abs(cell - band * 2) <= 0 || abs(cell - (24 - band * 2)) <= 0) return pal[PLATFORM]
        if (band == 0 && cell % 6 == 3) return pal[NEON_B]
        return pal[PLATFORM_DARK]
    }

    private fun ladder(a: Analysis, pal: IntArray, top: Int, sc: Float, t: Float) {
        var i = BeatFx.lastAtOrBefore(beatT, t - 2f).coerceAtLeast(0)
        while (i < beatT.size) {
            val x = (scrollAt(a, beatT[i]) + HERO_X - sc).roundToInt()
            if (x > width + 12) break
            val y = top - stepH[i].roundToInt()
            if (stepH[i] > .5f) {
                fill(x - 9, y, 18, 3, OUTLINE)
                fill(x - 8, y, 16, 1, pal[PLATFORM_LIGHT])
                fill(x - 8, y + 1, 16, 1, pal[PLATFORM])
                fill(x - 6, y + 3, 12, 1, pal[NEON_A])
            }
            i++
        }
    }

    private fun flames(a: Analysis, t: Float, sc: Float, top: Int) {
        val age = eventAge(t, RetroEvent.FLAME)
        if (age < 0f) return
        val i = BeatFx.lastAtOrBefore(cues.times, t - age + .0001f)
        if (i < 0) return
        val x0 = scrollAt(a, cues.times[i]) + HERO_X + 30f - sc
        val k = sin(PI.toFloat() * age / RetroEvent.FLAME.life)
        val flick = floor(t * 14f).toInt() and 1
        for (j in 0 until 3) {
            val x = (x0 + j * 16).roundToInt()
            val h = (28f * k * (1f - j * .18f)).toInt() + flick
            if (h <= 0) continue
            spike(x, top, 5, h, FLAME_RED)
            spike(x, top, 3, (h * .7f).toInt(), FLAME_ORANGE)
            spike(x, top, 1, (h * .4f).toInt(), FLAME_CORE)
        }
    }

    // ---- Actors ----

    private fun drones(t: Float, top: Int) {
        if (killT.isEmpty()) return
        val lead = (W + 12f) / droneSpeed()
        var k = BeatFx.lastAtOrBefore(killT, t - 1f) + 1
        ink['k'.code] = OUTLINE
        ink['p'.code] = DRONE
        ink['P'.code] = DRONE_DARK
        ink['e'.code] = DRONE_EYE
        val frame = floor(t * 12f).toInt() and 1
        while (k < killT.size && killT[k] - t <= lead) {
            val td = killT[k]
            if (t < td) {
                val x = droneX(k, t).roundToInt()
                val y = top - droneLift(k, t).roundToInt()
                if (x < width + 8) sprite(DRONE_SPRITE[frame], x - 5, y - 4)
            } else {
                burst(droneX(k, td).roundToInt(), top - droneLift(k, td).roundToInt(), t - td, k)
            }
            k++
        }
    }

    /** A drone's death: particles and a heart that floats up. */
    private fun burst(x: Int, y: Int, age: Float, k: Int) {
        if (age < .5f) {
            for (j in 0 until 10) {
                val ang = rnd(k * 16 + j, 81) * 6.2831855f
                val v = 30f + rnd(k * 16 + j, 82) * 40f
                val px = x + (cos(ang) * v * age).roundToInt()
                val py = y + (sin(ang) * v * age + 40f * age * age).roundToInt()
                val c = if (j % 3 == 0) WHITE else if (j % 3 == 1) DRONE else spec.city.palette[NEON_B]
                fill(px, py, 2, 2, c)
            }
            if (age < .08f) disc(x, y, 4, WHITE)
        }
        if (age < .9f) {
            ink['r'.code] = HEART
            ink['R'.code] = WHITE
            sprite(HEART_SPRITE, x - 3, y - 6 - (age * 28f).toInt())
        }
    }

    private fun shots(t: Float, top: Int) {
        var i = BeatFx.lastAtOrBefore(shotT, t - 1.3f) + 1
        while (i < shotT.size && shotT[i] <= t) {
            val f = shotT[i]
            val hitAt = shotHit[i]
            if (hitAt >= 0f) {
                if (t < hitAt) {
                    val u = ((t - f) / (hitAt - f).coerceAtLeast(.001f)).coerceIn(0f, 1f)
                    blast((shotX0[i] + (shotX1[i] - shotX0[i]) * u).roundToInt(), top - (shotH0[i] + (shotH1[i] - shotH0[i]) * u).roundToInt())
                } else if (t - hitAt < .08f) {
                    plus(shotX1[i].roundToInt(), top - shotH1[i].roundToInt(), WHITE)
                }
            } else {
                val x = shotX0[i] + (t - f) * BLAST_SPEED
                if (x < width + 4) blast(x.roundToInt(), top - shotH0[i].roundToInt())
            }
            i++
        }
    }

    private fun blast(x: Int, y: Int) {
        fill(x - 5, y, 3, 1, BLAST_GLOW)
        fill(x - 2, y - 1, 5, 3, BLAST_GLOW)
        fill(x - 1, y, 4, 1, WHITE)
    }

    /** Draws the hero and returns the top row of its sprite. */
    private fun hero(t: Float, hx: Float, top: Int, sc: Float): Int {
        val lift = liftAt(t)
        val x = hx.roundToInt()
        val y = top - 15 - lift.roundToInt()
        val i = BeatFx.lastAtOrBefore(arcT0, t)
        val landing = i >= 0 && t > arcT1[i] && t - arcT1[i] < .07f
        val air = i >= 0 && t <= arcT1[i] && lift - (arcB0[i] + (arcB1[i] - arcB0[i]) * ((t - arcT0[i]) / (arcT1[i] - arcT0[i]).coerceAtLeast(.001f))) > .5f
        val frame =
            when {
                air -> HERO_JUMP
                landing -> HERO_SQUASH
                else -> HERO_RUN[floor(sc / 5f).toInt() and 3]
            }
        val crown = eventAge(t, RetroEvent.CROWN)
        val powered = crown >= .6f || (bossKind == 2 && t >= bossDeath && t < bossDeath + 3f)
        ink['k'.code] = OUTLINE
        ink['h'.code] = if (powered) POWER[floor(t * 12f).toInt() % POWER.size] else HOOD
        ink['H'.code] = HOOD_DARK
        ink['s'.code] = SKIN
        ink['c'.code] = SCARF
        ink['C'.code] = SCARF_DARK
        ink['b'.code] = TUNIC
        ink['B'.code] = TUNIC_DARK
        ink['l'.code] = BOOTS
        ink['g'.code] = GUN
        sprite(frame, x - 6, y)
        // Muzzle flash right after a shot.
        val s = BeatFx.lastAtOrBefore(shotT, t)
        if (s >= 0 && t - shotT[s] < .05f) plus(x + 7, y + 9, WHITE)
        if (crown >= 0f) {
            ink['y'.code] = COIN_MAIN
            ink['Y'.code] = COIN_LIGHT
            ink['o'.code] = COIN_DARK
            val cy = if (crown < .6f) (-10f + (y - 5 + 10f) * (crown / .6f)).roundToInt() else y - 5
            sprite(CROWN_SPRITE, x - 4, cy)
        }
        if (powered) {
            val tick = floor(t * 15f).toInt()
            for (j in 0 until 6) {
                val py = y + 4 + ((BeatFx.hash01(tick * 31 + j * 17 + seed) - .5f) * 10f).toInt()
                put(x - 8 - j * 5, py, if (j % 2 == 0) WHITE else POWER[(tick + j) % POWER.size])
            }
        }
        return y
    }

    private fun wall(a: Analysis, t: Float, hx: Float, heroTop: Int) {
        val w = wallWidth(a, t).toInt()
        val tick = floor(t * 20f).toInt()
        for (y in 0 until height) {
            val edge = w + ((BeatFx.hash01(y / 2 * 131 + tick * 7) - .5f) * 6f).toInt()
            for (x in 0 until min(edge, width)) {
                val r = BeatFx.hash01(x * 31 + (y / 2) * 977 + tick * 13)
                pixels[y * width + x] = WALL[(r * WALL.size).toInt().coerceAtMost(WALL.size - 1)]
            }
            if (edge in 0 until width) pixels[y * width + edge] = WHITE
        }
        // Dash at the start of a section: speed lines behind the hero.
        if (sectionProgress(a, t) < .08f) {
            for (j in 0 until 5) fill(hx.toInt() - 30 - j * 4, heroTop + 2 + j * 3, 18, 1, WHITE)
        }
    }

    private fun sparkles(t: Float, hx: Float, heroTop: Int) {
        val n = (hat.coerceIn(0f, 1.3f) * 5f + high.coerceIn(0f, 1.5f) * 2f).toInt().coerceAtMost(10)
        val tick = floor(t * 15f).toInt()
        for (j in 0 until n) {
            val x = hx.toInt() + ((BeatFx.hash01(tick * 73 + j * 7919 + seed) - .5f) * 40f).toInt()
            val y = heroTop + 7 + ((BeatFx.hash01(tick * 151 + j * 104729 + 3) - .5f) * 34f).toInt()
            plus(x, y, if (j % 2 == 0) WHITE else spec.city.palette[NEON_B])
        }
    }

    // ---- Boss ----

    private fun boss(a: Analysis, pal: IntArray, t: Float, top: Int) {
        if (bossKind == 0 || t < bossStart || t > bossDeath + 1.4f) return
        val bx = bossX(min(t, bossDeath)).roundToInt()
        val by = top - bossLift(a, min(t, bossDeath)).roundToInt()
        if (t < bossDeath) {
            if (bossKind == 2) {
                attacks(a, pal, t, bx, by, top)
                when (spec.boss) {
                    RetroBoss.THRUSTER_SKULL -> skull(pal, t, bx, by)
                    RetroBoss.SHIELD_EYE -> eye(pal, t, bx, by)
                    RetroBoss.HIVE_MOTHER -> hive(pal, t, bx, by)
                }
                if (t >= beamStart) beam(t, bx, by, top)
            } else {
                ink['k'.code] = OUTLINE
                ink['p'.code] = DRONE
                ink['P'.code] = DRONE_DARK
                ink['e'.code] = DRONE_EYE
                spriteScaled(DRONE_SPRITE[floor(t * 12f).toInt() and 1], bx - 10, by - 8, 2)
            }
        } else {
            explosion(pal, t - bossDeath, bx, by, if (bossKind == 2) 1f else .5f)
        }
    }

    private fun beam(t: Float, bx: Int, by: Int, top: Int) {
        val y = top - (liftAt(t) + 6f).roundToInt()
        val x0 = heroXNow.roundToInt() + 7
        val x1 = bx - 8
        val wob = if (floor(t * 30f).toInt() % 2 == 0) 1 else 0
        for (x in x0 until x1) {
            val u = (x - x0).toFloat() / (x1 - x0).coerceAtLeast(1)
            val cy = (y + (by - y) * u).roundToInt()
            fill(x, cy - 3 - wob, 1, 7 + 2 * wob, BLAST_GLOW)
            fill(x, cy - 1, 1, 3, WHITE)
        }
        disc(x1, by, 5 + wob, WHITE)
    }

    private var heroXNow = HERO_X.toFloat()

    private fun attacks(a: Analysis, pal: IntArray, t: Float, bx: Int, by: Int, top: Int) {
        val from = bossStart + ENTRY
        when (spec.boss) {
            RetroBoss.THRUSTER_SKULL -> {
                var j = BeatFx.lastAtOrBefore(downT, t - 1.4f) + 1
                while (j < downT.size && downT[j] <= t) {
                    val d = downT[j]
                    j++
                    if (d < from || d >= beamStart) continue
                    val age = t - d
                    for (s in -1..1) {
                        val ang = PI.toFloat() + .18f * s + .12f
                        val x = bx - 4 + (cos(ang) * 95f * age).roundToInt()
                        val y = by + 10 + (-sin(ang) * 95f * age + 30f * age * age).roundToInt()
                        if (y < top) {
                            disc(x, y, 2, BOSS_EYE)
                            put(x, y, WHITE)
                        }
                    }
                }
            }
            RetroBoss.SHIELD_EYE -> {
                val j = BeatFx.lastAtOrBefore(downT, t)
                if (j >= 0) {
                    val age = t - downT[j]
                    if (downT[j] >= from && downT[j] < beamStart && age < .6f) {
                        val gx = (width - 70 - (width - 50) * (age / .6f)).roundToInt()
                        line(bx - 3, by, gx, top, BOSS_EYE)
                        line(bx - 3, by + 1, gx, top, WHITE)
                        plus(gx, top - 1, WHITE)
                    }
                }
            }
            RetroBoss.HIVE_MOTHER -> {
                var j = BeatFx.lastAtOrBefore(beatT, t - .7f) + 1
                ink['k'.code] = OUTLINE
                ink['p'.code] = pal[HAZARD]
                ink['P'.code] = DRONE_DARK
                ink['e'.code] = WHITE
                while (j < beatT.size && beatT[j] <= t) {
                    val b = beatT[j]
                    j++
                    if (b < from || b >= beamStart) continue
                    val u = ((t - b) / .6f).coerceIn(0f, 1f)
                    val tx = heroXNow + 10f
                    val x = (bx - 10 + (tx - bx + 10) * u).roundToInt()
                    val y = (by + 12 + (top - 6 - by - 12) * u * u).roundToInt()
                    if (u < 1f) sprite(DRONE_SPRITE[j and 1], x - 5, y - 4)
                    else if (t - b < .75f) disc(x, top - 3, 3, WHITE)
                }
            }
        }
    }

    private fun skull(pal: IntArray, t: Float, bx: Int, by: Int) {
        val v = spec.variant
        val flick = floor(t * 16f).toInt() and 1
        for (s in intArrayOf(-14, 14)) {
            fill(bx + s - 3, by + 12, 7, 6, OUTLINE)
            fill(bx + s - 2, by + 12, 5, 5, METAL_DARK)
            flame(bx + s, by + 18, 3, 6 + flick + (bass.coerceIn(0f, 1.5f) * 4f).toInt(), FLAME_ORANGE)
            flame(bx + s, by + 18, 1, 3 + flick, FLAME_CORE)
        }
        if (v and 1 == 1) {
            spike(bx - 12, by - 14, 3, 9, OUTLINE)
            spike(bx + 12, by - 14, 3, 9, OUTLINE)
            spike(bx - 12, by - 14, 2, 8, HORN)
            spike(bx + 12, by - 14, 2, 8, HORN)
        }
        if (v and 2 == 2) {
            fill(bx, by - 28, 1, 9, OUTLINE)
            if (flick == 1) put(bx, by - 29, pal[HAZARD])
        }
        disc(bx, by - 4, 17, OUTLINE)
        disc(bx, by - 4, 16, METAL)
        disc(bx - 6, by - 11, 4, METAL_LIGHT)
        for (k in 0 until 1 + v % 3) fill(bx - 8, by - 15 + k * 3, 16, 1, METAL_DARK)
        fill(bx - 12, by + 7, 24, 9, OUTLINE)
        fill(bx - 11, by + 7, 22, 8, METAL_DARK)
        for (k in 0 until 5) fill(bx - 9 + k * 4, by + 8, 3, 3, BONE)
        val glow = if (bass > .6f || flick == 1) 3 else 2
        for (s in intArrayOf(-7, 7)) {
            disc(bx + s, by - 2, 5, OUTLINE)
            disc(bx + s, by - 2, glow, BOSS_EYE)
            put(bx + s - 1, by - 3, WHITE)
        }
    }

    private fun eye(pal: IntArray, t: Float, bx: Int, by: Int) {
        val plates = 4 + spec.variant % 4
        val phase = t * 1.4f
        for (k in 0 until plates) {
            val ang = phase + k * 6.2831855f / plates
            val px = bx + (cos(ang) * 23f).roundToInt()
            val py = by + (sin(ang) * 20f).roundToInt()
            fill(px - 4, py - 4, 8, 8, OUTLINE)
            fill(px - 3, py - 3, 6, 6, METAL)
            fill(px - 3, py - 3, 6, 1, METAL_LIGHT)
        }
        disc(bx, by, 16, OUTLINE)
        disc(bx, by, 15, METAL_DARK)
        disc(bx, by, 10, OUTLINE)
        disc(bx, by, 9, BONE)
        val look = -2
        disc(bx + look, by + 1, 5, BOSS_EYE)
        disc(bx + look, by + 1, 2, OUTLINE)
        put(bx + look + 2, by - 2, WHITE)
        if (spec.variant and 1 == 1) for (k in 0 until 6) {
            val ang = k * 1.0471976f
            spike(bx + (cos(ang) * 16f).roundToInt(), by + (sin(ang) * 16f).roundToInt() + 2, 1, 4, pal[HAZARD])
        }
    }

    private fun hive(pal: IntArray, t: Float, bx: Int, by: Int) {
        for (dy in -15..15) {
            val half = 20 - abs(dy) / 2
            fill(bx - half - 1, by + dy, 2 * half + 2, 1, OUTLINE)
        }
        for (dy in -14..14) {
            val half = 19 - abs(dy) / 2
            for (x in bx - half until bx + half) {
                val cell = Math.floorMod(x - bx + (if (Math.floorDiv(dy + 15, 4) % 2 == 0) 0 else 2), 4) == 0 || Math.floorMod(dy + 15, 4) == 0
                put(x, by + dy, if (cell) METAL_DARK else METAL)
            }
        }
        val beat = BeatFx.lastAtOrBefore(beatT, t)
        for (k in -1..1) {
            disc(bx + k * 10, by + 13, 3, OUTLINE)
            disc(bx + k * 10, by + 13, 2, if ((beat + k) % 2 == 0) pal[HAZARD] else DRONE)
        }
        disc(bx - 6, by - 4, 3, BOSS_EYE)
        disc(bx + 6, by - 4, 3, BOSS_EYE)
        if (spec.variant and 1 == 1) {
            val sway = (sin(t * 3f) * 2f).roundToInt()
            for (k in intArrayOf(-12, -4, 4, 12)) fill(bx + k + sway, by + 16, 1, 6, OUTLINE)
        }
    }

    private fun explosion(pal: IntArray, age: Float, bx: Int, by: Int, size: Float) {
        if (age >= 1.4f) return
        if (age < .12f) disc(bx, by, (22f * size).toInt(), WHITE)
        if (age < .45f) {
            val r = (age * 130f * size).toInt()
            for (k in 0 until 32) {
                val ang = k / 32f * 6.2831855f
                put(bx + (cos(ang) * r).roundToInt(), by + (sin(ang) * r).roundToInt(), WHITE)
            }
        }
        val n = (36 * size).toInt()
        for (j in 0 until n) {
            val ang = rnd(j, 91) * 6.2831855f
            val v = (40f + rnd(j, 92) * 80f) * size
            val px = bx + (cos(ang) * v * age).roundToInt()
            val py = by + (sin(ang) * v * age + 60f * age * age).roundToInt()
            if (age > 1f && (j + floor(age * 20f).toInt()) % 2 == 0) continue
            fill(px, py, 2 + j % 2, 2 + j % 2, BURST[(j + floor(age * 20f).toInt()) % BURST.size])
        }
        for (j in 0 until 6) {
            val ang = rnd(j, 93) * 6.2831855f
            val px = bx + (cos(ang) * 70f * age).roundToInt()
            val py = by + (sin(ang) * 50f * age + 90f * age * age).roundToInt()
            fill(px, py, 4, 3, METAL)
        }
    }

    private fun fireworks(pal: IntArray, t: Float, top: Int) {
        if (bossKind == 0) return
        val age0 = t - bossDeath
        if (age0 < .3f || age0 > 5f) return
        val rockets = if (bossKind == 2) 6 else 3
        for (k in 0 until rockets) {
            val launch = .3f + k * .5f
            val age = age0 - launch
            if (age < 0f) continue
            val x = 30 + (rnd(k, 61) * 210f).toInt()
            val apex = (top * (.25f + .35f * rnd(k, 62))).toInt()
            val c = intArrayOf(pal[NEON_A], pal[NEON_B], pal[HAZARD], WHITE)[k % 4]
            if (age < .55f) {
                put(x, (top - (top - apex) * (age / .55f)).roundToInt(), c)
                put(x, (top - (top - apex) * (age / .55f)).roundToInt() + 1, FLAME_ORANGE)
                continue
            }
            val b = age - .55f
            if (b > 1.1f || (b > .7f && floor(t * 20f).toInt() % 2 == 0)) continue
            for (j in 0 until 20) {
                val ang = j / 20f * 6.2831855f
                put(x + (cos(ang) * b * 55f).roundToInt(), apex + (sin(ang) * b * 55f + 25f * b * b).roundToInt(), c)
            }
        }
    }

    // ---- Lyric cue effects ----

    private fun cueEffects(pal: IntArray, t: Float, hx: Float, heroTop: Int, top: Int) {
        var age = eventAge(t, RetroEvent.COIN_RAIN)
        if (age >= 0f) {
            ink['y'.code] = COIN_MAIN
            ink['Y'.code] = COIN_LIGHT
            ink['o'.code] = COIN_DARK
            for (j in 0 until 18) {
                val delay = rnd(j, 31) * .8f
                if (age < delay) continue
                val x = (rnd(j, 32) * (width - 8)).toInt()
                val y = (-10f + (age - delay) * 150f).toInt()
                if (y < top) sprite(COIN[COIN_SPIN[(floor(t * 10f).toInt() + j) and 3]], x, y)
            }
        }
        age = eventAge(t, RetroEvent.HEARTS)
        if (age >= 0f) {
            ink['r'.code] = HEART
            ink['R'.code] = WHITE
            for (j in 0 until 6) {
                val x = hx + (rnd(j, 41) - .5f) * 30f + sin(age * 4f + j) * 4f
                val y = heroTop - age * 40f - j * 6f
                sprite(HEART_SPRITE, x.toInt() - 3, y.toInt())
            }
        }
        age = eventAge(t, RetroEvent.BIG_BLAST)
        if (age >= 0f) {
            val half = if (age < .6f) 4 else (4f * (1f - (age - .6f) / .3f)).toInt()
            val y = heroTop + 9
            fill(hx.toInt() + 7, y - half - 1, width, 2 * half + 3, BLAST_GLOW)
            fill(hx.toInt() + 7, y - half / 2, width, half + 1, WHITE)
        }
        val rain = eventLevel(t, RetroEvent.RAIN)
        if (rain > 0f) {
            val count = (80 * rain).toInt()
            for (j in 0 until count) {
                val x = Math.floorMod((rnd(j, 51) * width * 1.3f - t * 60f).toInt(), width)
                val y = Math.floorMod((rnd(j, 52) * height + t * 220f).toInt(), height)
                put(x, y, RAIN)
                put(x - 1, y + 2, RAIN)
                put(x - 1, y + 3, RAIN)
            }
        }
        age = eventAge(t, RetroEvent.SPEED)
        if (age >= 0f) {
            for (j in 0 until 14) {
                val x = Math.floorMod((rnd(j, 61) * width - age * 600f).toInt(), width)
                val y = (rnd(j, 62) * (top - 8)).toInt() + 4
                fill(x, y, 12, 1, WHITE)
            }
        }
    }

    // ---- Text, bars and HUD ----

    private fun mirror() {
        for (y in 0 until height) {
            var l = y * width
            var r = l + width - 1
            while (l < r) {
                val c = pixels[l]
                pixels[l] = pixels[r]
                pixels[r] = c
                l++
                r--
            }
        }
    }

    private fun banners(a: Analysis, t: Float, top: Int) {
        val blink = floor(t * 8f).toInt() % 2 == 0
        val clip = max(0f, start)
        if (t >= clip && t < clip + 2.4f) {
            val name = spec.city.label.uppercase()
            centered(name, (top * .3f).toInt(), 2, spec.city.palette[NEON_B])
            centered("RULE: " + spec.rule.label.uppercase(), (top * .3f).toInt() + 14, 1, WHITE)
        }
        if (bossKind > 0 && t >= bossStart && t < bossStart + 2f && blink)
            centered(if (bossKind == 2) "BOSS ENCOUNTER !!!" else "MINI BOSS !!", (top * .3f).toInt(), 2, WARN)
        if (mirrorT0 >= 0f && t >= mirrorT0 && t < mirrorT0 + 1.6f && blink)
            centered("MIRROR WORLD", (top * .45f).toInt(), 2, spec.city.palette[NEON_A])
        if (bossKind > 0 && t >= bossDeath + .4f && t < bossDeath + 4f) {
            centered(if (bossKind == 2) "STAGE CLEAR!" else "CLEAR!", (top * .32f).toInt(), 3, COIN_LIGHT)
            val score = score(a, bossDeath + .001f)
            centered("SCORE " + score.toString().padStart(6, '0'), (top * .32f).toInt() + 20, 2, WHITE)
        }
    }

    private fun centered(s: String, y: Int, scale: Int, c: Int) = text(s, (width - textWidth(s, scale)) / 2, y, scale, c)

    /** The boss's health, 1 full .. 0 dead, at [t]. Valid after a [render]. */
    fun bossHp(t: Float): Float {
        if (bossKind == 0) return 0f
        if (t >= bossDeath) return 0f
        if (t >= beamStart) return .15f * (1f - (t - beamStart) / (bossDeath - beamStart).coerceAtLeast(.01f))
        val total = bossHitT.size
        if (total == 0) return 1f - .85f * ((t - bossStart) / (beamStart - bossStart).coerceAtLeast(.01f)).coerceIn(0f, 1f)
        val hits = BeatFx.lastAtOrBefore(bossHitT, t) + 1
        val keep = if (bossKind == 2) .85f else 1f
        return 1f - keep * hits / total
    }

    private fun bossBar(t: Float) {
        if (bossKind == 0 || t < bossStart + ENTRY * .5f || t >= bossDeath) return
        val y = height - 9
        text(if (bossKind == 2) "BOSS" else "MINI", 34, y, 1, WHITE)
        val x0 = 54
        val w = 180
        fill(x0 - 1, y - 1, w + 2, 7, OUTLINE)
        fill(x0, y, w, 5, HP_BACK)
        val fillW = (w * bossHp(t)).roundToInt()
        fill(x0, y, fillW, 5, BOSS_EYE)
        fill(x0, y, fillW, 1, HP_SHINE)
    }

    private fun score(a: Analysis, t: Float): Int {
        val kills = BeatFx.lastAtOrBefore(killT, t) + 1
        val fired = BeatFx.lastAtOrBefore(cues.times, t) + 1
        val bossBonus = if (bossKind > 0 && t >= bossDeath) (if (bossKind == 2) 10000 else 2500) else 0
        return min(999999, kills * 100 + fired * 250 + bossBonus)
    }

    private fun hud(a: Analysis, t: Float, y: Int) {
        val level = if (bossKind > 0 && t >= bossDeath) 2 else 1
        text("PLAYER 1", 8, y, 1, WHITE)
        text("LEVEL $level", 8, y + 7, 1, spec.city.palette[NEON_B])
        val inFight = bossKind == 2 && t >= bossStart + ENTRY && t < bossDeath
        val taken = if (inFight) ((t - bossStart - ENTRY) / barLen).toInt().coerceIn(0, 4) else 0
        val hp = 8 - taken
        fill(7, y + 13, 8 * 6 + 1, 6, OUTLINE)
        for (k in 0 until 8) fill(8 + k * 6, y + 14, 5, 4, if (k < hp) (if (hp > 3) HP_GOOD else WARN) else HP_BACK)
        val score = score(a, t).toString().padStart(6, '0')
        val sx = width - 8 - textWidth(score, 2)
        text("SCORE", width - 8 - textWidth("SCORE", 1), y, 1, WHITE)
        text(score, sx, y + 7, 2, WHITE)
        val left = max(0, ceil((if (end > 0f) end else a.duration) - t).toInt())
        val clock = "TIME " + (left / 60) + ":" + (left % 60).toString().padStart(2, '0')
        text(clock, width - 8 - textWidth(clock, 1), y + 19, 1, if (left <= 10 && floor(t * 4f).toInt() % 2 == 0) WARN else WHITE)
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

    private fun line(x0: Int, y0: Int, x1: Int, y1: Int, c: Int) {
        val steps = max(abs(x1 - x0), abs(y1 - y0)).coerceAtLeast(1)
        for (s in 0..steps) put(x0 + (x1 - x0) * s / steps, y0 + (y1 - y0) * s / steps, c)
    }

    /** A pointed triangle standing on [baseY], [half] pixels wide each side, [h] tall. */
    private fun spike(x: Int, baseY: Int, half: Int, h: Int, c: Int) {
        for (r in 0 until h) {
            val w = half * (h - r) / h
            fill(x - w, baseY - 1 - r, 2 * w + 1, 1, c)
        }
    }

    /** A downward flame from [y], [half] wide, [h] long. */
    private fun flame(x: Int, y: Int, half: Int, h: Int, c: Int) {
        for (r in 0 until h) {
            val w = half * (h - r) / h
            fill(x - w, y + r, 2 * w + 1, 1, c)
        }
    }

    private fun sprite(s: Sprite, x0: Int, y0: Int) = spriteScaled(s, x0, y0, 1)

    private fun spriteScaled(s: Sprite, x0: Int, y0: Int, k: Int) {
        for (y in 0 until s.h) {
            for (x in 0 until s.w) {
                val code = s.data[y * s.w + x].toInt()
                if (code == 0) continue
                fill(x0 + x * k, y0 + y * k, k, k, ink[code])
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
        const val HERO_X = 64
        const val PX_PER_FLOW = 46f
        const val MAX_LIFT = 38f
        const val LOW_PEAK = 52f
        const val MIN_JUMP = .18f
        const val MAX_JUMP = 1.6f
        const val BLAST_SPEED = 260f
        const val ENTRY = 1.2f
        const val BOSS_LIFT = 58f
        /** Boss gating: drop strength, energy rise over the build-up, earliest fight end. */
        const val BOSS_DROP = .35f
        const val BOSS_RISE = .05f
        const val MIN_FIGHT = 6f
        /** Boss gating without a drop: 4-bar mean energy and its rise over the 4 bars before. */
        const val PEAK_ENERGY = .72f
        const val PEAK_RISE = .12f

        /** Top row of the platform for a buffer [h] game pixels tall. */
        fun groundTop(h: Int) = h - max(24, (h * .22f).toInt())

        /** Top row of the HUD; lower in tall frames, clear of the Reels/TikTok top bar. */
        fun hudTop(h: Int) = if (h > 300) 26 else 5

        /** Centre of the crown emblem slot in the HUD, in units of the 1080-wide frame. */
        fun crownY(frameHeight: Float) = (hudTop(ceil(frameHeight / PIXEL).toInt()) + 10) * PIXEL

        /**
         * The optional CRT pass as an alpha mask (0 clear .. 255 black), [w] x [h] pixels:
         * scanlines every [pitch] pixels (one per game pixel row), a vignette and rounded
         * corners. Drawn in black over the game layer.
         */
        fun crtMask(w: Int, h: Int, pitch: Float): ByteArray {
            val out = ByteArray(w * h)
            val r = min(w, h) * .06f
            for (y in 0 until h) {
                val phase = (y % pitch) / pitch
                val scan = if (phase >= .62f) .3f else 0f
                val ny = (y + .5f) / h - .5f
                for (x in 0 until w) {
                    val nx = (x + .5f) / w - .5f
                    val vig = ((nx * nx + ny * ny) * 1.7f).coerceIn(0f, 1f).pow(1.6f) * .8f
                    val dx = max(0f, max(r - x, x - (w - 1 - r)))
                    val dy = max(0f, max(r - y, y - (h - 1 - r)))
                    val corner = ((sqrt(dx * dx + dy * dy) - r + 1.5f) / 1.5f).coerceIn(0f, 1f)
                    val a = 1f - (1f - scan) * (1f - vig) * (1f - corner)
                    out[y * w + x] = (a * 255f).roundToInt().coerceIn(0, 255).toByte()
                }
            }
            return out
        }

        private fun rgb(v: Int) = v or (0xFF shl 24)

        val OUTLINE = rgb(0x14101E)
        val WHITE = rgb(0xFFFFFF)
        val WARN = rgb(0xFF3048)
        val HOOD = rgb(0xFF7A2E)
        val HOOD_DARK = rgb(0xB04A12)
        val SKIN = rgb(0xF6C49A)
        val SCARF = rgb(0xF7C843)
        val SCARF_DARK = rgb(0xB8861E)
        val TUNIC = rgb(0x2E3550)
        val TUNIC_DARK = rgb(0x1A1E33)
        val BOOTS = rgb(0x5A3420)
        val GUN = rgb(0xA8B4D8)
        val COIN_MAIN = rgb(0xF7C843)
        val COIN_LIGHT = rgb(0xFFF2A8)
        val COIN_DARK = rgb(0xB07E1A)
        val DRONE = rgb(0xA040E0)
        val DRONE_DARK = rgb(0x5A2090)
        val DRONE_EYE = rgb(0xFF3048)
        val HEART = rgb(0xFF3D7F)
        val BLAST_GLOW = rgb(0x4FD8FF)
        val METAL = rgb(0x6A6E8A)
        val METAL_LIGHT = rgb(0xB8BCD8)
        val METAL_DARK = rgb(0x34364C)
        val HORN = rgb(0xE8E0C8)
        val BONE = rgb(0xF0ECDC)
        val BOSS_EYE = rgb(0xFF2840)
        val HP_BACK = rgb(0x3A0A14)
        val HP_SHINE = rgb(0xFF8090)
        val HP_GOOD = rgb(0x5CFF7A)
        val FLAME_RED = rgb(0xFF3A1E)
        val FLAME_ORANGE = rgb(0xFF9A2E)
        val FLAME_CORE = rgb(0xFFF2A8)
        val RAIN = rgb(0x9FD8FF)
        val POWER = intArrayOf(rgb(0xFF4D6D), rgb(0xFFD34D), rgb(0x5CF2E0), rgb(0xB28CFF))
        val BURST = intArrayOf(rgb(0xFFFFFF), rgb(0xFFE45C), rgb(0xFF7A2A), rgb(0xFF3048))
        val WALL = intArrayOf(rgb(0xFF2840), rgb(0x14101E), rgb(0x3A0A14), rgb(0xFF7A2A), rgb(0x14101E))

        // City palette slots (RetroCity.palette).
        const val SKY_TOP = 0
        const val SKY_MID = 1
        const val SKY_LOW = 2
        const val STAR = 3
        const val CLOUD = 4
        const val FAR = 5
        const val MID = 6
        const val NEAR = 7
        const val WINDOW_A = 8
        const val WINDOW_B = 9
        const val NEON_A = 10
        const val NEON_B = 11
        const val PLATFORM = 12
        const val PLATFORM_LIGHT = 13
        const val PLATFORM_DARK = 14
        const val HAZARD = 15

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
                "...kbBbbsggg",
                "...kbBbbbk..",
                "...kBBBBBk..",
            )
        private val BODY_B =
            listOf(
                "CcckcccCck..",
                "c..kbbbbbk..",
                "...kbBbbsggg",
                "...kbBbbbk..",
                "...kBBBBBk..",
            )
        private val BODY_UP =
            listOf(
                "cCckccccck..",
                "cc.kbbbbbk..",
                "...kbBbbsggg",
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
        val HERO_JUMP = Sprite(HEAD + BODY_UP + listOf("...kllkllk..", "...kllk.kk..", "....kk......"))
        val HERO_SQUASH =
            Sprite(
                listOf("............", "............") +
                    HEAD +
                    listOf("cCckccccck..", "...kbBbbsggg", "...kBBBBBk..", ".kllk..kllk.", "kkkk....kkkk")
            )

        val COIN =
            arrayOf(
                Sprite(listOf("..kkkk..", ".kyYYyk.", "kyYyyyok", "kyYyyyok", "kyYyyyok", "kyyyyook", ".kyoook.", "..kkkk..")),
                Sprite(listOf("...kk...", "..kYyk..", ".kYyyok.", ".kYyyok.", ".kYyyok.", ".kyyook.", "..kook..", "...kk...")),
                Sprite(listOf("...kk...", "...Yk...", "...yk...", "...yk...", "...yk...", "...yk...", "...ok...", "...kk...")),
            )
        val COIN_SPIN = intArrayOf(0, 1, 2, 1)

        val DRONE_SPRITE =
            arrayOf(
                Sprite(listOf("kkkk..kkkk", "....kk....", "..kkkkkk..", ".kppppppk.", "kppkeekppk", "kpppppppPk", ".kPPPPPPk.", "..kk..kk..")),
                Sprite(listOf(".kk....kk.", "....kk....", "..kkkkkk..", ".kppppppk.", "kppkeekppk", "kpppppppPk", ".kPPPPPPk.", "..kk..kk..")),
            )
        val HEART_SPRITE = Sprite(listOf(".kk.kk.", "kRrkrrk", "krrrrrk", ".krrrk.", "..krk..", "...k..."))
        val CROWN_SPRITE = Sprite(listOf("y...y...y", "yk.kyk.ky", "yyyyyyyyy", "yYyyYyyYy", "ooooooooo"))

        /** 3x5 pixel font: 15 bits per glyph, rows top to bottom. */
        private val FONT: Map<Char, Int> =
            mapOf(
                    '0' to "111101101101111", '1' to "010110010010111", '2' to "111001111100111",
                    '3' to "111001111001111", '4' to "101101111001001", '5' to "111100111001111",
                    '6' to "111100111101111", '7' to "111001001010010", '8' to "111101111101111",
                    '9' to "111101111001111", 'A' to "010101111101101", 'B' to "110101110101110",
                    'C' to "011100100100011", 'D' to "110101101101110", 'E' to "111100110100111",
                    'F' to "111100110100100", 'G' to "011100101101011", 'H' to "101101111101101",
                    'I' to "111010010010111", 'J' to "001001001101010", 'K' to "101101110101101",
                    'L' to "100100100100111", 'M' to "101111111101101", 'N' to "110101101101101",
                    'O' to "010101101101010", 'P' to "110101110100100", 'Q' to "010101101110011",
                    'R' to "110101110101101", 'S' to "011100010001110", 'T' to "111010010010010",
                    'U' to "101101101101111", 'V' to "101101101101010", 'W' to "101101101111101",
                    'X' to "101101010101101", 'Y' to "101101010010010", 'Z' to "111001010100111",
                    '!' to "010010010000010", ':' to "000010000010000", '-' to "000000111000000",
                    '.' to "000000000000010",
                )
                .mapValues { it.value.toInt(2) }

        fun textWidth(s: String, scale: Int) = s.length * 4 * scale - scale
    }
}
