package app.template.patches.sofascore.misc.theme

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

// Colour math for "Accent colours". Plain Kotlin on 0xRRGGBB ints, so it is unit tested without an APK.
//
// The rule (deterministic, no randomness; day uses 0.5% lightness steps, night a 0.25% grid):
//  1. Pick the starting colour. It is the club's primary. Only when the primary is neutral (HSL
//     saturation below 0.15: black, white, grey) and the secondary is colourful (saturation of at
//     least 0.25) the secondary is used instead. A club with two neutral colours (Juventus, Newcastle)
//     stays monochrome: its primary is used.
//  2. Day: while the contrast against the darkest day surface is below 4.5:1, lower the HSL lightness
//     (hue and saturation stay). A colour that already passes is not changed.
//  3. Night: the accent must reach 4.5:1 against the lightest night surface AND 3:1 against the label on it
//     (`on_color_primary`, #fcfcfe), see [nightAccent]. Black becomes a light grey, a navy a readable light
//     blue; for a few hues (yellow-greens, greens, teals, very saturated blues) no lightness meets both and
//     the best compromise is used, short by at most about 0.01 of one target.
//  Surfaces are the stock values the AMOLED black patch leaves lighter or darker, never lighter than
//  these, so the result also reads on AMOLED black.

/** Darkest day surface (`surface_0`), `#edf1f6`: the day accent must reach 4.5:1 against it. */
internal const val DAY_SURFACE = 0xEDF1F6

/** Lightest night surface (`surface_P`), `#272c32`: the night accent must reach 4.5:1 against it. */
internal const val NIGHT_SURFACE = 0x272C32

internal const val MIN_CONTRAST = 4.5

private const val NEUTRAL_SATURATION = 0.15
private const val COLOURFUL_SATURATION = 0.25
private const val LIGHTNESS_STEP = 0.005

/** The accent for each mode and the darker day variant (`primary_variant`). */
internal data class Accent(val day: Int, val night: Int, val dayVariant: Int)

/** `#RRGGBB` (the `#` is optional) as 0xRRGGBB, or null when it is not exactly six hex digits. */
internal fun parseHex(text: String?): Int? {
    val trimmed = text?.trim()?.removePrefix("#") ?: return null
    if (!Regex("[0-9a-fA-F]{6}").matches(trimmed)) return null
    return trimmed.toInt(16)
}

internal fun hex(rgb: Int): String = "#%06x".format(rgb and 0xFFFFFF)

/** `#aarrggbb` from an alpha byte and an RGB colour. */
internal fun argb(alpha: Int, rgb: Int): String = "#%02x%06x".format(alpha and 0xFF, rgb and 0xFFFFFF)

private fun channel(rgb: Int, shift: Int) = (rgb shr shift) and 0xFF

private fun linear(value: Int): Double {
    val c = value / 255.0
    return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
}

/** WCAG relative luminance. */
internal fun luminance(rgb: Int): Double =
    0.2126 * linear(channel(rgb, 16)) + 0.7152 * linear(channel(rgb, 8)) + 0.0722 * linear(channel(rgb, 0))

/** WCAG contrast ratio, 1.0 to 21.0. */
internal fun contrast(a: Int, b: Int): Double {
    val la = luminance(a)
    val lb = luminance(b)
    return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
}

internal class Hsl(val h: Double, val s: Double, val l: Double)

internal fun toHsl(rgb: Int): Hsl {
    val r = channel(rgb, 16) / 255.0
    val g = channel(rgb, 8) / 255.0
    val b = channel(rgb, 0) / 255.0
    val hi = max(r, max(g, b))
    val lo = min(r, min(g, b))
    val l = (hi + lo) / 2
    val d = hi - lo
    if (d == 0.0) return Hsl(0.0, 0.0, l)
    val s = d / (1 - abs(2 * l - 1))
    val h = when (hi) {
        r -> ((g - b) / d).mod(6.0)
        g -> (b - r) / d + 2
        else -> (r - g) / d + 4
    } * 60
    return Hsl(h, s, l)
}

internal fun fromHsl(hsl: Hsl): Int {
    val c = (1 - abs(2 * hsl.l - 1)) * hsl.s
    val x = c * (1 - abs((hsl.h / 60).mod(2.0) - 1))
    val m = hsl.l - c / 2
    val (r, g, b) = when ((hsl.h / 60).toInt().mod(6)) {
        0 -> Triple(c, x, 0.0)
        1 -> Triple(x, c, 0.0)
        2 -> Triple(0.0, c, x)
        3 -> Triple(0.0, x, c)
        4 -> Triple(x, 0.0, c)
        else -> Triple(c, 0.0, x)
    }
    fun byte(v: Double) = ((v + m) * 255).roundToInt().coerceIn(0, 255)
    return (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
}

/** [rgb] with its lightness moved in 0.5% steps until it has [MIN_CONTRAST] against [surface]. */
private fun moveUntilReadable(rgb: Int, surface: Int, lighten: Boolean): Int {
    if (contrast(rgb, surface) >= MIN_CONTRAST) return rgb
    val start = toHsl(rgb)
    var l = start.l
    var result = rgb
    while (contrast(result, surface) < MIN_CONTRAST) {
        l += if (lighten) LIGHTNESS_STEP else -LIGHTNESS_STEP
        if (l < 0.0 || l > 1.0) return fromHsl(Hsl(start.h, start.s, l.coerceIn(0.0, 1.0)))
        result = fromHsl(Hsl(start.h, start.s, l))
    }
    return result
}

/** The day accent for a starting colour: darkened until it reads on the day surface. */
internal fun dayAccent(rgb: Int): Int = moveUntilReadable(rgb, DAY_SURFACE, lighten = false)

/** The label colour on a night accent (stock `on_color_primary`, `#fcfcfe`); it needs [MIN_LABEL_CONTRAST] against the accent. */
internal const val NIGHT_LABEL = 0xFCFCFE

internal const val MIN_LABEL_CONTRAST = 3.0

private const val NIGHT_STEP = 0.0025
private const val NIGHT_STEPS = 400

private fun nightReadable(rgb: Int) =
    contrast(rgb, NIGHT_SURFACE) >= MIN_CONTRAST && contrast(rgb, NIGHT_LABEL) >= MIN_LABEL_CONTRAST

/**
 * The night accent for a starting colour. It must read on the night surface (>= 4.5:1) AND keep the label
 * on it readable (>= 3:1). Hue and saturation stay; lightness is tried on a 0.25% grid from 0 to 1:
 *  - a start colour that already passes both is kept;
 *  - otherwise the passing grid lightness at or above the start's (else the highest passing one below it,
 *    which is how white comes down to a light grey) is used;
 *  - when no lightness passes both for this hue (yellow-greens, greens, teals and very saturated blues, for
 *    example #FFEA00 or #0DF20D; plain yellow #FFFF00 and orange #FF8800 do pass), the grid lightness
 *    with the best min(contrast vs surface / 4.5, contrast vs label / 3.0) is used, the lowest on a tie.
 *    That can leave one of the two a little short of its target.
 */
internal fun nightAccent(rgb: Int): Int {
    if (nightReadable(rgb)) return rgb
    val start = toHsl(rgb)
    val candidates = (0..NIGHT_STEPS).map { fromHsl(Hsl(start.h, start.s, it * NIGHT_STEP)) }
    val passing = candidates.indices.filter { nightReadable(candidates[it]) }
    if (passing.isNotEmpty()) {
        val above = passing.firstOrNull { it * NIGHT_STEP >= start.l - 1e-9 }
        return candidates[above ?: passing.last()]
    }
    var best = 0
    var bestScore = -1.0
    candidates.forEachIndexed { index, candidate ->
        val score = min(contrast(candidate, NIGHT_SURFACE) / MIN_CONTRAST, contrast(candidate, NIGHT_LABEL) / MIN_LABEL_CONTRAST)
        if (score > bestScore) { best = index; bestScore = score }
    }
    return candidates[best]
}

/** The darker day variant (hover, pressed and dark bars): 80% of the day accent's lightness. */
internal fun dayVariant(day: Int): Int = toHsl(day).let { fromHsl(Hsl(it.h, it.s, it.l * 0.8)) }

private fun isNeutral(rgb: Int) = toHsl(rgb).s < NEUTRAL_SATURATION

private fun isColourful(rgb: Int) = toHsl(rgb).s >= COLOURFUL_SATURATION

/** The accent for a club or a custom colour (see the rule at the top of this file). */
internal fun deriveAccent(primary: Int, secondary: Int? = null, nightPrimary: Int? = null): Accent {
    val start = if (isNeutral(primary) && secondary != null && isColourful(secondary)) secondary else primary
    val day = dayAccent(start)
    return Accent(day, nightAccent(nightPrimary ?: start), dayVariant(day))
}

/** The accent of [club]. */
internal fun ClubColour.accent(): Accent =
    deriveAccent(parseHex(primary)!!, parseHex(secondary), parseHex(nightPrimary))
