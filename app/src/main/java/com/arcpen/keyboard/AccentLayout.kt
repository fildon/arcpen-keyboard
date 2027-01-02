package com.arcpen.keyboard

/**
 * The accents of one held letter, laid out like any other characters: in the sector the
 * gesture starts from (here, wherever the finger was held), on the CW or CCW arm, at the
 * ring matching the number of boundaries to cross.
 *
 * @param base the held letter
 * @param home where [base] itself sits in the normal layout
 * @param sector the sector the finger was held in
 */
class AccentLayout private constructor(
    val base: Char,
    val home: GestureKey,
    private val sector: Int,
    private val arms: Arms
) : Layout {

    // Letters with many accents get a fifth, more tightly spaced position on each arm.
    override val maxDepth = if (maxOf(arms.cw.length, arms.ccw.length) > 4) 5 else 4

    /** Accents by depth, shallowest first. At most five per arm. */
    private class Arms(val cw: String, val ccw: String)

    override fun getCharacter(sector: Int, clockwise: Boolean, depth: Int): Char? =
        if (sector != this.sector) null
        else (if (clockwise) arms.cw else arms.ccw).getOrNull(depth - 1)

    override fun sectorPairs(sector: Int): List<Pair<Char?, Char?>> =
        (1..maxDepth).map { d -> Pair(getCharacter(sector, false, d), getCharacter(sector, true, d)) }

    companion object {
        // The likeliest accents come first. Vowels share positions where possible:
        // acute, circumflex, tilde going CW; grave, diaeresis, macron going CCW.
        private val accents = mapOf(
            'a' to Arms(cw = "áâãåą", ccw = "àäāæă"),
            'c' to Arms(cw = "çć",   ccw = "čċ"),
            'd' to Arms(cw = "ďđ",   ccw = "ð"),
            'e' to Arms(cw = "éêęė", ccw = "èëēě"),
            'g' to Arms(cw = "ğģ",   ccw = "ġ"),
            'i' to Arms(cw = "íîį",  ccw = "ìïīı"),
            'k' to Arms(cw = "ķ",    ccw = ""),
            'l' to Arms(cw = "łľ",   ccw = "ļĺ"),
            'n' to Arms(cw = "ñń",   ccw = "ňņ"),
            'o' to Arms(cw = "óôõøő", ccw = "òöōœ"),
            'r' to Arms(cw = "ř",    ccw = "ŕ"),
            's' to Arms(cw = "ßśş",  ccw = "šș"),
            't' to Arms(cw = "țť",   ccw = "þţ"),
            'u' to Arms(cw = "úûůű", ccw = "ùüūų"),
            'w' to Arms(cw = "ŵ",    ccw = ""),
            'y' to Arms(cw = "ýŷ",   ccw = "ÿ"),
            'z' to Arms(cw = "žź",   ccw = "ż"),
        )

        /** The accents for [base] when held in [sector], or null if it has none. */
        fun forLetter(base: Char, home: GestureKey, sector: Int): AccentLayout? =
            accents[base]?.let { AccentLayout(base, home, sector, it) }
    }
}
