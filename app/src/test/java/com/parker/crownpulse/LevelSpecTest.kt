package com.parker.crownpulse

import java.io.File
import kotlin.math.exp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LevelSpecTest {
    private fun song(bpm: Float, seconds: Float): Analysis {
        val fps = 43.066f
        val period = 60f / bpm
        val frames = (seconds * fps).toInt()
        val stride = 8 + 80 + 256
        val data = FloatArray(frames * stride)
        for (f in 0 until frames) {
            val t = f / fps
            val o = f * stride
            val kick = exp(-(t % period) * 9f)
            data[o] = .3f + .4f * kick
            data[o + 3] = .5f
            data[o + 4] = .5f
            data[o + 5] = kick
        }
        val beats = List((seconds / period).toInt()) { Beat(it * period, .7f, it % 4 == 0) }
        return Analysis(seconds, fps, bpm, frames, 80, 256, data, emptyList(), emptyList(), beats)
    }

    @Test
    fun aTrackAlwaysGetsTheSameLevel() {
        val a = song(128f, 20f)
        assertEquals(LevelSpec.derive(a, 8139), LevelSpec.derive(a, 8139))
        val many = (0 until 40).map { LevelSpec.derive(song(90f + it, 20f), 8139) }
        assertTrue(many.map { it.city }.toSet().size > 2)
        assertTrue(many.map { it.boss }.toSet().size > 1)
    }

    @Test
    fun picksOverrideAuto() {
        val a = song(128f, 20f)
        val auto = LevelSpec.derive(a, 7)
        assertEquals(auto, LevelSpec.resolve(a, 7, LevelSpec.AUTO, LevelSpec.AUTO, LevelSpec.AUTO))
        val picked = LevelSpec.resolve(a, 7, "Cyan Grid", "Hive mother", "Bass ladder")
        assertEquals(RetroCity.CYAN_GRID, picked.city)
        assertEquals(RetroBoss.HIVE_MOTHER, picked.boss)
        assertEquals(RetroRule.BASS_LADDER, picked.rule)
        assertEquals(auto.variant, picked.variant)
    }

    @Test
    fun theRuleFitsTheTrack() {
        // No drop, no notes, a steady 128 BPM: the fast-song rule, never mirror or ladder.
        assertEquals(listOf(RetroRule.CHASING_WALL), LevelSpec.fittingRules(song(128f, 20f)))
        assertTrue(RetroRule.LOW_GRAVITY in LevelSpec.fittingRules(song(92f, 20f)))
    }

    private val library = RetroLibrary.parse(File("src/main/assets/retro/library.json").readText())

    private fun words(vararg w: Pair<Float, String>) = w.toList()

    @Test
    fun theLibraryAssetCoversEveryEvent() {
        for (e in RetroEvent.entries) assertTrue("no words for " + e.key, e in library.entries.values)
        assertEquals(RetroEvent.FLAME, library.entries["fire"])
        assertEquals(RetroEvent.COIN_RAIN, library.entries["cash"])
        assertEquals(RetroEvent.LIGHTS_OUT, library.entries["lights out"])
    }

    @Test
    fun wordsFireOnTheirTimestamp() {
        val c = library.cues(words(1f to "Burning", 2.5f to "the", 3.1f to "KING'S", 5f to "money!", 7f to "running"))
        assertEquals(listOf(1f, 3.1f, 5f, 7f), c.times.toList())
        assertEquals(
            listOf(RetroEvent.FLAME, RetroEvent.CROWN, RetroEvent.COIN_RAIN, RetroEvent.SPEED).map { it.ordinal },
            c.events.toList(),
        )
    }

    @Test
    fun phrasesWinAndRepeatsCoolDown() {
        val c = library.cues(words(1f to "lights", 1.3f to "out", 2f to "fire", 2.2f to "fire", 3f to "fire", 4.5f to "fire"))
        assertEquals(listOf(1f, 2f, 4.5f), c.times.toList())
        assertEquals(RetroEvent.LIGHTS_OUT.ordinal, c.events[0])
    }

    @Test
    fun noLyricsNoCues() {
        assertEquals(0, library.cues(emptyList()).times.size)
        assertEquals(0, RetroLibrary.parse("{}").cues(words(1f to "fire")).times.size)
        val custom = RetroLibrary.parse("{\"entries\":[{\"event\":\"hearts\",\"words\":[\"Valentine\"]},{\"event\":\"warp\",\"words\":[\"x\"]}]}")
        assertEquals(RetroEvent.HEARTS, custom.entries["valentine"])
        assertEquals(1, custom.entries.size)
    }
}
