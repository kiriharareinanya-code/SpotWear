package com.spotwear.app.data.visual

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ColorExtractAndBackdropTest {

    @Test
    fun `dominantColorOf caps high saturation to avoid garish accents`() {
        val bmp = CoverBackdropEngine.renderProceduralCoverBitmap(
            primaryArgb = 0xFF1411F0.toInt(),
            secondaryArgb = 0xFF0A0840.toInt(),
            seed = 42,
            size = 64
        )
        val extracted = dominantColorOf(bmp, Color.Green)
        bmp.recycle()

        val maxChannel = maxOf(extracted.red, extracted.green, extracted.blue)
        val minChannel = minOf(extracted.red, extracted.green, extracted.blue)
        val lum = (maxChannel + minChannel) / 2f
        val d = maxChannel - minChannel
        val sat = if (d == 0f) 0f else if (lum > 0.5f) d / (2f - maxChannel - minChannel) else d / (maxChannel + minChannel)
        assertTrue("Extracted HSL saturation ($sat) should be capped <= 0.52", sat <= 0.52f)
    }

    @Test
    fun `buildBlurredBackdrop produces 96x96 dark-normalized frosted glass image`() {
        val src = CoverBackdropEngine.renderProceduralCoverBitmap(
            primaryArgb = 0xFFFF6B35.toInt(),
            secondaryArgb = 0xFF4A180D.toInt(),
            seed = 7,
            size = 128
        )
        val (blurred, lum) = CoverBackdropEngine.buildBlurredBackdrop(src)
        src.recycle()

        assertEquals(96, blurred.width)
        assertEquals(96, blurred.height)
        assertTrue("Normalized dark backdrop luminance ($lum) should stay readable", lum in 0.04f..0.30f)
        blurred.recycle()
    }
}
