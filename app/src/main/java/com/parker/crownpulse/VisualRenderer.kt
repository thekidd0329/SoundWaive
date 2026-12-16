package com.parker.crownpulse

import android.content.Context
import android.graphics.*
import java.util.Random
import kotlin.math.*

/** Preview and export share this exact deterministic drawing engine and music clock. */
class VisualRenderer(context: Context) {
    private val crown = BitmapFactory.decodeStream(context.assets.open("crown.png"))
    private val paper = BitmapFactory.decodeStream(context.assets.open("paper.png"))
    var artwork: Bitmap? = null
    /** Full-size imported photo (source for [PhotoBackground]). */
    var backdrop: Bitmap? = null
    /** Bottom layer: color, photo, GIF or video frame chosen by music time. */
    var background: BackgroundSource? = null
    /** Word-timed lyrics for this song (null = none); shown when the look's "lyrics" is on. */
    var lyrics: LyricsOverlay? = null
    private val blur = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
    private val blurCanvas = Canvas(blur)
    private val blurRect = RectF()
    private val bgRect = RectF()
    private var crownInk: Int? = null
    private var crownFilter: ColorFilter? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val stampRect = RectF()
    // Beat effects: tints for the snare color split and the beat clock for the current frame.
    // All preallocated so the effects add no per-frame allocation.
    private val splitRed = Color.rgb(255, 59, 48)
    private val splitCyan = Color.rgb(40, 228, 255)
    private val splitRedFilter = PorterDuffColorFilter(splitRed, PorterDuff.Mode.SRC_IN)
    private val splitCyanFilter = PorterDuffColorFilter(splitCyan, PorterDuff.Mode.SRC_IN)
    /** Seconds since the latest (0) and previous (1) beat; -1 when there is none. */
    private val beatAge = FloatArray(2)
    /** Strength 0..1 of those beats. */
    private val beatPower = FloatArray(2)
    /** Whether those beats start a bar. */
    private val beatDown = BooleanArray(2)
    /** Seconds since the latest (0) and previous (1) bar line; -1 when there is none. */
    private val barAge = FloatArray(2)
    /** Whether the latest beat is an odd-numbered one (the tilt on beats leans the other way). */
    private var beatOdd = false
    /** Number of the latest beat (0 = first), -1 before the first beat; drives the orbit dots. */
    private var beatIndex = -1
    // Note color glow: a soft white disc kept as an alpha mask (ALPHA_8), so drawing it takes
    // its color from the paint and any hue costs no new bitmap, shader or filter per frame.
    private val halo: Bitmap = run {
        val size = 128
        val disc = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader =
            RadialGradient(
                size / 2f,
                size / 2f,
                size / 2f,
                intArrayOf(Color.WHITE, Color.argb(120, 255, 255, 255), Color.TRANSPARENT),
                floatArrayOf(0f, .42f, 1f),
                Shader.TileMode.CLAMP,
            )
        Canvas(disc).drawCircle(size / 2f, size / 2f, size / 2f, paint)
        disc.extractAlpha().also { disc.recycle() }
    }
    private val haloRect = RectF()
    /** Hue, agreement and presence of the recent notes (see [BeatFx.noteColor]). */
    private val glowNote = FloatArray(3)
    private val glowHsv = FloatArray(3)
    private val screenRect = RectF()
    // Ripple on hits: age and strength of the hit that ripples the symbol this frame (see
    // [BeatFx.latestHit]), its amount (0 = off) and one reusable mesh for drawBitmapMesh.
    private val hitInfo = floatArrayOf(-1f, 0f)
    private var rippleAmount = 0f
    private val meshVerts = FloatArray((MESH + 1) * (MESH + 1) * 2)
    // Flash on drops: age (-1 = none) and strength of the latest drop this frame.
    private var dropAge = -1f
    private var dropPower = 0f
    // Light rays on bass: one reusable path for all the beams.
    private val rayPath = Path()
    // 8-bit side-scroller scene (style RetroScroller.STYLE): the game is drawn into a small pixel
    // buffer and scaled up without filtering, so every game pixel stays a sharp square.
    private val retro = RetroScroller()
    private var retroBitmap: Bitmap? = null
    private val retroPaint = Paint()
    private val retroRect = RectF()
    // The level (city, boss, rule) and lyric cues, cached per song, look and lyrics.
    private val retroLibrary: RetroLibrary =
        runCatching { RetroLibrary.parse(context.assets.open("retro/library.json").bufferedReader().use { it.readText() }) }
            .getOrDefault(RetroLibrary.EMPTY)
    private var specOf: Analysis? = null
    private var specKey = ""
    private var retroSpec: LevelSpec? = null
    private var cuesOf: LyricTimings? = null
    private var cuesOn = false
    // CRT screen pass: an alpha mask drawn in black over the game layer, cached per frame size.
    private var crtBitmap: Bitmap? = null
    private val crtPaint = Paint().apply { color = Color.BLACK }
    // Sound blob: outline points and one reusable path for the smooth curve through them.
    private val blobX = FloatArray(BeatFx.BLOB_POINTS)
    private val blobY = FloatArray(BeatFx.BLOB_POINTS)
    private val blobPath = Path()
    // Sound wave line and ring: one reusable path for both.
    private val wavePath = Path()
    // The vignette only changes when its strength or the frame height does, so keep it.
    private var vignetteShader: Shader? = null
    private var vignetteKey = Float.NaN
    private var vignetteHeight = Float.NaN
    /** One grain speck: x, y and size (see [BeatFx.grainSpeck]). */
    private val speck = FloatArray(3)
    private val path = Path()
    private var h = 1920f
    private val tau = (Math.PI * 2).toFloat()
    private val white = Color.rgb(229, 228, 222)
    private val originals =
        arrayOf(
            intArrayOf(0x08090C, 0xF04A37, 0xB36BEE, 0xDDF75D),
            intArrayOf(0x10080D, 0xDDF75D, 0xF04A37, 0xB36BEE),
            intArrayOf(0x0E0818, 0xB36BEE, 0xDDF75D, 0xF04A37),
            intArrayOf(0x080D0D, 0xDDF75D, 0xB36BEE, 0xF04A37),
            intArrayOf(0x21070E, 0xF04A37, 0xB36BEE, 0xDDF75D),
        )

    private fun ink(color: Int, alpha: Float = 1f, width: Float = 1f, fill: Boolean = false) {
        p.reset()
        p.isAntiAlias = true
        p.isFilterBitmap = true
        p.color = color or (0xff shl 24)
        p.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        p.strokeWidth = width
        p.style = if (fill) Paint.Style.FILL else Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
    }

    private fun line(
        c: Canvas,
        x: Float,
        y: Float,
        x2: Float,
        y2: Float,
        col: Int,
        width: Float = 1f,
        a: Float = 1f,
    ) {
        ink(col, a, width)
        c.drawLine(x, y, x2, y2, p)
    }

    private fun circle(
        c: Canvas,
        x: Float,
        y: Float,
        r: Float,
        col: Int,
        width: Float = 1f,
        a: Float = 1f,
        fill: Boolean = false,
    ) {
        if (r <= 0) return
        ink(col, a, width, fill)
        c.drawCircle(x, y, r, p)
    }

    private fun rect(c: Canvas, x: Float, y: Float, w: Float, hh: Float, col: Int, a: Float = 1f) {
        ink(col, a, fill = true)
        c.drawRect(x, y, x + w, y + hh, p)
    }

    private fun yy(y: Float) = y * h / 1920f

    private fun palette(s: Settings, mode: Int): IntArray {
        return when (s.s("palette")) {
            "Original" -> originals[mode]
            "Neon" -> intArrayOf(0x050712, 0x48E5F0, 0xFF48CB, 0xDDF75D)
            "Aurora" -> intArrayOf(0x060A1B, 0x7BF1CF, 0x9E7BFF, 0x4D90FF)
            "Sunset" -> intArrayOf(0x1A090F, 0xFF6B45, 0xFFCA60, 0xD15AE0)
            "Ice" -> intArrayOf(0x061629, 0xA3EEFF, 0x459AFF, 0xFFFFFF)
            "Candy" -> intArrayOf(0x170A20, 0xFF75C3, 0xAA7EFF, 0x63EFE0)
            "Monochrome" -> intArrayOf(0x09090C, 0xBBBBBB, 0xFFFFFF, 0x777777)
            else ->
                intArrayOf(
                    s.color("background"),
                    s.color("accent1"),
                    s.color("accent2"),
                    s.color("accent3"),
                )
        }
    }

    private fun mode(t: Float, a: Analysis, s: Settings): Int {
        if (!s.b("sceneChanges")) return 0
        if (s.s("preset") == "Original crown" && abs(a.duration - 197.79f) < .1f) {
            val times =
                floatArrayOf(
                    0f,
                    19.19f,
                    46.78f,
                    73.89f,
                    88.86f,
                    117.86f,
                    147.34f,
                    160.07f,
                    181.73f,
                    192.11f,
                )
            val modes = intArrayOf(0, 1, 3, 2, 1, 4, 0, 3, 1, 0)
            var j = 0
            for (i in times.indices) if (t >= times[i]) j = i
            return modes[j]
        }
        // Change scenes on tracked bar lines when the analysis has a beat grid; a manual
        // tempo override (or an older analysis file) keeps the original fixed-length bars.
        val bar = if (s.f("tempoOverride") >= 30) null else a.barIndex(t)
        if (bar != null)
            return ((bar - 1).coerceAtLeast(0) / s.i("sceneBars").coerceAtLeast(1) +
                s.i("seed") % 5) % 5
        return ((t /
                (60f / (if (s.f("tempoOverride") >= 30) s.f("tempoOverride") else a.bpm) *
                    4 *
                    s.i("sceneBars").coerceAtLeast(1)))
            .toInt() + s.i("seed") % 5) % 5
    }

    /**
     * Fills [beatAge], [beatPower], [beatDown] and [barAge] for music time [t]. Uses the tracked
     * beat grid when there is one; a manual tempo override or an older analysis file without a
     * grid uses a fixed 4/4 grid from 0 s, matching how scene changes pick their bars.
     */
    private fun updateBeatClock(t: Float, a: Analysis, s: Settings) {
        val override = s.f("tempoOverride")
        if (override >= 30f || a.beatTimes.isEmpty()) {
            val period = BeatFx.period(if (override >= 30f) override else a.bpm)
            val latest = if (period > 0f) floor(t / period).toInt() else -1
            beatOdd = latest >= 0 && latest % 2 == 1
            beatIndex = latest
            for (k in 0..1) {
                beatAge[k] = BeatFx.gridAge(t, period, k)
                barAge[k] = BeatFx.gridAge(t, period * 4, k)
                beatPower[k] = .8f
                beatDown[k] = latest - k >= 0 && (latest - k) % 4 == 0
            }
            return
        }
        val i = BeatFx.lastAtOrBefore(a.beatTimes, t)
        beatOdd = i >= 0 && i % 2 == 1
        beatIndex = i
        for (k in 0..1) {
            val j = i - k
            if (j >= 0) {
                beatAge[k] = t - a.beatTimes[j]
                beatPower[k] = a.beatStrengths[j].coerceIn(0f, 1f)
                beatDown[k] = a.beatIsDownbeat[j]
            } else {
                beatAge[k] = -1f
                beatPower[k] = 0f
                beatDown[k] = false
            }
            barAge[k] = BeatFx.ageOf(a.downbeatTimes, t, k)
        }
    }

    /**
     * Thin rings that leave the symbol on every beat, with a bolder double ring on the first
     * beat of each bar. Rings ease out (fast start, gentle stop) and fade with a cubic decay.
     */
    private fun shockwaves(
        c: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        amount: Float,
        beatInk: Int,
        barInk: Int,
    ) {
        val base = size * .5f
        for (k in 0..1) {
            val age = barAge[k]
            val fade = BeatFx.decay(age, BeatFx.DOWNBEAT_RING_LIFE)
            if (fade < .01f) continue
            val r = base + BeatFx.ringTravel(age, BeatFx.DOWNBEAT_RING_LIFE) * 760f
            val alpha = (.7f * fade * amount).coerceIn(0f, 1f)
            circle(c, cx, cy, r, barInk, 1.5f + 6f * fade, alpha)
            circle(c, cx, cy, r * .86f, barInk, 1f + 2.5f * fade, alpha * .5f)
        }
        for (k in 0..1) {
            if (beatDown[k]) continue // the bar ring already marks this beat
            val age = beatAge[k]
            val fade = BeatFx.decay(age, BeatFx.BEAT_RING_LIFE)
            if (fade < .01f) continue
            val r = base + BeatFx.ringTravel(age, BeatFx.BEAT_RING_LIFE) * 430f
            val alpha = (.45f * fade * amount * (.5f + .5f * beatPower[k])).coerceIn(0f, 1f)
            circle(c, cx, cy, r, beatInk, 1.2f + 3f * fade, alpha)
        }
    }

    /**
     * Build-up rings: during the build-up before a drop, a ring falls in from far out onto the
     * symbol on each of the last two beats, the reverse of the beat rings. They get bolder as
     * the [tension] rises and fade as they land.
     */
    private fun buildRings(
        c: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        tension: Float,
        amount: Float,
        color: Int,
    ) {
        val base = size * .5f
        for (k in 0..1) {
            val age = beatAge[k]
            if (!(age >= 0f) || age >= BeatFx.BUILD_RING_LIFE) continue
            val fall = BeatFx.buildRingFall(age)
            val left = 1f - age / BeatFx.BUILD_RING_LIFE
            val alpha = (.6f * tension * amount * left).coerceIn(0f, 1f)
            if (alpha < .01f) continue
            circle(c, cx, cy, base + (1f - fall) * 900f, color, 1.5f + 5f * tension, alpha)
        }
    }

    /**
     * Light rays on bass: [BeatFx.RAYS] thin beams fan out from behind the symbol, slowly
     * turning with the music's flow. They appear when the bass passes [BeatFx.RAY_THRESHOLD],
     * get brighter and wider with it, and every other beam is narrower. One reused path, one
     * draw call, no allocation.
     */
    private fun lightRays(
        c: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        bass: Float,
        flow: Float,
        amount: Float,
        color: Int,
    ) {
        val alpha = BeatFx.rayAlpha(bass, amount)
        if (alpha < .01f) return
        val half = BeatFx.rayHalfAngle(bass)
        val inner = size * .3f
        val outer = 2400f
        val turn = flow * .05f
        rayPath.reset()
        for (j in 0 until BeatFx.RAYS) {
            val mid = turn + j * tau / BeatFx.RAYS
            val w = if (j % 2 == 0) half else half * .55f
            rayPath.moveTo(cx + cos(mid) * inner, cy + sin(mid) * inner)
            rayPath.lineTo(cx + cos(mid - w) * outer, cy + sin(mid - w) * outer)
            rayPath.lineTo(cx + cos(mid + w) * outer, cy + sin(mid + w) * outer)
            rayPath.close()
        }
        ink(color, alpha, fill = true)
        c.drawPath(rayPath, p)
    }

    /**
     * A soft glow behind the symbol whose color follows the notes: each note's place on the
     * circle of fifths sets the hue, so a key or chord change slowly turns the glow. Clear
     * chords give a deep color, busy passages a paler one, and the bass makes it brighter
     * and bigger. Without detected notes it glows in the palette's main color.
     */
    private fun noteGlow(
        c: Canvas,
        t: Float,
        a: Analysis,
        cx: Float,
        cy: Float,
        size: Float,
        bass: Float,
        amount: Float,
        fallback: Int,
    ) {
        val alpha = BeatFx.glowAlpha(bass, amount)
        if (alpha < .01f) return
        BeatFx.noteColor(a.noteTimes, a.noteMidi, a.noteVelocity, t, glowNote)
        val presence = glowNote[2]
        val color =
            if (presence < .05f) fallback
            else {
                glowHsv[0] = glowNote[0]
                glowHsv[1] = (.3f + .6f * glowNote[1]) * min(1f, presence * 2f)
                glowHsv[2] = 1f
                Color.HSVToColor(glowHsv)
            }
        val r = size * (.62f + .2f * bass.coerceIn(0f, 1f))
        haloRect.set(cx - r, cy - r * 1.12f, cx + r, cy + r * 1.12f)
        ink(color, alpha, fill = true)
        c.drawBitmap(halo, null, haloRect, p)
    }

    /**
     * Orbit dots: [BeatFx.ORBIT_DOTS] dots circle the symbol and move one step on every beat,
     * overshooting a little and settling, so they land on the beat and make a full turn
     * every two bars. They swell on each beat (more on the first beat of a bar) and each
     * leaves two fading dots behind while it moves. At most 12 circles, no allocation.
     */
    private fun orbitDots(
        c: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        amount: Float,
        color: Int,
    ) {
        val age = beatAge[0]
        val pos = BeatFx.orbitSteps(beatIndex, age)
        if (pos < 0f) return
        val step = tau / BeatFx.ORBIT_STEPS
        val pulse = BeatFx.orbitPulse(age, beatPower[0], beatDown[0])
        val rx = size * .66f
        val ry = rx * 1.12f
        val dot = (5f + 7f * pulse) * (.6f + .4f * amount.coerceIn(0f, 2f))
        val alpha = ((.45f + .35f * pulse) * amount).coerceIn(0f, 1f)
        if (alpha < .01f) return
        for (k in 2 downTo 0) {
            // k = 0 is the dot itself; 1 and 2 are where it was 35 and 70 ms ago.
            val at = if (k == 0) pos else BeatFx.orbitSteps(beatIndex, max(0f, age - k * .035f))
            if (k > 0 && abs(pos - at) < .02f) continue
            val r = dot * (if (k == 0) 1f else if (k == 1) .7f else .5f)
            val a = alpha * (if (k == 0) 1f else if (k == 1) .45f else .2f)
            for (j in 0 until BeatFx.ORBIT_DOTS) {
                val angle = at * step + j * tau / BeatFx.ORBIT_DOTS - tau / 4
                circle(c, cx + cos(angle) * rx, cy + sin(angle) * ry, r, color, a = a, fill = true)
            }
        }
    }

    /**
     * Sound blob: a soft closed shape around the symbol whose outline is the spectrum, bass
     * at the bottom and treble at the top, mirrored left and right, swelling with the bass.
     * Each band is averaged with its level 60 ms earlier so the edge flows instead of
     * flickering. Drawn as one quadratic curve through the midpoints of [BeatFx.BLOB_POINTS]
     * points (a smooth closed spline), filled faintly, outlined, and outlined again a little
     * smaller in the accent color. One reused path, no allocation.
     */
    private fun soundBlob(
        c: Canvas,
        t: Float,
        a: Analysis,
        cx: Float,
        cy: Float,
        size: Float,
        bass: Float,
        amount: Float,
        color: Int,
        accent: Int,
    ) {
        val n = BeatFx.BLOB_POINTS
        val base = size * .56f
        val back = max(0f, t - .06f)
        for (j in 0 until n) {
            val band = 8 + BeatFx.blobBand(j, n, a.bands)
            val v = .6f * a.value(t, band) + .4f * a.value(back, band)
            val r = base * BeatFx.blobRadius(v, bass, amount)
            // Point 0 at the bottom (angle a quarter turn, y grows downward).
            val angle = j * tau / n + tau / 4
            blobX[j] = cx + cos(angle) * r
            blobY[j] = cy + sin(angle) * r * 1.1f
        }
        blobPath.reset()
        blobPath.moveTo((blobX[n - 1] + blobX[0]) * .5f, (blobY[n - 1] + blobY[0]) * .5f)
        for (j in 0 until n) {
            val next = if (j + 1 == n) 0 else j + 1
            blobPath.quadTo(
                blobX[j],
                blobY[j],
                (blobX[j] + blobX[next]) * .5f,
                (blobY[j] + blobY[next]) * .5f,
            )
        }
        blobPath.close()
        val lift = bass.coerceIn(0f, 1f)
        val k = amount.coerceIn(0f, 2f)
        ink(color, (.07f * k).coerceIn(0f, 1f), fill = true)
        c.drawPath(blobPath, p)
        ink(color, ((.3f + .3f * lift) * k).coerceIn(0f, 1f), 3f + 3f * lift)
        c.drawPath(blobPath, p)
        val save = c.save()
        c.scale(.86f, .86f, cx, cy)
        ink(accent, ((.15f + .2f * lift) * k).coerceIn(0f, 1f), 2f)
        c.drawPath(blobPath, p)
        c.restoreToCount(save)
    }

    /**
     * Sound wave line: the song's actual waveform (the 256 samples the engine stores for
     * every analysis frame, about 186 ms of sound) drawn as a glowing line across the frame
     * through the symbol, like an oscilloscope. It starts on a rising zero crossing so steady
     * notes stand still (see [BeatFx.waveTrigger]), is scaled to the frame's peak and the
     * energy, tapers to the rest line at both ends and thickens with the bass. One reused
     * path, two draws, no allocation.
     */
    private fun waveLine(
        c: Canvas,
        a: Analysis,
        index: Int,
        y: Float,
        energy: Float,
        bass: Float,
        amount: Float,
        color: Int,
        accent: Int,
    ) {
        val off = index * a.stride + 8 + a.bands
        val n = BeatFx.WAVE_POINTS
        val start = BeatFx.waveTrigger(a.data, off, a.waves, n)
        val gain = BeatFx.waveGain(BeatFx.wavePeak(a.data, off, a.waves), energy, amount)
        val height = 150f
        wavePath.reset()
        for (j in 0 until n) {
            val u = j / (n - 1f)
            val v = BeatFx.waveAt(a.data, off, a.waves, start + j) * gain * BeatFx.waveTaper(u)
            val x = 30f + u * 1020f
            val py = y - v * height
            if (j == 0) wavePath.moveTo(x, py) else wavePath.lineTo(x, py)
        }
        val lift = bass.coerceIn(0f, 1f)
        ink(accent, .16f + .14f * lift, 10f + 8f * lift)
        c.drawPath(wavePath, p)
        ink(color, .85f, 2.5f + 2.5f * lift)
        c.drawPath(wavePath, p)
    }

    /**
     * Sound wave ring: the same waveform wrapped around the symbol, the left and right halves
     * mirrored so the loop closes without a seam (sample 0 at the bottom, the last one at the
     * top). It moves with every sound, not only the beat, and thickens with the bass. One
     * reused path, two draws, no allocation.
     */
    private fun waveRing(
        c: Canvas,
        a: Analysis,
        index: Int,
        cx: Float,
        cy: Float,
        size: Float,
        energy: Float,
        bass: Float,
        amount: Float,
        color: Int,
        accent: Int,
    ) {
        val off = index * a.stride + 8 + a.bands
        val half = BeatFx.WAVE_RING_HALF
        val n = 2 * half
        val start = BeatFx.waveTrigger(a.data, off, a.waves, half + 1)
        val gain = BeatFx.waveGain(BeatFx.wavePeak(a.data, off, a.waves), energy, amount)
        val base = size * .64f
        val reach = size * .14f
        wavePath.reset()
        for (j in 0 until n) {
            val v = BeatFx.waveAt(a.data, off, a.waves, start + BeatFx.waveRingSample(j, half))
            val r = base + v * gain * reach
            // Point 0 at the bottom (angle a quarter turn, y grows downward).
            val angle = j * tau / n + tau / 4
            val x = cx + cos(angle) * r
            val y = cy + sin(angle) * r * 1.1f
            if (j == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
        }
        wavePath.close()
        val lift = bass.coerceIn(0f, 1f)
        ink(accent, .14f + .14f * lift, 9f + 7f * lift)
        c.drawPath(wavePath, p)
        ink(color, .75f, 2f + 2f * lift)
        c.drawPath(wavePath, p)
    }

    /**
     * Star warp: streaks fly out from behind the symbol toward the edges, faster in loud, busy
     * parts and surging on kicks, like flying through stars. Every star's place is a function
     * of the music flow (see [BeatFx.warpTravel]) and a hash, so preview and export match;
     * each new trip gets a new direction. Stars speed up as they go (depth squared) and their
     * tails grow with the energy. At most [BeatFx.WARP_STARS] lines, no allocation.
     */
    private fun starWarp(
        c: Canvas,
        s: Settings,
        flow: Float,
        cx: Float,
        cy: Float,
        size: Float,
        energy: Float,
        amount: Float,
        detail: Float,
        accent: Int,
    ) {
        val count = (BeatFx.WARP_STARS * detail).toInt()
        val seed = s.i("seed")
        val start = size * .3f
        val reach = 1500f
        val tail = .06f + .08f * energy.coerceIn(0f, 1.5f)
        for (j in 0 until count) {
            val d = BeatFx.warpTravel(BeatFx.hash01(j * 7 + seed * 13 + 5), flow)
            val trip = floor(d)
            val z = d - trip
            val alpha = BeatFx.warpAlpha(z, energy, amount)
            if (alpha < .01f) continue
            val angle = BeatFx.hash01(j * 7 + trip.toInt() * 101 + seed) * tau
            val dx = cos(angle)
            val dy = sin(angle)
            val r = start + z * z * reach
            val back = max(0f, z - tail)
            val rt = start + back * back * reach
            line(
                c,
                cx + dx * rt,
                cy + dy * rt,
                cx + dx * r,
                cy + dy * r,
                if (j % 4 == 0) accent else white,
                1.2f + 2.2f * z,
                alpha,
            )
        }
    }

    /**
     * Small four-point glints around the symbol on hi-hat hits. Places come from a hash of
     * the music time (a new set 15 times a second), so preview and export match; each set
     * fades a little before the next one replaces it.
     */
    private fun sparkles(
        c: Canvas,
        t: Float,
        s: Settings,
        cx: Float,
        cy: Float,
        size: Float,
        hat: Float,
        amount: Float,
        accent: Int,
    ) {
        val count = BeatFx.sparkleCount(hat, amount)
        if (count == 0) return
        val clock = t * 15f
        val slot = clock.toInt()
        val fade = 1f - .6f * (clock - slot)
        val strength = ((hat - BeatFx.SPARKLE_THRESHOLD) / (1f - BeatFx.SPARKLE_THRESHOLD))
            .coerceIn(0f, 1f)
        for (j in 0 until count) {
            val n = slot * 7919 + j * 131 + s.i("seed") * 17
            val angle = BeatFx.hash01(n) * tau
            val rad = size * (.34f + .5f * BeatFx.hash01(n + 1))
            val x = cx + cos(angle) * rad
            val y = cy + sin(angle) * rad * 1.15f
            val len = (9f + 20f * BeatFx.hash01(n + 2)) * (.6f + .4f * strength)
            val alpha = (.5f + .5f * BeatFx.hash01(n + 3)) * fade * min(1f, .4f + strength)
            val col = if (j % 3 == 0) accent else white
            line(c, x - len, y, x + len, y, col, 2f, alpha)
            line(c, x, y - len, x, y + len, col, 2f, alpha)
            val d = len * .35f
            line(c, x - d, y - d, x + d, y + d, col, 1.2f, alpha * .6f)
            line(c, x - d, y + d, x + d, y - d, col, 1.2f, alpha * .6f)
        }
    }

    fun draw(
        c: Canvas,
        width: Int,
        height: Int,
        time: Float,
        a: Analysis,
        s: Settings,
        export: Boolean = false,
        post: PostFx? = null,
    ) {
        h = 1080f * height / width
        val t = (time + s.f("syncOffset") / 1000).coerceIn(0f, a.duration)
        val index = a.index(t)
        val frame = (t * 30).toInt()
        val phase = if (s.i("seed") == 8139) 0f else (s.i("seed") % 997) * .073f
        var flow = a.flow[index] * s.f("speed") + phase
        fun feature(k: Int): Float {
            val current = a.value(t, k)
            val past = a.value((t - s.f("smooth") * .35f).coerceAtLeast(0f), k)
            return (current * (1 - s.f("smooth") * .5f) + past * s.f("smooth") * .5f) *
                s.f("sensitivity")
        }
        val bass = (feature(0) * s.f("bassGain")).coerceIn(0f, 1.8f)
        val energy = feature(3).coerceIn(0f, 1.5f)
        val high = feature(2) * s.f("highGain")
        val kick =
            when (s.s("reaction")) {
                "Bass" -> bass
                "Snare" -> feature(6) * s.f("midGain")
                "Highs" -> feature(7) * s.f("highGain")
                "Energy" -> energy
                else -> feature(5) * s.f("bassGain")
            }.coerceIn(0f, 1.7f)
        val snare = (feature(6) * s.f("midGain")).coerceIn(0f, 1.3f)
        val hat = (feature(7) * s.f("highGain")).coerceIn(0f, 1.3f)
        val md = mode(t, a, s)
        val pal = palette(s, md)
        val bg = if (s.s("background") == "#08090C") pal[0] else s.color("background")
        val primary = pal[1]
        val secondary = pal[2]
        val tertiary = pal[3]
        val detail =
            if (export || s.s("quality") == "High") 1f
            else if (s.s("quality") == "Battery saver") .5f else .75f
        c.save()
        c.scale(width / 1080f, width / 1080f)
        c.clipRect(0f, 0f, 1080f, h)
        post?.let {
            it.bg = bg or (0xff shl 24)
            it.height = h
            it.mirror = s.b("mirror")
        }
        if (post != null && post.ownsBase) {
            // GPU export: the shader pass paints the background color, the video (straight
            // from the decoder's texture) and the paper grain under this frame, so the frame
            // starts transparent. Every layer here is drawn source-over, so the result is the
            // same as drawing them onto the background.
            c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            val pulse = s.b("backgroundPulse")
            post.bgAlpha = BackgroundMath.visibleAlpha(s.f("backgroundDim"), kick, pulse)
            post.bgZoom = if (pulse) BackgroundMath.pulseZoom(bass) else 1f
            post.bgFit = s.s("backgroundFit") == BackgroundMath.FIT
            post.paper = if (s.f("grain") > 0) PostFx.alpha(s.f("grain") * .09f) else 0f
        } else {
            c.drawColor(bg or (0xff shl 24))
            if (s.s("backgroundType") != BackgroundMath.COLOR)
                background?.frame(time)?.let { drawBackground(c, it, s, bass, kick) }
            if (s.f("grain") > 0) {
                ink(white, s.f("grain") * .09f, fill = true)
                screenRect.set(0f, 0f, 1080f, h)
                c.drawBitmap(paper, null, screenRect, p)
            }
        }
        // The side-scroller is the scene layer: above the background (a chosen photo or video
        // shows through its sky), below the symbol, effects and full-frame layers. Drawn before
        // shake and mirroring so the game and its HUD stay upright and on the pixel grid.
        val scroller = s.s("style") == RetroScroller.STYLE
        if (scroller) drawRetro(c, t, a, s, bass, kick, snare, hat, high)
        var cx =
            540 +
                (sin(flow * .48f) * 105 + sin(flow * .19f) * 55) * s.f("drift") +
                s.f("positionX") * 400
        var cy = yy(910 + cos(flow * .37f) * 210 * s.f("drift")) + s.f("positionY") * h * .35f
        if (md == 2) {
            cx += sin(flow * .7f) * 60 * s.f("drift")
            cy += yy(sin(flow * .57f) * 130 * s.f("drift"))
        }
        if (scroller) {
            // The symbol is the HUD emblem, centred in the top bar between coins and world.
            cx = 540f
            cy = RetroScroller.crownY(h)
        }
        val shakeX = sin(frame * 2f) * snare * s.f("shake") * 30
        val shakeY = cos(frame * 1.7f) * snare * s.f("shake") * 20
        c.translate(shakeX, shakeY)
        post?.let {
            it.shakeX = shakeX
            it.shakeY = shakeY
        }
        if (s.b("mirror")) {
            c.translate(1080f, 0f)
            c.scale(-1f, 1f)
        }
        updateBeatClock(t, a, s)
        rippleAmount = if (s.b("hitRipple")) s.f("hitRippleAmount") else 0f
        if (rippleAmount > 0f) {
            BeatFx.latestHit(a.onsetTimes, a.onsetStrengths, t, hitInfo)
        } else {
            hitInfo[0] = -1f
        }
        val dropAmount = if (s.b("dropFlash")) s.f("dropFlashAmount") else 0f
        val drop = if (dropAmount > 0f) BeatFx.lastAtOrBefore(a.dropTimes, t) else -1
        dropAge = if (drop >= 0) t - a.dropTimes[drop] else -1f
        dropPower = if (drop >= 0) a.dropStrengths[drop] else 0f
        // Build-up before drops: tension rises over the seconds before each drop and falls to
        // 0 on it. Known ahead of time from the song's drops, so preview and export match.
        val buildAmount = if (s.b("buildUp")) s.f("buildUpAmount") else 0f
        val tension =
            if (buildAmount > 0f) BeatFx.buildTension(a.dropTimes, a.dropStrengths, t) else 0f
        // Punch in on the first beat of each bar: a short zoom around the symbol that settles
        // within half a second. The layers zoom; background, grain, vignette and text do not.
        val punchSave = c.save()
        if (s.b("downbeatPunch")) {
            val zoom = BeatFx.punchScale(barAge[0], s.f("punchAmount"))
            if (zoom > 1.0005f) c.scale(zoom, zoom, cx, cy)
        }
        if (tension > 0f) {
            // Slow push-in toward the symbol during a build-up; released on the drop.
            val zoom = BeatFx.buildZoom(tension, buildAmount)
            if (zoom > 1.0005f) c.scale(zoom, zoom, cx, cy)
        }
        if (s.b("beatTilt")) {
            // Tilt on beats: the layers lean a little on each beat, alternating left and right.
            val tilt =
                BeatFx.tiltDegrees(beatAge[0], beatOdd, beatPower[0], s.f("beatTiltAmount"))
            if (abs(tilt) > .01f) c.rotate(tilt, cx, cy)
        }
        if (s.b("grid")) grid(c, flow, pal, energy)
        filaments(c, t, a, s, flow, energy, kick, md, pal, detail)
        rings(c, t, a, s, flow, cx, cy, energy, kick, md, pal, detail)
        if (s.b("starWarp") && s.f("starWarpAmount") > 0f)
            starWarp(
                c,
                s,
                flow,
                cx,
                cy,
                690 * s.f("scale"),
                energy,
                s.f("starWarpAmount"),
                detail,
                tertiary,
            )
        val tunnel = s.i("trails").coerceIn(0, 18)
        for (j in 0 until tunnel) {
            val z = (j.toFloat() / tunnel + flow * .032f) % 1
            val size = 200 + z.pow(1.8f) * 2400
            val angle = sin(flow * .23f) * .44f + (z - .5f) * (if (md == 3) .9f else .45f)
            symbolOutline(
                c,
                s,
                t - j * .035f,
                size,
                cx + sin(flow * .6f + z * 3) * z * 170,
                cy + yy(cos(flow * .44f + z * 2) * z * 330),
                angle,
                1.15f + z * 2.1f,
                (.13f + .25f * (1 - z)) * (.5f + energy * .65f),
            )
        }
        if (s.b("notes")) {
            for (r in 0 until min(2, s.i("noteLayers"))) score(c, t, a, s, flow, pal, r, detail)
        }
        if (s.b("spokes")) {
            for (j in 0 until 60) {
                val angle = j / 60f * tau + flow * .11f
                val v = a.value(t, 8 + (j * 7) % 80)
                val rad = 360 + 80 * sin(angle * 3 + flow * .4f)
                val len = 70 + v * (180 + 220 * energy) + hat * 70
                line(
                    c,
                    cx + cos(angle) * rad,
                    cy + yy(sin(angle) * rad * 1.7f),
                    cx + cos(angle) * (rad + len),
                    cy + yy(sin(angle) * (rad + len) * 1.7f),
                    if (j % 3 == 0) tertiary else secondary,
                    if (j % 5 == 0) 2.6f else 1.3f,
                    .18f + .35f * v,
                )
            }
        }
        if (s.b("bars")) bars(c, t, a, s, pal, energy)
        if (s.b("waveLine") && s.f("waveLineAmount") > 0f)
            waveLine(c, a, index, cy, energy, bass, s.f("waveLineAmount"), white, secondary)
        if (s.s("style") == "Bloom") bloom(c, t, a, s, flow, cx, cy, pal, energy)
        val count = s.i("echoes").coerceIn(0, 10)
        for (j in 0 until count) {
            val ph = flow * (.32f + j * .012f) + j * tau / count
            val sx = 540 + cos(ph) * (440 + 40 * sin(flow * .3f + j))
            val sy = yy(960 + sin(ph * .89f + j * .35f) * (850 + 70 * cos(flow * .3f)))
            val size =
                (130 + 80 * (.5f + .5f * sin(flow * .7f + j))) * (1 + .22f * kick) * s.f("scale")
            stamp(
                c,
                s,
                t - j * .08f,
                size,
                sx,
                sy,
                .4f * sin(flow * .6f + j) + ph * .16f,
                .3f + .3f * energy,
            )
        }
        val angle =
            if (scroller) 0f
            else .12f * sin(flow * .65f) +
                .055f * sin(flow * 1.4f) +
                snare * .018f * sin(frame * 2f) +
                flow * s.f("spin") * .15f
        var size = 690 * (.83f + .18f * bass + .22f * kick * s.f("zoom")) * s.f("scale")
        if (md == 2) size *= .89f
        // Release Pack reframing: in a frame shorter than it is wide the symbol and everything
        // sized from it shrink to stay inside the frame (16:9 is 1080 x 608 here).
        if (s.b("fitSymbolToFrame")) size *= BackgroundMath.symbolFit(h)
        if (s.s("preset") == "Original crown" && t in 148f..160f) size *= .83f
        if (scroller)
            size = RetroScroller.CROWN_SIZE * s.f("scale") * (1f + .12f * kick * s.f("zoom"))
        for (j in tunnel downTo 1) {
            val q = j.toFloat() / tunnel
            symbolOutline(
                c,
                s,
                t - j * .05f,
                size * (1 + q * .65f),
                cx + sin(flow * .8f - j * .12f) * q * 290,
                cy + yy(cos(flow * .61f - j * .14f) * q * 580),
                angle - j * .025f,
                1.6f + q * 1.8f,
                .16f + .25f * (1 - q),
            )
        }
        if (s.b("lightRays") && s.f("lightRaysAmount") > 0f)
            lightRays(c, cx, cy, size, bass, flow, s.f("lightRaysAmount"), secondary)
        if (s.b("noteGlow") && s.f("noteGlowAmount") > 0f)
            noteGlow(c, t, a, cx, cy, size, bass, s.f("noteGlowAmount"), primary)
        if (s.b("soundBlob") && s.f("soundBlobAmount") > 0f)
            soundBlob(c, t, a, cx, cy, size, bass, s.f("soundBlobAmount"), secondary, tertiary)
        if (s.b("waveRing") && s.f("waveRingAmount") > 0f)
            waveRing(
                c,
                a,
                index,
                cx,
                cy,
                size,
                energy,
                bass,
                s.f("waveRingAmount"),
                primary,
                tertiary,
            )
        val bounceSave = c.save()
        if (s.b("beatBounce")) {
            // Bounce on beats: the symbol squashes on each beat, rebounds and settles, and
            // stretches up just before the next beat. Pivots on the symbol's base so it lands.
            val period =
                if (beatAge[0] >= 0f && beatAge[1] >= 0f) beatAge[1] - beatAge[0] else 0f
            val v =
                BeatFx.bounceStretch(beatAge[0], period, beatPower[0], s.f("beatBounceAmount"))
            if (abs(v) > .002f) c.scale(1f / (1f + v), 1f + v, cx, cy + size * .42f)
        }
        if (s.b("colorSplit")) {
            // Snare hits split the symbol into red and cyan copies behind it (RGB split).
            val offset = BeatFx.splitOffset(snare, s.f("colorSplitAmount"))
            if (offset > .5f) {
                val ghost = s.f("opacity") * .6f
                stamp(c, s, t, size, cx + offset, cy, angle, ghost, splitRed, ripple = true)
                stamp(c, s, t, size, cx - offset, cy, angle, ghost, splitCyan, ripple = true)
            }
        }
        if (s.b("brightFringe") && s.f("brightFringeAmount") > 0f) {
            // Bright, airy sounds push red and cyan copies out around the symbol (a radial
            // rainbow edge); the brightness is the spectral centroid of this frame's bands.
            val centroid = BeatFx.spectralCentroid(a.data, index * a.stride + 8, a.bands)
            val grow = BeatFx.fringeScale(high, centroid, s.f("brightFringeAmount"))
            if (grow > .002f) {
                val ghost = s.f("opacity") * .45f
                stamp(c, s, t, size * (1 + 2 * grow), cx, cy, angle, ghost, splitRed, true)
                stamp(c, s, t, size * (1 + grow), cx, cy, angle, ghost, splitCyan, true)
            }
        }
        stamp(c, s, t, size, cx, cy, angle, s.f("opacity"), ripple = true)
        c.restoreToCount(bounceSave)
        if (s.b("beatOrbit") && s.f("beatOrbitAmount") > 0f)
            orbitDots(c, cx, cy, size, s.f("beatOrbitAmount"), tertiary)
        if (s.b("shockwaves") && s.f("shockwaveAmount") > 0f)
            shockwaves(c, cx, cy, size, s.f("shockwaveAmount"), secondary, tertiary)
        if (tension > .01f) buildRings(c, cx, cy, size, tension, buildAmount, tertiary)
        if (dropAmount > 0f) {
            // Drop wave: one wide ring that sweeps past the edges of the frame.
            val fade = BeatFx.decay(dropAge, BeatFx.DROP_LIFE)
            if (fade > .01f) {
                val r = size * .5f + BeatFx.ringTravel(dropAge, BeatFx.DROP_LIFE) * 2000f
                val alpha = (.8f * fade * dropAmount * dropPower).coerceIn(0f, 1f)
                circle(c, cx, cy, r, white, 4f + 22f * fade, alpha)
            }
        }
        if (s.b("sparkles")) sparkles(c, t, s, cx, cy, size, hat, s.f("sparkleAmount"), tertiary)
        if (kick > .16f && s.i("rings") > 0) {
            val age = -.15f * ln(max(kick, .001f))
            for (j in 0..2) {
                c.save()
                c.translate(cx, cy)
                c.rotate(angle * 180 / PI.toFloat())
                c.scale(1f, 1.28f)
                circle(
                    c,
                    0f,
                    0f,
                    size * .62f + age * 1500 + j * 27,
                    tertiary,
                    2.5f - j * .5f,
                    kick * (.43f - j * .09f),
                )
                c.restore()
            }
        }
        bursts(c, t, a, s, energy, pal, detail)
        if (s.b("notes")) {
            if (s.i("noteLayers") >= 3) score(c, t, a, s, flow, pal, 2, detail)
            detached(c, t, a, s, pal)
        }
        if (snare > .38f && s.f("glitch") > 0) {
            for (j in 0..4) {
                val y = yy(((frame * 19 + j * 359) % 1920).toFloat())
                val x = ((frame * 31 + j * 197) % 1080).toFloat()
                rect(
                    c,
                    x - 300,
                    y,
                    150 + snare * 260,
                    (1 + j % 3).toFloat(),
                    secondary,
                    snare * s.f("glitch"),
                )
                rect(c, x - 70, y + 6, 40 + hat * 110, 2f, white, snare * s.f("glitch") * .6f)
            }
        }
        c.restoreToCount(punchSave)
        // Full-frame layers: darkening, flash, grain specks, vignette, titles and fades. On a
        // GPU export they are left out here and the shader pass adds them in the same order
        // from [post], in one pass instead of six full-frame blends.
        val dark = if (tension > 0f) BeatFx.buildDark(tension, buildAmount) else 0f
        val flash = if (dropAmount > 0f) BeatFx.dropFlash(dropAge, dropPower, dropAmount) else 0f
        val grainAlpha = (.09f + .13f * high) * s.f("grain") * 2
        val start = s.f("trimStart")
        val end =
            if (s.f("trimEnd") > start) s.f("trimEnd").coerceAtMost(a.duration) else a.duration
        val fadeIn =
            if (s.f("fadeIn") > 0) ((time - start) / s.f("fadeIn")).coerceIn(0f, 1f) else 1f
        val fadeOut =
            if (s.f("fadeOut") > 0) ((end - time) / s.f("fadeOut")).coerceIn(0f, 1f) else 1f
        val fade = 1 - min(fadeIn, fadeOut)
        val fadeAlpha = fade * fade * (3 - 2 * fade)
        if (post != null) {
            post.dark = if (dark > .005f) PostFx.alpha(dark) else 0f
            post.flash = if (flash > .005f) PostFx.alpha(flash) else 0f
            post.grainBase = BeatFx.grainBase(frame, s.i("seed"))
            post.grainAlpha = if (s.f("grain") > 0) PostFx.alpha(grainAlpha) else 0f
            post.vignette =
                if (s.f("vignette") > 0)
                    (s.f("vignette") * 200).toInt().coerceIn(0, 255) / 255f
                else 0f
            post.fade = if (fade > 0) PostFx.alpha(fadeAlpha) else 0f
            // The GPU pass draws the lyrics layer from its own strip texture (see GpuPost).
            post.lyricsOn = LyricsOverlay.visible(s, lyrics)
            post.lyricsTime = t
            c.restore()
            return
        }
        // Lyrics directly above the symbol and scene (LayerOrder hook, see LyricsZ).
        if (LayerOrder.lyrics == LyricsZ.ABOVE_SYMBOL) drawLyrics(c, t, s, shakeX, shakeY)
        // The frame darkens a little as the build-up tightens, so the drop lands brighter.
        if (dark > .005f) rect(c, -100f, -100f, 1280f, h + 200f, Color.BLACK, dark)
        // Flash on drops: the whole frame lights up and fades within DROP_LIFE. Drawn a bit
        // past the edges so screen shake never uncovers a strip.
        if (flash > .005f) rect(c, -100f, -100f, 1280f, h + 200f, white, flash)
        if (s.f("grain") > 0) {
            // One speck per 135-unit cell at a hashed spot, so the GPU export draws the very
            // same specks (see BeatFx.grainSpeck) and preview and export agree.
            val base = BeatFx.grainBase(frame, s.i("seed"))
            val rows = ceil(h / BeatFx.GRAIN_CELL).toInt()
            for (cell in 0 until rows * BeatFx.GRAIN_COLUMNS) {
                if (detail < 1f && (cell % 4) >= detail * 4) continue
                BeatFx.grainSpeck(base, cell, speck)
                rect(c, speck[0], speck[1], speck[2], speck[2], white, grainAlpha)
            }
        }
        if (s.f("vignette") > 0) {
            ink(Color.BLACK, fill = true)
            if (vignetteShader == null || vignetteKey != s.f("vignette") || vignetteHeight != h) {
                vignetteKey = s.f("vignette")
                vignetteHeight = h
                vignetteShader =
                    RadialGradient(
                        540f,
                        h * .5f,
                        max(700f, h * .68f),
                        intArrayOf(
                            Color.TRANSPARENT,
                            Color.argb((vignetteKey * 200).toInt(), 0, 0, 0),
                        ),
                        null,
                        Shader.TileMode.CLAMP,
                    )
            }
            p.shader = vignetteShader
            c.drawRect(0f, 0f, 1080f, h, p)
            p.shader = null
        }
        drawText(c, s)
        // Lyrics above titles and full-frame effects, under the fade (LayerOrder hook).
        if (LayerOrder.lyrics == LyricsZ.TOP) drawLyrics(c, t, s, shakeX, shakeY)
        if (fade > 0) rect(c, 0f, 0f, 1080f, h, bg, fadeAlpha)
        c.restore()
    }

    /**
     * Renders the 8-bit side-scroller for music time [t] and draws it as the scene layer. The
     * game frame is a pure function of [t], the analysis and the look (see [RetroScroller]), so
     * the preview, the CPU export and the GPU export draw the same pixels.
     */
    private fun drawRetro(
        c: Canvas,
        t: Float,
        a: Analysis,
        s: Settings,
        bass: Float,
        kick: Float,
        snare: Float,
        hat: Float,
        high: Float,
    ) {
        val r = retro
        val override = s.f("tempoOverride")
        r.seed = s.i("seed")
        r.speed = s.f("speed")
        r.fixedGrid = override >= 30f
        r.tempo = if (override >= 30f) override else a.bpm
        r.sceneBars = s.i("sceneBars").coerceAtLeast(1)
        r.sceneChanges = s.b("sceneChanges")
        val start = s.f("trimStart")
        r.end = if (s.f("trimEnd") > start) min(s.f("trimEnd"), a.duration) else a.duration
        r.bass = bass
        r.kick = kick
        r.snare = snare
        r.hat = hat
        r.high = high
        r.clearSky = s.s("backgroundType") != BackgroundMath.COLOR
        r.start = start
        val key = s.i("seed").toString() + "|" + s.s("levelCity") + "|" + s.s("levelBoss") + "|" + s.s("levelRule")
        if (specOf !== a || specKey != key || retroSpec == null) {
            retroSpec = LevelSpec.resolve(a, s.i("seed"), s.s("levelCity"), s.s("levelBoss"), s.s("levelRule"))
            specOf = a
            specKey = key
        }
        r.spec = retroSpec!!
        // Lyric cues come from the word timings whenever the song has them (shown or not).
        val timings = lyrics?.timings
        if (cuesOf !== timings || !cuesOn) {
            r.cues = if (timings == null) RetroCues.EMPTY else retroLibrary.cues(timings.words.map { it.onset to it.text })
            cuesOf = timings
            cuesOn = true
        }
        r.render(a, t, h)
        var bitmap = retroBitmap
        if (bitmap == null || bitmap.width != r.width || bitmap.height != r.height) {
            bitmap = Bitmap.createBitmap(r.width, r.height, Bitmap.Config.ARGB_8888)
            retroBitmap = bitmap
        }
        bitmap.setPixels(r.pixels, 0, r.width, 0, 0, r.width, r.height)
        retroRect.set(0f, 0f, r.width * RetroScroller.PIXEL, r.height * RetroScroller.PIXEL)
        c.drawBitmap(bitmap, null, retroRect, retroPaint)
        if (s.b("crt")) {
            val ch = ceil(h).toInt().coerceAtLeast(1)
            var mask = crtBitmap
            if (mask == null || mask.height != ch) {
                mask = Bitmap.createBitmap(1080, ch, Bitmap.Config.ALPHA_8)
                mask.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(RetroScroller.crtMask(1080, ch, RetroScroller.PIXEL)))
                crtBitmap = mask
            }
            c.drawBitmap(mask, 0f, 0f, crtPaint)
        }
    }

    /**
     * The lyrics layer on the Canvas path (preview and CPU export). The frame is shaken and
     * maybe mirrored at this point; both are undone so the words stay still and readable,
     * exactly like the GPU pass, which samples them in plain screen space.
     */
    private fun drawLyrics(c: Canvas, t: Float, s: Settings, shakeX: Float, shakeY: Float) {
        val overlay = lyrics ?: return
        if (!LyricsOverlay.visible(s, overlay)) return
        val save = c.save()
        if (s.b("mirror")) {
            // The mirror transform is its own inverse.
            c.translate(1080f, 0f)
            c.scale(-1f, 1f)
        }
        c.translate(-shakeX, -shakeY)
        overlay.draw(c, h, t, s)
        c.restoreToCount(save)
    }

    /** Paper texture for the GPU pass's grain (the same image the Canvas path draws). */
    internal val paperImage: Bitmap
        get() = paper

    /**
     * Titles alone on a transparent [width] x [height] bitmap, placed and mirrored exactly as
     * [draw] places them but without screen shake (the GPU pass shifts the whole layer per
     * frame). Null when the look has no titles.
     */
    fun titleLayer(width: Int, height: Int, s: Settings): Bitmap? {
        if (s.s("title").isEmpty() && s.s("subtitle").isEmpty()) return null
        h = 1080f * height / width
        val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(image)
        c.scale(width / 1080f, width / 1080f)
        c.clipRect(0f, 0f, 1080f, h)
        if (s.b("mirror")) {
            c.translate(1080f, 0f)
            c.scale(-1f, 1f)
        }
        drawText(c, s)
        return image
    }

    /**
     * Draws the background media as the bottom layer, inside the single render pass, so
     * dimming, beat reactions, grain, glow, vignette and fades all apply to it.
     */
    private fun drawBackground(c: Canvas, img: Bitmap, s: Settings, bass: Float, beat: Float) {
        val pulse = s.b("backgroundPulse")
        val fit = s.s("backgroundFit")
        val alpha = BackgroundMath.visibleAlpha(s.f("backgroundDim"), beat, pulse)
        val zoom = if (pulse) BackgroundMath.pulseZoom(bass) else 1f
        if (fit == BackgroundMath.FIT) {
            // Cheap blur for the empty edges: shrink to 48 px, then stretch with filtering.
            blurRect.set(0f, 0f, blur.width.toFloat(), blur.height.toFloat())
            p.reset()
            p.isFilterBitmap = true
            blurCanvas.drawBitmap(img, null, blurRect, p)
            BackgroundMath.place(1, 1, 1080f, h, BackgroundMath.FILL, zoom).let {
                bgRect.set(it[0], it[1], it[2], it[3])
            }
            ink(Color.WHITE, alpha * .7f, fill = true)
            c.drawBitmap(blur, null, bgRect, p)
        }
        BackgroundMath.place(img.width, img.height, 1080f, h, fit, zoom).let {
            bgRect.set(it[0], it[1], it[2], it[3])
        }
        ink(Color.WHITE, alpha, fill = true)
        c.drawBitmap(img, null, bgRect, p)
    }

    private fun symbolPath(type: String) {
        path.reset()
        when (type) {
            "Drippy crown" -> {
                path.moveTo(-.49f, -.34f)
                path.lineTo(-.246f, -.06f)
                path.lineTo(0f, -.515f)
                path.lineTo(.246f, -.06f)
                path.lineTo(.49f, -.34f)
                path.lineTo(.366f, .2f)
                path.quadTo(0f, .01f, -.366f, .2f)
                path.close()
            }
            "Lightning" -> {
                path.moveTo(.08f, -.55f)
                path.lineTo(-.36f, .02f)
                path.lineTo(-.05f, .02f)
                path.lineTo(-.15f, .5f)
                path.lineTo(.37f, -.15f)
                path.lineTo(.06f, -.15f)
                path.close()
            }
            "Star" -> {
                for (i in 0..9) {
                    val a = -PI.toFloat() / 2 + i * PI.toFloat() / 5
                    val r = if (i % 2 == 0) .5f else .21f
                    if (i == 0) path.moveTo(cos(a) * r, sin(a) * r)
                    else path.lineTo(cos(a) * r, sin(a) * r)
                }
                path.close()
            }
            "Heart" -> {
                path.moveTo(0f, .44f)
                path.cubicTo(-.8f, -.05f, -.37f, -.65f, 0f, -.27f)
                path.cubicTo(.37f, -.65f, .8f, -.05f, 0f, .44f)
                path.close()
            }
            "Diamond" -> {
                path.moveTo(0f, -.52f)
                path.lineTo(.38f, 0f)
                path.lineTo(0f, .52f)
                path.lineTo(-.38f, 0f)
                path.close()
            }
            "Butterfly" -> {
                path.moveTo(0f, 0f)
                path.cubicTo(-.55f, -.75f, -.7f, .1f, -.17f, .14f)
                path.cubicTo(-.55f, .64f, -.02f, .58f, 0f, 0f)
                path.cubicTo(.02f, .58f, .55f, .64f, .17f, .14f)
                path.cubicTo(.7f, .1f, .55f, -.75f, 0f, 0f)
            }
            "Cross" -> {
                path.moveTo(-.1f, -.5f)
                path.lineTo(.1f, -.5f)
                path.lineTo(.1f, -.16f)
                path.lineTo(.4f, -.16f)
                path.lineTo(.4f, .02f)
                path.lineTo(.1f, .02f)
                path.lineTo(.1f, .5f)
                path.lineTo(-.1f, .5f)
                path.lineTo(-.1f, .02f)
                path.lineTo(-.4f, .02f)
                path.lineTo(-.4f, -.16f)
                path.lineTo(-.1f, -.16f)
                path.close()
            }
            else -> path.addCircle(0f, 0f, .42f, Path.Direction.CW)
        }
    }

    private fun stamp(
        c: Canvas,
        s: Settings,
        t: Float,
        size: Float,
        cx: Float,
        cy: Float,
        angle: Float,
        alpha: Float,
        /**
         * When not 0, draws a flat copy in this color (snare color split, rainbow edge)
         * without glow.
         */
        ghost: Int = 0,
        /** Whether the ripple on hits bends this copy (the main symbol and its ghosts). */
        ripple: Boolean = false,
    ) {
        val type = s.s("symbol")
        if (type == "None") return
        val inkColor = if (ghost != 0) ghost else s.color("symbolColor")
        c.save()
        c.translate(cx, cy)
        c.rotate((angle + .055f * sin(t * .69f) + .026f * sin(t * 1.3f)) * 180 / PI.toFloat())
        c.scale(size * (1 - .08f * sin(t * .43f)), size)
        val img =
            if (type == "Drippy crown") crown else if (type == "Custom artwork") artwork else null
        if (img != null) {
            val side = if (type == "Drippy crown") 1500 / 1100f else 1.1f
            val ratio = img.height.toFloat() / img.width
            val rect = stampRect
            rect.set(-side / 2, -side * ratio / 2, side / 2, side * ratio / 2)
            ink(inkColor, alpha, fill = true)
            if (ghost != 0) {
                p.colorFilter = if (ghost == splitRed) splitRedFilter else splitCyanFilter
            } else if (type == "Drippy crown") {
                val color = s.color("symbolColor")
                if (crownInk != color) {
                    crownInk = color
                    // Preserve the original distressed ink instead of flattening its texture.
                    crownFilter =
                        ColorMatrixColorFilter(
                            floatArrayOf(
                                Color.red(color) / 245f,
                                0f,
                                0f,
                                0f,
                                0f,
                                0f,
                                Color.green(color) / 245f,
                                0f,
                                0f,
                                0f,
                                0f,
                                0f,
                                Color.blue(color) / 245f,
                                0f,
                                0f,
                                0f,
                                0f,
                                0f,
                                1f,
                                0f,
                            )
                        )
                }
                p.colorFilter = crownFilter
            } else if (s.b("tintArtwork"))
                p.colorFilter =
                    PorterDuffColorFilter(s.color("symbolColor"), PorterDuff.Mode.SRC_IN)
            if (ghost == 0 && s.b("glow")) {
                p.alpha = (alpha * 65).toInt().coerceIn(0, 255)
                c.save()
                c.scale(1.025f, 1.025f)
                symbolBitmap(c, img, rect, ripple)
                c.restore()
                p.alpha = (alpha * 255).toInt().coerceIn(0, 255)
            }
            symbolBitmap(c, img, rect, ripple)
            p.colorFilter = null
        } else if (type == "Equalizer") {
            for (i in 0..4) {
                val height = .2f + .4f * abs(sin(t * 3 + i))
                ink(inkColor, alpha, fill = true)
                c.drawRoundRect(
                    -.4f + i * .17f,
                    -height / 2,
                    -.30f + i * .17f,
                    height / 2,
                    .025f,
                    .025f,
                    p,
                )
            }
        } else {
            symbolPath(type)
            ink(inkColor, alpha, .025f)
            c.drawPath(path, p)
        }
        c.restore()
    }

    /**
     * Draws the symbol bitmap into [rect] (local coordinates centered on the symbol). While a
     * hit ripples ([ripple] and [hitInfo]), it is drawn as a [MESH] x [MESH] grid whose points
     * are pushed along the radius by [BeatFx.rippleShift], so a wave rolls out through the
     * picture. Reuses [meshVerts]; no allocation.
     */
    private fun symbolBitmap(c: Canvas, img: Bitmap, rect: RectF, ripple: Boolean) {
        val age = hitInfo[0]
        if (!ripple || rippleAmount <= 0f || !(age >= 0f)) {
            c.drawBitmap(img, null, rect, p)
            return
        }
        val strength = hitInfo[1]
        // Distances in symbol heights, so wide custom artwork keeps the same wave.
        val unit = rect.height()
        var k = 0
        for (iy in 0..MESH) {
            val y = rect.top + rect.height() * iy / MESH
            for (ix in 0..MESH) {
                val x = rect.left + rect.width() * ix / MESH
                val r = sqrt(x * x + y * y)
                var px = x
                var py = y
                if (r > 1e-4f) {
                    val shift = BeatFx.rippleShift(r / unit, age, strength, rippleAmount) * unit
                    px += x / r * shift
                    py += y / r * shift
                }
                meshVerts[k++] = px
                meshVerts[k++] = py
            }
        }
        c.drawBitmapMesh(img, MESH, MESH, meshVerts, 0, null, 0, p)
    }

    private fun symbolOutline(
        c: Canvas,
        s: Settings,
        t: Float,
        size: Float,
        x: Float,
        y: Float,
        angle: Float,
        width: Float,
        alpha: Float,
    ) {
        if (s.s("symbol") == "None") return
        if (s.s("symbol") == "Custom artwork") {
            stamp(c, s, t, size, x, y, angle, alpha * .22f)
            return
        }
        c.save()
        c.translate(x, y)
        c.rotate((angle + .055f * sin(t * .69f) + .026f * sin(t * 1.3f)) * 180 / PI.toFloat())
        c.scale(size * (1 - .08f * sin(t * .43f)), size)
        symbolPath(s.s("symbol"))
        ink(s.color("symbolColor"), alpha * s.f("opacity"), width / size)
        c.drawPath(path, p)
        c.restore()
    }

    private fun filaments(
        c: Canvas,
        t: Float,
        a: Analysis,
        s: Settings,
        flow: Float,
        energy: Float,
        kick: Float,
        mode: Int,
        pal: IntArray,
        detail: Float,
    ) {
        val count = s.i("filaments")
        val steps = (160 * detail).toInt()
        for (j in 0 until count) {
            val base = -260 + j * (2400f / max(1, count)) + (flow * 60) % 145
            val bend = sin(flow * .37f + j * .31f) * 210
            path.reset()
            for (i in 0..steps) {
                val x = -100 + i / steps.toFloat() * 1280
                val v = a.value(t, 8 + (i * 79 / steps))
                val wave = a.value(t, 88 + (i * 255 / steps))
                var y = base + sin(x * .006f + flow * .9f + j * .23f) * (72 + energy * 115) + bend
                y += wave * (75 + 90 * energy) + v * sin(x * .018f - j * .17f) * (35 + kick * 75)
                val xx = x + if (mode == 1 || mode == 3) sin(y * .004f + flow) * 65 else 0f
                if (i == 0) path.moveTo(xx, yy(y)) else path.lineTo(xx, yy(y))
            }
            ink(
                if (j % 3 == 0) pal[2] else pal[1],
                .16f + .18f * energy,
                if (j % 4 == 0) 2.3f else 1.15f,
            )
            c.drawPath(path, p)
        }
    }

    private fun rings(
        c: Canvas,
        t: Float,
        a: Analysis,
        s: Settings,
        flow: Float,
        cx: Float,
        cy: Float,
        energy: Float,
        kick: Float,
        mode: Int,
        pal: IntArray,
        detail: Float,
    ) {
        val count = s.i("rings")
        val steps = (190 * detail).toInt()
        for (j in 0 until count) {
            val z = (j.toFloat() / count + flow * .058f) % 1
            val radius = 90 + z * z * 1610
            val angle = .28f * sin(flow * .3f) + .3f * mode
            path.reset()
            for (i in 0..steps) {
                val th = i.toFloat() / steps * tau
                val spec = a.value(t, 8 + i * 79 / steps)
                val dist = 1 + .11f * sin(th * 3 + flow * .6f + j * .17f) + .13f * spec
                val x = cos(th + flow * .2f) * radius * dist
                val y = sin(th + flow * .2f) * radius * dist * (1.17f + .18f * sin(flow * .23f))
                val xx = (x * cos(angle) - y * sin(angle)) * (1 + kick * .1f) + cx
                val yyy = (x * sin(angle) + y * cos(angle)) * (1 + kick * .1f) + cy
                if (i == 0) path.moveTo(xx, yyy) else path.lineTo(xx, yyy)
            }
            ink(
                if (j % 3 == 0) pal[2] else pal[1],
                (.12f + .31f * (1 - z)) * (.55f + energy * .6f),
                1.1f + z * 1.8f,
            )
            c.drawPath(path, p)
        }
    }

    private fun grid(c: Canvas, flow: Float, pal: IntArray, e: Float) {
        for (j in -2..22) {
            val x = j * 80f + (flow * 18) % 80
            line(c, x, 0f, x, h, pal[2], 1f, .12f + e * .1f)
        }
        for (j in -2..30) {
            val y = j * 80f + (flow * 24) % 80
            line(c, 0f, y, 1080f, y, pal[2], 1f, .12f + e * .1f)
        }
    }

    private fun bars(c: Canvas, t: Float, a: Analysis, s: Settings, pal: IntArray, e: Float) {
        for (i in 0..47) {
            val v = a.value(t, 8 + i * 79 / 47)
            val x = i * 22.5f
            val bh = 40 + v * h * .4f
            rect(c, x, h - bh, 14f, bh, pal[1 + i % 3], .25f + e * .35f)
            rect(c, x, 0f, 14f, bh * .6f, pal[1 + i % 3], .15f + e * .25f)
        }
    }

    private fun bloom(
        c: Canvas,
        t: Float,
        a: Analysis,
        s: Settings,
        flow: Float,
        cx: Float,
        cy: Float,
        pal: IntArray,
        e: Float,
    ) {
        for (i in 0..11) {
            c.save()
            c.translate(cx, cy)
            c.rotate(i * 30f + flow * 5)
            ink(pal[1 + i % 3], .12f + e * .12f, 2f)
            c.drawOval(RectF(-90f, -620f - e * 250, 90f, 60f), p)
            c.restore()
        }
    }

    private fun bursts(
        c: Canvas,
        t: Float,
        a: Analysis,
        s: Settings,
        e: Float,
        pal: IntArray,
        detail: Float,
    ) {
        val life = 1.15f * s.f("particleLife").coerceAtLeast(.2f)
        var k = a.onsetStart(t - life)
        val count = (24 * s.f("particles") * detail).toInt().coerceIn(0, 80)
        while (k < a.onsets.size && a.onsets[k].time <= t) {
            val on = a.onsets[k]
            val age = t - on.time
            if (on.strength > .3f) {
                val rng = Random((s.i("seed").toLong() * 31 + k * 1831))
                val ox = 80 + rng.nextFloat() * 920
                val oy = yy(110 + rng.nextFloat() * 1700)
                val opacity = (1 - age / life).coerceAtLeast(0f).pow(1.6f) * on.strength * .86f
                repeat(count) { j ->
                    val angle = rng.nextFloat() * tau
                    val speed = .45f + rng.nextFloat() * 1.2f
                    val dist = (40 + age * (380 + e * 380)) * speed
                    val x = ox + cos(angle) * dist
                    val y = oy + sin(angle) * dist
                    val len =
                        (8 + rng.nextFloat() * 26) *
                            (1 - age / life * .55f) *
                            (1 + e) *
                            s.f("particleSize")
                    if (j % 4 != 0)
                        line(
                            c,
                            x,
                            y,
                            x - cos(angle) * len,
                            y - sin(angle) * len,
                            pal[1 + j % 3],
                            (1.3f + j % 3 * .7f) * s.f("particleSize"),
                            opacity,
                        )
                    else
                        circle(
                            c,
                            x,
                            y,
                            (2.4f + (1 - age / life) * 2.4f) * s.f("particleSize"),
                            white,
                            a = opacity * .9f,
                            fill = true,
                        )
                }
            }
            k++
        }
    }

    private data class Ribbon(val x: Float, val y: Float, val angle: Float, val spacing: Float)

    private fun ribbon(u: Float, flow: Float, r: Int): Ribbon {
        val perspective = 1 / (1.04f + .24f * cos(u * 4.2f + flow * .16f + r))
        val x = (u - .5f) * 1870
        val y = sin(u * 5.6f + flow * .48f + r * 1.3f) * (155 + 30 * r)
        val angle = floatArrayOf(-.43f, .42f, -.21f)[r] + .32f * sin(flow * .19f + r)
        val xx = (x * cos(angle) - y * sin(angle)) * perspective + 540 + sin(flow * .29f + r) * 90
        val yyy =
            (x * sin(angle) + y * cos(angle)) * perspective +
                floatArrayOf(0f, 650f, 1260f)[r] +
                180 +
                cos(flow * .27f + r) * 230
        return Ribbon(
            xx,
            yy(yyy),
            angle + .18f * sin(u * 5 + flow * .6f + r),
            (23 + 4 * r) * perspective * (1 + .12f * sin(u * 4 + flow * .3f)),
        )
    }

    private fun diatonic(midi: Int) =
        midi / 12 * 7 + intArrayOf(0, 0, 1, 1, 2, 3, 3, 4, 4, 5, 5, 6)[((midi % 12) + 12) % 12]

    private fun note(
        c: Canvas,
        r: Ribbon,
        midi: Int,
        duration: Float,
        color: Int,
        alpha: Float,
        pulse: Float,
        size: Float,
        ledger: Boolean = true,
    ) {
        val ss = r.spacing * size
        val step = diatonic(midi) - diatonic(50)
        c.save()
        c.translate(r.x, r.y)
        c.rotate(r.angle * 180 / PI.toFloat())
        if (ledger) {
            if (step > 4) {
                for (v in 6..step step 2) line(
                    c,
                    -ss * .65f,
                    -v * ss * .5f,
                    ss * .65f,
                    -v * ss * .5f,
                    color,
                    1.5f,
                    alpha * .85f,
                )
            } else if (step < -4) {
                for (v in -6 downTo step step 2) line(
                    c,
                    -ss * .65f,
                    -v * ss * .5f,
                    ss * .65f,
                    -v * ss * .5f,
                    color,
                    1.5f,
                    alpha * .85f,
                )
            }
        }
        c.translate(0f, -step * ss * .5f)
        if (pulse > .1f) {
            ink(color, pulse * .28f, 2f)
            c.drawOval(RectF(-ss * 1.2f, -ss * .8f, ss * 1.2f, ss * .8f), p)
        }
        c.save()
        c.rotate(-13f)
        ink(color, alpha, max(2f, ss * .13f), duration <= .64f)
        c.drawOval(RectF(-ss * .43f, -ss * .29f, ss * .43f, ss * .29f), p)
        c.restore()
        val direction = if (step >= 0) 1 else -1
        val stemx = if (direction == 1) -ss * .36f else ss * .36f
        val end = direction * ss * 2.95f
        line(c, stemx, 0f, stemx, end, color, max(1.5f, ss * .085f), alpha)
        if (duration < .34f) {
            repeat(if (duration < .18f) 2 else 1) { j ->
                val y = end - direction * j * ss * .56f
                path.reset()
                path.moveTo(stemx, y)
                path.cubicTo(
                    stemx + ss * .96f,
                    y + direction * ss * .28f,
                    stemx + ss * .96f,
                    y + direction * ss * .95f,
                    stemx + ss * .42f,
                    y + direction * ss * 1.32f,
                )
                ink(color, alpha, max(2f, ss * .17f))
                c.drawPath(path, p)
            }
        }
        if (midi % 12 in intArrayOf(1, 3, 6, 8, 10)) {
            val ax = -ss * 1.15f
            for (dx in floatArrayOf(-.15f, .15f)) line(
                c,
                ax + dx * ss,
                -ss * .7f,
                ax + dx * ss,
                ss * .65f,
                color,
                max(1.4f, ss * .06f),
                alpha,
            )
            for (dy in floatArrayOf(-.23f, .23f)) line(
                c,
                ax - ss * .37f,
                dy * ss + ss * .09f,
                ax + ss * .37f,
                dy * ss - ss * .09f,
                color,
                max(2f, ss * .11f),
                alpha,
            )
        }
        c.restore()
    }

    private fun clef(c: Canvas, r: Ribbon, col: Int, alpha: Float) {
        val ss = r.spacing
        c.save()
        c.translate(r.x, r.y)
        c.rotate(r.angle * 180 / PI.toFloat())
        circle(c, -ss * .1f, -ss, ss * .19f, col, a = alpha, fill = true)
        path.reset()
        path.moveTo(-ss * .1f, -ss)
        path.cubicTo(ss * .15f, -ss * 1.8f, ss * 1.25f, -ss * 1.5f, ss * 1.1f, -ss * .55f)
        path.cubicTo(ss * .95f, ss * .3f, ss * .35f, ss * .85f, -ss * .23f, ss * 1.1f)
        ink(col, alpha, ss * .14f)
        c.drawPath(path, p)
        for (dy in floatArrayOf(-1.5f, -.5f)) circle(
            c,
            ss * 1.5f,
            dy * ss,
            ss * .14f,
            col,
            a = alpha,
            fill = true,
        )
        c.restore()
    }

    private fun score(
        c: Canvas,
        t: Float,
        a: Analysis,
        s: Settings,
        flow: Float,
        pal: IntArray,
        r: Int,
        detail: Float,
    ) {
        val color = intArrayOf(white, pal[2], pal[3])[r]
        val alpha = floatArrayOf(.52f, .69f, .84f)[r]
        val speed = floatArrayOf(.145f, .17f, .19f)[r] * s.f("noteSpeed").coerceAtLeast(.2f)
        val musicTime = t + floatArrayOf(-.7f, .35f, 0f)[r]
        val steps = (180 * detail).toInt()
        for (row in -2..2) {
            path.reset()
            for (i in 0..steps) {
                val rr = ribbon(-.3f + i / steps.toFloat() * 1.6f, flow, r)
                val x = rr.x - sin(rr.angle) * row * rr.spacing
                val y = rr.y + cos(rr.angle) * row * rr.spacing
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            ink(color, alpha * .71f, if (r == 0) 1.2f else 1.65f)
            c.drawPath(path, p)
        }
        val bar = 60f / (if (s.f("tempoOverride") >= 30) s.f("tempoOverride") else a.bpm) * 4
        val lo = floor((musicTime - 6) / bar).toInt()
        val hi = ceil((musicTime + 6) / bar).toInt()
        for (k in lo..hi) {
            val u = .5f + (k * bar - musicTime) * speed
            if (u in -.25f..1.25f) {
                val rr = ribbon(u, flow, r)
                line(
                    c,
                    rr.x + sin(rr.angle) * rr.spacing * 2,
                    rr.y - cos(rr.angle) * rr.spacing * 2,
                    rr.x - sin(rr.angle) * rr.spacing * 2,
                    rr.y + cos(rr.angle) * rr.spacing * 2,
                    color,
                    1.6f,
                    alpha * .8f,
                )
            }
        }
        val u = ((.11f - flow * .018f + r * .23f) % 1.25f + 1.25f) % 1.25f - .08f
        clef(c, ribbon(u, flow, r), color, alpha)
        var k = a.noteStart(musicTime - 6)
        while (k < a.notes.size && a.notes[k].time < musicTime + 6) {
            val n = a.notes[k]
            val uu = .5f + (n.time - musicTime) * speed
            if (uu in -.25f..1.25f)
                note(
                    c,
                    ribbon(uu, flow, r),
                    n.midi,
                    n.duration,
                    color,
                    alpha,
                    exp(-abs(t - n.time) / .12f),
                    s.f("noteSize"),
                )
            k++
        }
    }

    private fun detached(c: Canvas, t: Float, a: Analysis, s: Settings, pal: IntArray) {
        var k = a.noteStart(t - 1.6f)
        while (k < a.notes.size && a.notes[k].time <= t) {
            if (k % 3 == 0) {
                val n = a.notes[k]
                val age = t - n.time
                val angle = k * 2.39996f
                val x = 540 + cos(angle) * (120 + age * (260 + n.velocity * 260))
                val y = yy(960 + sin(angle) * (190 + age * (430 + n.velocity * 250)))
                note(
                    c,
                    Ribbon(x, y, angle + age * 1.4f, 17 + age * 10),
                    n.midi,
                    n.duration,
                    pal[1 + k % 3],
                    (1 - age / 1.6f) * .66f,
                    0f,
                    s.f("noteSize"),
                    false,
                )
            }
            k++
        }
    }

    private fun drawText(c: Canvas, s: Settings) {
        if (s.s("title").isEmpty() && s.s("subtitle").isEmpty()) return
        val y =
            when (s.s("textPosition")) {
                "Top" -> yy(160f)
                "Center" -> h * .5f
                else -> h - yy(160f)
            }
        ink(s.color("textColor"), fill = true)
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        p.textSize = 55 * s.f("textSize")
        c.drawText(s.s("title").take(48), 540f, y, p)
        p.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        p.textSize = 25 * s.f("textSize")
        c.drawText(s.s("subtitle").take(80), 540f, y + 50 * s.f("textSize"), p)
    }

    private companion object {
        /** Cells per side of the ripple mesh: 17 x 17 points, enough for a smooth wave. */
        const val MESH = 16
    }
}
