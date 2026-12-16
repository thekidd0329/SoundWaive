package com.parker.crownpulse

import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.roundToInt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RetroScrollerTest {
    private val bpm = 128f
    private val period = 60f / bpm

    /**
     * A 24 s song at 128 BPM: a quiet verse, then a loud part from 12 s (a drop), a kick on every
     * beat, a snare on 2 and 4, hats on the off-beats and a bass note every 2 s.
     */
    private fun song(loudAt: Float = 12f): Analysis {
        val fps = 43.066f
        val duration = 24f
        val frames = (duration * fps).toInt()
        val stride = 8 + 80 + 256
        val data = FloatArray(frames * stride)
        for (f in 0 until frames) {
            val t = f / fps
            val loud = t >= loudAt
            val sinceBeat = t % period
            val sinceOff = (t + period / 2) % period
            val kick = exp(-sinceBeat * 9f)
            val hat = exp(-sinceOff * 14f) * (if (loud) 1f else .5f)
            val o = f * stride
            data[o] = (if (loud) .55f else .2f) + .4f * kick
            data[o + 1] = if (loud) .6f else .3f
            data[o + 2] = .3f + .5f * hat
            data[o + 3] = if (loud) .85f else .3f
            data[o + 4] = if (loud) .8f else .3f
            data[o + 5] = kick * (if (loud) 1f else .7f)
            data[o + 6] = if ((t / period).toInt() % 2 == 1) exp(-sinceBeat * 10f) else 0f
            data[o + 7] = hat
            for (b in 0 until 80) data[o + 8 + b] = (data[o] * (1f - b / 80f)).coerceIn(0f, 1f)
        }
        val beats =
            List((duration / period).toInt()) {
                Beat(it * period, if (it % 4 == 0) 1f else .6f, it % 4 == 0)
            }
        val onsets = ArrayList<Onset>()
        for (b in beats) {
            onsets.add(Onset(b.time, .8f))
            onsets.add(Onset(b.time + period * .5f, if (b.time >= loudAt) .7f else .4f))
        }
        val notes = List(12) { Note(it * 2f, 36 + (it * 5) % 12, 1.5f, .8f) }
        return Analysis(duration, fps, bpm, frames, 80, 256, data, notes, onsets, beats)
    }

    private fun scroller(a: Analysis) =
        RetroScroller().apply {
            seed = 8139
            tempo = a.bpm
            sceneBars = 4
            end = a.duration
        }

    /** One frame with this moment's levels, the way VisualRenderer feeds them (gains at 1). */
    private fun frame(r: RetroScroller, a: Analysis, t: Float, frameHeight: Float) {
        r.bass = a.value(t, 0)
        r.high = a.value(t, 2)
        r.kick = a.value(t, 5)
        r.snare = a.value(t, 6)
        r.hat = a.value(t, 7)
        r.render(a, t, frameHeight)
    }

    @Test
    fun aMomentAlwaysDrawsTheSameFrame() {
        val a = song()
        val r = scroller(a)
        frame(r, a, 13.37f, 1920f)
        val first = r.pixels.copyOf()
        frame(r, a, 3f, 1920f)
        frame(r, a, 20f, 1080f)
        frame(r, a, 13.37f, 1920f)
        assertArrayEquals(first, r.pixels)
        val fresh = scroller(a)
        frame(fresh, a, 13.37f, 1920f)
        assertArrayEquals(first, fresh.pixels)
    }

    @Test
    fun theWorldAlwaysScrollsForward() {
        val a = song()
        val r = scroller(a)
        frame(r, a, 0f, 1920f)
        var last = r.scrollAt(a, 0f)
        var t = 1f / 30
        while (t < a.duration - .1f) {
            val x = r.scrollAt(a, t)
            assertTrue("scroll stalled at $t", x > last)
            last = x
            t += 1f / 30
        }
    }

    @Test
    fun everyFrameShapeIsFilled() {
        val a = song()
        val r = scroller(a)
        for (h in floatArrayOf(1920f, 1350f, 1080f, 608f)) {
            frame(r, a, 9.5f, h)
            assertEquals(RetroScroller.W, r.width)
            assertEquals(ceil(h / RetroScroller.PIXEL).toInt(), r.height)
            assertTrue(r.pixels.all { it ushr 24 == 0xFF })
        }
        r.clearSky = true
        frame(r, a, 9.5f, 1920f)
        assertTrue(r.pixels.any { it == 0 })
    }

    @Test
    fun theBossEarnsItsPlaceAndDiesOnTheDrop() {
        val a = song()
        val r = scroller(a)
        frame(r, a, 1f, 1920f)
        assertEquals(2, r.bossKind)
        assertTrue("boss dies at the loud part, not " + r.bossDeath, r.bossDeath in 11f..14f)
        assertTrue(r.bossHp(r.bossStart + 1.5f) > r.bossHp(r.bossDeath - 1f))
        assertTrue(r.bossHp(r.bossDeath - .5f) > 0f)
        assertEquals(0f, r.bossHp(r.bossDeath), 0f)
        val flat = song(loudAt = 99f)
        val calm = scroller(flat)
        frame(calm, flat, 1f, 1920f)
        assertEquals(0, calm.bossKind)
    }

    @Test
    fun eachLevelDrawsItsOwnWorld() {
        val a = song()
        val one = scroller(a).apply { spec = LevelSpec(RetroCity.NEON_VIOLET, RetroBoss.THRUSTER_SKULL, RetroRule.SNARE_SWARM, 3) }
        val two = scroller(a).apply { spec = LevelSpec(RetroCity.AMBER_SMOG, RetroBoss.SHIELD_EYE, RetroRule.LOW_GRAVITY, 3) }
        frame(one, a, 9f, 1080f)
        frame(two, a, 9f, 1080f)
        assertTrue(!one.pixels.contentEquals(two.pixels))
        frame(one, a, 9f, 1080f)
        val again = one.pixels.copyOf()
        frame(one, a, 9f, 1080f)
        assertArrayEquals(again, one.pixels)
    }

    /**
     * Writes sample frames to build/reports/side-scroller (uploaded with the CI reports). The
     * crown is pasted into its HUD slot from the app asset to approximate the symbol layer that
     * VisualRenderer draws on device; beat bounce and the full-frame layers are not included.
     */
    @Test
    fun writesSampleFrames() {
        System.setProperty("java.awt.headless", "true")
        val a = song()
        val r = scroller(a)
        val out = File("build/reports/side-scroller").apply { mkdirs() }
        val drop = a.dropTimes.firstOrNull() ?: 12f
        val asset = File("src/main/assets/crown.png")
        val crown = if (asset.exists()) ImageIO.read(asset) else null
        val shots = listOf("verse" to 3.1f, "boss" to drop - 1f, "drop" to drop + .3f, "later" to 18.4f)
        for ((name, t) in shots) {
            frame(r, a, t, 1920f)
            ImageIO.write(image(r, 1920f, crown, 1080), "png", File(out, "scroller-9x16-$name.png"))
        }
        frame(r, a, drop - 1f, 608f)
        ImageIO.write(image(r, 608f, crown, 1080), "png", File(out, "scroller-16x9-boss.png"))
        val sequence = File(out, "sequence").apply { mkdirs() }
        for (i in 0 until 60) {
            frame(r, a, drop - 2f + i / 15f, 1920f)
            val name = "frame-" + i.toString().padStart(3, '0') + ".png"
            ImageIO.write(image(r, 1920f, crown, 540), "png", File(sequence, name))
        }
        assertTrue(File(out, "scroller-9x16-drop.png").length() > 0)
    }

    private fun image(r: RetroScroller, frameHeight: Float, crown: BufferedImage?, width: Int): BufferedImage {
        val small = BufferedImage(r.width, r.height, BufferedImage.TYPE_INT_ARGB)
        small.setRGB(0, 0, r.width, r.height, r.pixels, 0, r.width)
        val k = width / 1080f
        val big = BufferedImage(width, (frameHeight * k).roundToInt(), BufferedImage.TYPE_INT_ARGB)
        val g = big.createGraphics()
        g.setRenderingHint(
            RenderingHints.KEY_INTERPOLATION,
            RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR,
        )
        val scale = RetroScroller.PIXEL * k
        g.drawImage(small, 0, 0, (r.width * scale).roundToInt(), (r.height * scale).roundToInt(), null)
        if (crown != null) {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            val side = RetroScroller.CROWN_SIZE * 1500f / 1100f * k
            val cx = 540f * k
            val cy = RetroScroller.crownY(frameHeight) * k
            g.drawImage(
                crown,
                (cx - side / 2).roundToInt(),
                (cy - side / 2).roundToInt(),
                side.roundToInt(),
                side.roundToInt(),
                null,
            )
        }
        g.dispose()
        return big
    }
}
