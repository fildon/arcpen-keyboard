package com.arcpen.keyboard

/**
 * Maps (sector, clockwise, depth) triples to the "less common" symbols not covered by
 * CharacterLayout — reached via KeyboardMode.SYMBOLS, using the same radial gesture area.
 *
 * Sector themes, mirroring the depth-1=most-common convention used for letters:
 *
 *   North — bracket pairs. Open brackets on CCW (left arm), close brackets on CW (right
 *     arm), at every depth, so the gesture direction always maps to open-vs-close and depth
 *     maps to bracket type: ( ) most common → < > least common.
 *
 *   East — arithmetic operators. Inverse operations sit on opposite arms (+/-, ×/÷), the
 *     same open/close-style pairing used for brackets.
 *
 *   South / West — remaining symbols (punctuation, reference marks, currency), ordered by
 *     estimated frequency of use. £/€ sit shallower than $ to reflect actual usage (EUR/GBP
 *     far more common than USD for this user); ; sits directly under : (same sector and
 *     direction, one depth deeper) by request, for positional proximity.
 *
 * Characters already reachable in CharacterLayout ( , . ' ! - ? ) are deliberately not
 * duplicated here.
 */
object SymbolLayout : Layout {

    val map: Map<GestureKey, Char> = mapOf(
        // ── North sector — bracket pairs (open CCW, close CW) ──
        GestureKey(0, false, 1) to '(',
        GestureKey(0, false, 2) to '[',
        GestureKey(0, false, 3) to '{',
        GestureKey(0, false, 4) to '<',
        GestureKey(0, true,  1) to ')',
        GestureKey(0, true,  2) to ']',
        GestureKey(0, true,  3) to '}',
        GestureKey(0, true,  4) to '>',
        // ── East sector — arithmetic operators (inverse ops on opposite arms) ──
        GestureKey(1, false, 1) to '+',
        GestureKey(1, false, 2) to '=',
        GestureKey(1, false, 3) to '×',
        GestureKey(1, false, 4) to '^',
        GestureKey(1, true,  1) to '-',
        GestureKey(1, true,  2) to '%',
        GestureKey(1, true,  3) to '÷',
        GestureKey(1, true,  4) to '±',
        // ── South sector ──
        GestureKey(2, false, 1) to ':',
        GestureKey(2, false, 2) to ';',
        GestureKey(2, false, 3) to '*',
        GestureKey(2, false, 4) to '\\',
        GestureKey(2, true,  1) to '"',
        GestureKey(2, true,  2) to '/',
        GestureKey(2, true,  3) to '~',
        GestureKey(2, true,  4) to '|',
        // ── West sector ──
        GestureKey(3, false, 1) to '@',
        GestureKey(3, false, 2) to '_',
        GestureKey(3, false, 3) to '£',
        GestureKey(3, false, 4) to '$',
        GestureKey(3, true,  1) to '#',
        GestureKey(3, true,  2) to '&',
        GestureKey(3, true,  3) to '€',
        GestureKey(3, true,  4) to '`',
    )

    override fun getCharacter(sector: Int, clockwise: Boolean, depth: Int): Char? =
        map[GestureKey(sector, clockwise, depth)]

    override fun sectorPairs(sector: Int): List<Pair<Char?, Char?>> =
        (1..4).map { d -> Pair(getCharacter(sector, false, d), getCharacter(sector, true, d)) }
}
