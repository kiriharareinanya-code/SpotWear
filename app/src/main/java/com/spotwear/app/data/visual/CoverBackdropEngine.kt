package com.spotwear.app.data.visual

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import coil.imageLoader
import coil.request.ImageRequest
import com.spotwear.app.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.pow

data class BackdropVisualResult(
    val seedColor: Color,
    val blurredBackdrop: ImageBitmap,
    val luminance: Float
)

/**
 * Ported from NetMusicLite's `CoverBackdrop` + `ImageBlur` pipeline:
 * 1. Area-averaged square downsample to 96x96
 * 2. True separable 2D Gaussian blur (sigma = 0.17 * side)
 * 3. Vertical lighting (0.8x top -> 1.1x bottom) + WCAG luminance exposure normalization +
 *    saturation boost (1.28x) so blurred backdrops stay luminous and colorful like frosted glass.
 */
object CoverBackdropEngine {

    private const val BLUR_SIDE = 96
    private const val BLUR_SIGMA_FRAC = 0.17f
    private const val LIGHT_TOP = 0.8f
    private const val LIGHT_BOTTOM = 1.1f
    private const val SAT_BOOST = 1.28f
    const val DARK_TARGET = 0.14f

    suspend fun generateForTrack(
        context: Context,
        track: Track,
        fallbackSeed: Color
    ): BackdropVisualResult = withContext(Dispatchers.IO) {
        val loadedBitmap = if (!track.artworkUrl.isNullOrBlank()) {
            runCatching {
                val req = ImageRequest.Builder(context.applicationContext)
                    .data(track.artworkUrl)
                    .size(192)
                    .allowHardware(false)
                    .build()
                (context.applicationContext.imageLoader.execute(req).drawable as? BitmapDrawable)?.bitmap
            }.getOrNull()
        } else {
            null
        }

        val sourceBitmap = loadedBitmap ?: renderProceduralCoverBitmap(
            primaryArgb = track.palettePrimary.toInt(),
            secondaryArgb = track.paletteSecondary.toInt(),
            seed = track.id.hashCode()
        )
        val shouldRecycleSource = loadedBitmap == null

        val extractedSeed = dominantColorOf(sourceBitmap, fallbackSeed)
        val backdrop = buildBlurredBackdrop(sourceBitmap)
        if (shouldRecycleSource) {
            sourceBitmap.recycle()
        }

        BackdropVisualResult(
            seedColor = extractedSeed,
            blurredBackdrop = backdrop.first.asImageBitmap(),
            luminance = backdrop.second
        )
    }

    /**
     * Generates a rich multi-tone cover bitmap for demo/offline tracks so ColorExtract and
     * Gaussian CoverBlur behave identically to real Spotify artwork.
     */
    fun renderProceduralCoverBitmap(
        primaryArgb: Int,
        secondaryArgb: Int,
        seed: Int,
        size: Int = 128
    ): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val s = size.toFloat()

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, s, s,
                primaryArgb,
                secondaryArgb,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, s, s, bgPaint)

        val ox = ((seed and 0xFF) / 255f) * 0.5f + 0.25f
        val oy = (((seed shr 8) and 0xFF) / 255f) * 0.5f + 0.25f
        val highlight = Color(primaryArgb).let { c ->
            Color(
                red = (c.red * 0.7f + 0.3f).coerceIn(0f, 1f),
                green = (c.green * 0.7f + 0.3f).coerceIn(0f, 1f),
                blue = (c.blue * 0.7f + 0.3f).coerceIn(0f, 1f)
            ).toArgb()
        }
        val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                s * ox, s * oy, s * 0.65f,
                intArrayOf(highlight, primaryArgb, 0x00000000),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(s * ox, s * oy, s * 0.65f, orbPaint)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = s * 0.03f
            color = 0x33FFFFFF
        }
        canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.32f, ringPaint)
        return bmp
    }

    fun buildBlurredBackdrop(src: Bitmap): Pair<Bitmap, Float> {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)

        val side = minOf(w, h)
        val x0 = (w - side) / 2
        val y0 = (h - side) / 2
        val small = IntArray(BLUR_SIDE * BLUR_SIDE)
        for (y in 0 until BLUR_SIDE) {
            val sy0 = y0 + y * side / BLUR_SIDE
            val sy1 = (y0 + (y + 1) * side / BLUR_SIDE).coerceAtLeast(sy0 + 1)
            for (x in 0 until BLUR_SIDE) {
                val sx0 = x0 + x * side / BLUR_SIDE
                val sx1 = (x0 + (x + 1) * side / BLUR_SIDE).coerceAtLeast(sx0 + 1)
                var a = 0
                var rr = 0
                var gg = 0
                var bb = 0
                var cnt = 0
                for (yy in sy0 until sy1) {
                    val row = yy * w
                    for (xx in sx0 until sx1) {
                        val p = px[row + xx]
                        a += p ushr 24
                        rr += (p shr 16) and 0xFF
                        gg += (p shr 8) and 0xFF
                        bb += p and 0xFF
                        cnt++
                    }
                }
                small[y * BLUR_SIDE + x] =
                    ((a / cnt) shl 24) or ((rr / cnt) shl 16) or ((gg / cnt) shl 8) or (bb / cnt)
            }
        }

        val blurred = gaussianBlur(small, BLUR_SIDE, BLUR_SIDE, BLUR_SIDE * BLUR_SIGMA_FRAC)
        return grade(blurred, BLUR_SIDE, BLUR_SIDE)
    }

    private fun gaussianBlur(src: IntArray, w: Int, h: Int, sigma: Float): IntArray {
        val radius = ceil((sigma * 2.4f).toDouble()).toInt().coerceIn(1, 24)
        val kernel = FloatArray(radius * 2 + 1)
        var sum = 0f
        val twoSigmaSq = 2f * sigma * sigma
        for (i in -radius..radius) {
            val v = exp(-(i * i) / twoSigmaSq)
            kernel[i + radius] = v
            sum += v
        }
        for (i in kernel.indices) kernel[i] /= sum

        val temp = IntArray(w * h)
        val out = IntArray(w * h)

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var r = 0f
                var g = 0f
                var b = 0f
                for (k in -radius..radius) {
                    val sx = (x + k).coerceIn(0, w - 1)
                    val p = src[row + sx]
                    val weight = kernel[k + radius]
                    r += ((p shr 16) and 0xFF) * weight
                    g += ((p shr 8) and 0xFF) * weight
                    b += (p and 0xFF) * weight
                }
                temp[row + x] = (0xFF shl 24) or
                    (r.toInt().coerceIn(0, 255) shl 16) or
                    (g.toInt().coerceIn(0, 255) shl 8) or
                    b.toInt().coerceIn(0, 255)
            }
        }

        for (y in 0 until h) {
            for (x in 0 until w) {
                var r = 0f
                var g = 0f
                var b = 0f
                for (k in -radius..radius) {
                    val sy = (y + k).coerceIn(0, h - 1)
                    val p = temp[sy * w + x]
                    val weight = kernel[k + radius]
                    r += ((p shr 16) and 0xFF) * weight
                    g += ((p shr 8) and 0xFF) * weight
                    b += (p and 0xFF) * weight
                }
                out[y * w + x] = (0xFF shl 24) or
                    (r.toInt().coerceIn(0, 255) shl 16) or
                    (g.toInt().coerceIn(0, 255) shl 8) or
                    b.toInt().coerceIn(0, 255)
            }
        }
        return out
    }

    private fun grade(px: IntArray, w: Int, h: Int): Pair<Bitmap, Float> {
        val n = w * h
        val rp = FloatArray(n)
        val gp = FloatArray(n)
        val bp = FloatArray(n)
        var lumSum = 0.0
        for (y in 0 until h) {
            val f = LIGHT_TOP + (LIGHT_BOTTOM - LIGHT_TOP) * y / (h - 1).coerceAtLeast(1)
            for (x in 0 until w) {
                val i = y * w + x
                val p = px[i]
                val r = (((p shr 16) and 0xFF) * f / 255f).coerceIn(0f, 1f)
                val g = (((p shr 8) and 0xFF) * f / 255f).coerceIn(0f, 1f)
                val b = ((p and 0xFF) * f / 255f).coerceIn(0f, 1f)
                rp[i] = r
                gp[i] = g
                bp[i] = b
                lumSum += luminanceOf(r, g, b)
            }
        }
        val mean = (lumSum / n).toFloat()
        val k = if (mean <= 0.0005f) 1f else {
            (DARK_TARGET.pow(1f / 2.2f) / mean.pow(1f / 2.2f)).coerceIn(0.45f, 3.0f)
        }
        var sR = 0L
        var sG = 0L
        var sB = 0L
        val out = IntArray(n)
        for (i in 0 until n) {
            val r0 = (rp[i] * k).coerceIn(0f, 1f)
            val g0 = (gp[i] * k).coerceIn(0f, 1f)
            val b0 = (bp[i] * k).coerceIn(0f, 1f)
            val gray = 0.299f * r0 + 0.587f * g0 + 0.114f * b0
            val r = (gray + (r0 - gray) * SAT_BOOST).coerceIn(0f, 1f)
            val g = (gray + (g0 - gray) * SAT_BOOST).coerceIn(0f, 1f)
            val b = (gray + (b0 - gray) * SAT_BOOST).coerceIn(0f, 1f)
            val rI = (r * 255f).toInt()
            val gI = (g * 255f).toInt()
            val bI = (b * 255f).toInt()
            sR += rI
            sG += gI
            sB += bI
            out[i] = (0xFF shl 24) or (rI shl 16) or (gI shl 8) or bI
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(out, 0, w, 0, 0, w, h)
        val lum = luminanceOf(sR / n / 255f, sG / n / 255f, sB / n / 255f)
        return bmp to lum
    }

    private fun luminanceOf(r: Float, g: Float, b: Float): Float {
        fun ch(v: Float): Float =
            if (v <= 0.03928f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
        return 0.2126f * ch(r) + 0.7152f * ch(g) + 0.0722f * ch(b)
    }
}
