package com.parker.crownpulse

/** On-screen moments the lyrics can trigger in the side-scroller (see assets/retro/library.json). */
enum class RetroEvent(val key: String, val life: Float) {
    FLAME("flame", 1.4f),
    COIN_RAIN("coin_rain", 2.2f),
    CROWN("crown", 2.6f),
    RAIN("rain", 4f),
    HEARTS("hearts", 1.8f),
    BIG_BLAST("big_blast", .9f),
    SPEED("speed", 2f),
    PIT("pit", 1.2f),
    LIGHTS_OUT("lights_out", 2.6f),
}

/** Lyric cues for one song: sorted times and the [RetroEvent] ordinal each one fires. */
class RetroCues(val times: FloatArray, val events: IntArray) {
    companion object {
        val EMPTY = RetroCues(FloatArray(0), IntArray(0))
    }
}

/**
 * The 8-bit library: keywords and short phrases mapped to [RetroEvent]s, read from a small JSON
 * asset so new entries need no code. Matching is case-insensitive, ignores punctuation, tries
 * two-word phrases first and then simple word endings (s, es, ing, ed). See
 * docs/RETRO-LIBRARY.md.
 */
class RetroLibrary(val entries: Map<String, RetroEvent>) {
    /**
     * Cues for timed lyric [words] (start time in seconds, word as sung). A matched word fires
     * its event at its start time. The same event does not repeat within [COOLDOWN] seconds and
     * two cues are at least [GAP] seconds apart, so a chorus that says "fire" eight times does
     * not bury the screen.
     */
    fun cues(words: List<Pair<Float, String>>): RetroCues {
        if (entries.isEmpty() || words.isEmpty()) return RetroCues.EMPTY
        val sorted = words.sortedBy { it.first }
        val norm = sorted.map { normalize(it.second) }
        val times = ArrayList<Float>()
        val events = ArrayList<Int>()
        val last = FloatArray(RetroEvent.entries.size) { -1e9f }
        var previous = -1e9f
        var i = 0
        while (i < sorted.size) {
            val time = sorted[i].first
            var event: RetroEvent? = null
            var used = 1
            if (i + 1 < sorted.size && norm[i].isNotEmpty() && norm[i + 1].isNotEmpty())
                event = entries[norm[i] + " " + norm[i + 1]]?.also { used = 2 }
            if (event == null) event = lookup(norm[i])
            if (event != null && time - last[event.ordinal] >= COOLDOWN && time - previous >= GAP) {
                times.add(time)
                events.add(event.ordinal)
                last[event.ordinal] = time
                previous = time
            }
            i += used
        }
        return RetroCues(times.toFloatArray(), events.toIntArray())
    }

    private fun lookup(w: String): RetroEvent? {
        if (w.isEmpty()) return null
        entries[w]?.let { return it }
        for (ending in ENDINGS) {
            if (w.length > ending.length + 2 && w.endsWith(ending)) {
                val stem = w.dropLast(ending.length)
                entries[stem]?.let { return it }
                entries[stem + "e"]?.let { return it }
                if (stem.length > 2 && stem[stem.length - 1] == stem[stem.length - 2])
                    entries[stem.dropLast(1)]?.let { return it }
            }
        }
        return null
    }

    companion object {
        const val COOLDOWN = 2f
        const val GAP = .4f
        private val ENDINGS = listOf("ing", "es", "ed", "s")
        val EMPTY = RetroLibrary(emptyMap())

        /** Lower case, letters, digits and spaces only (apostrophes and punctuation dropped). */
        fun normalize(w: String): String {
            val b = StringBuilder(w.length)
            for (ch in w.lowercase()) if (ch.isLetterOrDigit() || ch == ' ') b.append(ch)
            return b.toString().trim()
        }

        /**
         * Reads the library JSON: {"entries": [{"event": "flame", "words": ["fire", ...]}]}.
         * Entries with an unknown event are skipped, so an older app ignores newer events.
         */
        fun parse(json: String): RetroLibrary {
            val out = LinkedHashMap<String, RetroEvent>()
            val byKey = RetroEvent.entries.associateBy { it.key }
            for (obj in OBJECT.findAll(json)) {
                val body = obj.value
                val event = EVENT.find(body)?.groupValues?.get(1)?.let { byKey[it] } ?: continue
                val list = WORDS.find(body)?.groupValues?.get(1) ?: continue
                for (m in STRING.findAll(list)) {
                    val key = normalize(m.groupValues[1])
                    if (key.isNotEmpty() && key !in out) out[key] = event
                }
            }
            return RetroLibrary(out)
        }

        private val OBJECT = Regex("\\{[^{}]*\\}")
        private val EVENT = Regex("\"event\"\\s*:\\s*\"([^\"]+)\"")
        private val WORDS = Regex("\"words\"\\s*:\\s*\\[([^\\]]*)\\]")
        private val STRING = Regex("\"([^\"]*)\"")
    }
}
