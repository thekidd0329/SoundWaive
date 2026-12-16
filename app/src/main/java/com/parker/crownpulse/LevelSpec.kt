package com.parker.crownpulse

import kotlin.math.roundToInt

/**
 * A neon night city for the side-scroller: its 16-color palette and the parameters of its
 * skyline generator. Palette slots are the [RetroScroller] constants SKY_TOP..HAZARD.
 */
enum class RetroCity(
    val label: String,
    colors: IntArray,
    /** Width range of the near towers, in game pixels. */
    val towerMin: Int,
    val towerMax: Int,
    /** Skyline height multiplier. */
    val height: Float,
    /** Share of windows that are lit. */
    val windows: Float,
    /** Chance that a tower has a spire or antenna. */
    val spires: Float,
    /** Chance that a near tower carries a neon sign. */
    val signs: Float,
) {
    NEON_VIOLET(
        "Neon Violet",
        intArrayOf(
            0x0B0620, 0x2A0E4E, 0x7A1E8C, 0xF0E6FF, 0x3A1C66, 0x1E1040, 0x2C1658, 0x170A30,
            0xFF4FD8, 0x4FE6FF, 0xFF2FB0, 0x2FE8FF, 0x4A4E6A, 0x8A90B0, 0x23253A, 0xFFD23F,
        ),
        14, 30, 1f, .45f, .35f, .55f,
    ),
    MAGENTA_RAIN(
        "Magenta Rain",
        intArrayOf(
            0x12031A, 0x480A3E, 0xC0246E, 0xFFE0F0, 0x5A1446, 0x2A0828, 0x3E0C3A, 0x1C0420,
            0xFF6FA8, 0xFFB03F, 0xFF2F7A, 0xFFC94F, 0x52404E, 0x9A8094, 0x281C26, 0x3FF0FF,
        ),
        10, 22, 1.25f, .55f, .55f, .4f,
    ),
    CYAN_GRID(
        "Cyan Grid",
        intArrayOf(
            0x020C18, 0x06304A, 0x0E7A9A, 0xD8FFFF, 0x0C3E5A, 0x041C2E, 0x08304A, 0x02121E,
            0x5FF6FF, 0xFFFFFF, 0x2FE8FF, 0xFF4FD8, 0x3A5466, 0x7AA4BA, 0x16242E, 0xFF5A3C,
        ),
        18, 36, .85f, .65f, .2f, .35f,
    ),
    TOXIC_ACID(
        "Toxic Acid",
        intArrayOf(
            0x040E08, 0x0C3A1E, 0x2FA64A, 0xE8FFE0, 0x16462A, 0x082014, 0x0E301C, 0x04140A,
            0xB6FF4F, 0x4FFFC0, 0x7CFF2F, 0xFF4FA0, 0x40504A, 0x84A090, 0x1A241E, 0xFFE04F,
        ),
        12, 26, 1.1f, .35f, .45f, .65f,
    ),
    AMBER_SMOG(
        "Amber Smog",
        intArrayOf(
            0x140904, 0x4A2208, 0xC0601A, 0xFFF0D8, 0x5A2C10, 0x2A1206, 0x3E1C0A, 0x180A04,
            0xFFB04F, 0xFF6F3F, 0xFF8A1F, 0x3FD0FF, 0x5A4A40, 0xA08A78, 0x2A201A, 0xFF3F3F,
        ),
        16, 34, .95f, .5f, .3f, .45f,
    ),
    ICE_CHROME(
        "Ice Chrome",
        intArrayOf(
            0x050A1C, 0x182C58, 0x6A8ED8, 0xFFFFFF, 0x2A4074, 0x0E1834, 0x182850, 0x080E22,
            0xC8E8FF, 0x8A9CFF, 0x9FD8FF, 0xFF7AD0, 0x5A6488, 0xB4C0E0, 0x262C44, 0xFFE07A,
        ),
        12, 24, 1.4f, .6f, .6f, .3f,
    );

    val palette: IntArray = IntArray(colors.size) { colors[it] or (0xFF shl 24) }
}

/** The level's boss, procedurally assembled by [RetroScroller], each with its own attack. */
enum class RetroBoss(val label: String, val attack: String) {
    THRUSTER_SKULL("Thruster skull", "Spread shot on every bar line"),
    SHIELD_EYE("Shield eye", "Laser sweep across the platform every bar"),
    HIVE_MOTHER("Hive mother", "Drones dive at the hero on every beat"),
}

/** The level's one rule: it changes what happens on screen, not the colors. */
enum class RetroRule(val label: String, val summary: String) {
    LOW_GRAVITY("Low gravity", "Floaty, long jumps on bar lines only"),
    CHASING_WALL("Chasing wall", "A glitch wall closes in through each section and the hero dashes away on its first bar"),
    SNARE_SWARM("Snare swarm", "Drones swarm in and only snare hits clear them"),
    MIRROR_WORLD("Mirror world", "The world flips and the hero runs the other way for 8 bars after the drop"),
    BASS_LADDER("Bass ladder", "Platforms step up with the bass line and the hero climbs them beat by beat"),
}

/**
 * Everything that makes one track's level its own: the city, the boss and one rule. A pure
 * value. [derive] picks it deterministically from the track (its analysis and the look's seed),
 * and each part can be overridden in the look ("levelCity", "levelBoss", "levelRule"; "Auto"
 * keeps the derived one).
 */
data class LevelSpec(
    val city: RetroCity,
    val boss: RetroBoss,
    val rule: RetroRule,
    /** Seeds the skyline and the boss's parts. */
    val variant: Int,
) {
    companion object {
        const val AUTO = "Auto"
        val CITY_CHOICES = listOf(AUTO) + RetroCity.entries.map { it.label }
        val BOSS_CHOICES = listOf(AUTO) + RetroBoss.entries.map { it.label }
        val RULE_CHOICES = listOf(AUTO) + RetroRule.entries.map { it.label }

        /** The level this track gets with every setting on Auto. */
        fun derive(a: Analysis, seed: Int): LevelSpec {
            val key = trackKey(a, seed)
            val city = RetroCity.entries[pick(key, 1, RetroCity.entries.size)]
            val boss = RetroBoss.entries[pick(key, 2, RetroBoss.entries.size)]
            val rules = fittingRules(a)
            val rule = rules[pick(key, 3, rules.size)]
            return LevelSpec(city, boss, rule, pick(key, 4, 1 shl 20))
        }

        /** [derive] with the look's overrides applied (labels from the CHOICES lists). */
        fun resolve(a: Analysis, seed: Int, city: String, boss: String, rule: String): LevelSpec {
            val auto = derive(a, seed)
            return LevelSpec(
                RetroCity.entries.firstOrNull { it.label == city } ?: auto.city,
                RetroBoss.entries.firstOrNull { it.label == boss } ?: auto.boss,
                RetroRule.entries.firstOrNull { it.label == rule } ?: auto.rule,
                auto.variant,
            )
        }

        /**
         * Rules that suit the track: mirror world needs a drop, the snare swarm a busy snare,
         * the bass ladder a moving bass line, low gravity a slower or calmer song, the chasing
         * wall a faster or louder one. All rules are possible when none fits.
         */
        fun fittingRules(a: Analysis): List<RetroRule> {
            val out = ArrayList<RetroRule>()
            val minutes = (a.duration / 60f).coerceAtLeast(.05f)
            var energy = 0f
            var snares = 0
            var was = false
            for (f in 0 until a.frames) {
                energy += a.data[f * a.stride + 3]
                val on = a.data[f * a.stride + 6] > .5f
                if (on && !was) snares++
                was = on
            }
            energy /= a.frames.coerceAtLeast(1)
            if (a.dropTimes.isNotEmpty()) out.add(RetroRule.MIRROR_WORLD)
            if (snares / minutes > 40f) out.add(RetroRule.SNARE_SWARM)
            if (a.notes.size / minutes > 30f) out.add(RetroRule.BASS_LADDER)
            if (a.bpm < 105f || energy < .4f) out.add(RetroRule.LOW_GRAVITY)
            if (a.bpm >= 115f || energy > .5f) out.add(RetroRule.CHASING_WALL)
            return if (out.isEmpty()) RetroRule.entries.toList() else out
        }

        private fun trackKey(a: Analysis, seed: Int): Int {
            var h = seed
            h = h * 31 + (a.bpm * 10f).roundToInt()
            h = h * 31 + (a.duration * 10f).roundToInt()
            h = h * 31 + a.notes.size
            h = h * 31 + a.onsets.size
            return h
        }

        private fun pick(key: Int, salt: Int, size: Int): Int =
            (BeatFx.hash01(key * 0x2545F491 + salt * 0x9E3779B9.toInt()) * size).toInt().coerceIn(0, size - 1)
    }
}
