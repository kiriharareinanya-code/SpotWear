package com.spotwear.app.data.visual

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color

private const val MAX_EXTRACT_SATURATION = 0.50f

/**
 * Pure Kotlin dominant-color extraction ported from NetMusicLite (`ColorExtract.kt`):
 * 4-bit RGB quantized bucket histogram -> rejects near-black, near-white & low-saturation pixels ->
 * strongest bucket average -> informative pixel average -> full image average fallback.
 * Caps output HSL saturation at 0.50f to avoid garish neon colors in Monet palettes.
 */
fun dominantColorOf(bmp: Bitmap, fallback: Color): Color {
    val w = bmp.width
    val h = bmp.height
    val n = w * h
    if (n == 0) return fallback
    val px = IntArray(n)
    bmp.getPixels(px, 0, w, 0, 0, w, h)
    val count = IntArray(4096)
    val sumR = IntArray(4096)
    val sumG = IntArray(4096)
    val sumB = IntArray(4096)
    var used = 0L
    var allR = 0L
    var allG = 0L
    var allB = 0L
    for (p in px) {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        allR += r
        allG += g
        allB += b
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val sat = if (max == 0) 0 else (max - min) * 255 / max
        if (max < 36 || sat < 26 || (max > 232 && sat < 40)) continue
        val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
        count[key]++
        sumR[key] += r
        sumG[key] += g
        sumB[key] += b
        used++
    }
    var best = -1
    for (i in 0 until 4096) {
        if (count[i] > (if (best < 0) 0 else count[best])) best = i
    }
    if (best >= 0 && used > 0 && count[best] * 8 >= used) {
        return capSaturation(
            Color(
                red = sumR[best] / count[best],
                green = sumG[best] / count[best],
                blue = sumB[best] / count[best]
            )
        )
    }
    if (used > 0) {
        return capSaturation(
            Color(
                red = (allR / used).toInt(),
                green = (allG / used).toInt(),
                blue = (allB / used).toInt()
            )
        )
    }
    return capSaturation(
        Color(
            red = (allR / n).toInt(),
            green = (allG / n).toInt(),
            blue = (allB / n).toInt()
        )
    )
}

fun capSaturation(color: Color, max: Float = MAX_EXTRACT_SATURATION): Color {
    val r = color.red
    val g = color.green
    val b = color.blue
    val mx = maxOf(r, g, b)
    val mn = minOf(r, g, b)
    val l = (mx + mn) / 2f
    if (mx == mn) return color
    val d = mx - mn
    val s = if (l > 0.5f) d / (2f - mx - mn) else d / (mx + mn)
    if (s <= max) return color
    val h = when {
        mx == r -> ((g - b) / d + if (g < b) 6f else 0f) / 6f
        mx == g -> ((b - r) / d + 2f) / 6f
        else -> ((r - g) / d + 4f) / 6f
    }
    val q = if (l < 0.5f) l * (1f + max) else l + max - l * max
    val p = 2f * l - q
    fun ch(t0: Float): Float {
        var t = t0
        if (t < 0f) t += 1f
        if (t > 1f) t -= 1f
        return when {
            t < 1f / 6f -> p + (q - p) * 6f * t
            t < 1f / 2f -> q
            t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
            else -> p
        }
    }
    return Color(ch(h + 1f / 3f), ch(h), ch(h - 1f / 3f))
}
