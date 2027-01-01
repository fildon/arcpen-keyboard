package com.arcpen.keyboard

/**
 * Accented variants of each letter, reached by holding still while the letter is selected.
 *
 * Each string is a loop that starts at the plain letter. Crossing a quadrant boundary
 * clockwise moves one place right, counterclockwise one place left (wrapping round), so
 * the second and last characters are the cheapest to reach and hold the likeliest accents.
 *
 * Starting on the plain letter means an accidental hold followed by a return to centre
 * still types what was intended.
 */
object AccentLayout {

    private val loops: Map<Char, String> = listOf(
        "aáâãåāăąæäà",
        "cçćċč",
        "dďđð",
        "eéêęėěēëè",
        "gğģġ",
        "iíîīįıïì",
        "kķ",
        "lłľĺļ",
        "nñńňņ",
        "oóôõøōőœöò",
        "rřŕ",
        "sßśşșš",
        "tțťţþ",
        "uúûūůűųüù",
        "wŵ",
        "yýŷÿ",
        "zžźż",
    ).associateBy { it[0] }

    /** The loop for [base], plain letter first, or null if it has no accented variants. */
    fun variantsOf(base: Char): String? = loops[base]
}
