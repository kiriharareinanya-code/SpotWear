package com.spotwear.app.ui.m3e

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.ScrollInfoProvider
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScrollProgress
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.TransformedContainerPainterScope
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

@Composable
fun rememberHomeGridTransformation(
    state: LazyStaggeredGridState,
    key: Any,
    spec: TransformationSpec
): SurfaceTransformation = remember(state, key, spec) {
    object : SurfaceTransformation, TransformedContainerPainterScope {
        fun progress(): TransformingLazyColumnItemScrollProgress {
            val layout = state.layoutInfo
            val item = layout.visibleItemsInfo.firstOrNull { it.key == key }
                ?: return TransformingLazyColumnItemScrollProgress.Unspecified
            val height = layout.viewportSize.height.toFloat()
            if (height <= 0f) return TransformingLazyColumnItemScrollProgress.Unspecified
            val top = item.offset.y - layout.viewportStartOffset
            return TransformingLazyColumnItemScrollProgress(
                top / height,
                (top + item.size.height) / height
            )
        }

        override val DrawScope.scrollProgress: TransformingLazyColumnItemScrollProgress
            get() = progress()
        override val DrawScope.itemHeight: Float
            get() = size.height

        override fun createContainerPainter(
            painter: Painter,
            shape: Shape,
            border: BorderStroke?
        ): Painter = with(spec) { createTransformedContainerPainter(painter, shape, border) }

        override fun GraphicsLayerScope.applyContainerTransformation() {
            with(spec) { applyContainerTransformation(progress()) }
        }

        override fun GraphicsLayerScope.applyContentTransformation() {
            with(spec) { applyContentTransformation(progress()) }
        }
    }
}

@Composable
fun rememberHomeGridScrollInfo(state: LazyStaggeredGridState): ScrollInfoProvider = remember(state) {
    object : ScrollInfoProvider {
        override val isScrollAwayValid: Boolean get() = true
        override val isScrollable: Boolean get() = state.canScrollForward || state.canScrollBackward
        override val isScrollInProgress: Boolean get() = state.isScrollInProgress
        override val anchorItemOffset: Float
            get() = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "search_play" }
                ?.let { (-it.offset.y).coerceAtLeast(0).toFloat() } ?: Float.NaN
        override val lastItemOffset: Float
            get() {
                val layout = state.layoutInfo
                val last = layout.visibleItemsInfo.firstOrNull { it.index == layout.totalItemsCount - 1 }
                    ?: return 0f
                return (layout.viewportEndOffset - last.offset.y - last.size.height)
                    .coerceAtLeast(0).toFloat()
            }
    }
}

/**
 * Ported from NetMusicLite `HomeScrollIndicator.kt`:
 * Curved right-edge Wear M3 ScrollIndicator adapted for `LazyVerticalStaggeredGrid`.
 */
@Composable
fun M3eHomeScrollIndicator(state: LazyStaggeredGridState) {
    val scheme = MaterialTheme.colorScheme
    val thumb = scheme.onSurface
    val track = scheme.onSurface.copy(alpha = 0.30f)
    val round = LocalConfiguration.current.isScreenRound

    val density = LocalDensity.current
    val indicatorHeightPx = with(density) { 50.dp.toPx() }
    val indicatorWidthPx = with(density) { 5.dp.toPx() }
    val edgePaddingPx = with(density) { 2.dp.toPx() }
    val gapHeightPx = with(density) { 3.dp.toPx() }

    Canvas(Modifier.fillMaxSize()) {
        val layout = state.layoutInfo
        val visible = layout.visibleItemsInfo
        if (visible.isEmpty() || layout.totalItemsCount == 0) return@Canvas
        val firstItem = visible.first()
        val lastItem = visible.last()
        val firstIsFirst = firstItem.index == 0
        val beforeFirstPadding = if (firstIsFirst) layout.beforeContentPadding else 0
        val firstOffset = firstItem.offset.y - layout.viewportStartOffset - beforeFirstPadding
        val decimalFirst = firstItem.index.toFloat() -
            firstOffset.coerceAtMost(0).toFloat() /
            (firstItem.size.height + beforeFirstPadding).coerceAtLeast(1).toFloat()
        val lastIsLast = lastItem.index == layout.totalItemsCount - 1
        val lastSize = lastItem.size.height + (if (lastIsLast) layout.afterContentPadding else 0)
        val lastOffset = (layout.viewportEndOffset - lastItem.offset.y)
            .coerceAtMost(lastSize).coerceAtLeast(1)
        val decimalLast = lastItem.index.toFloat() +
            lastOffset.toFloat() / lastSize.coerceAtLeast(1).toFloat()
        val distanceFromEnd = layout.totalItemsCount - decimalLast
        val positionFraction = if (decimalFirst + distanceFromEnd == 0f) {
            0f
        } else {
            decimalFirst / (decimalFirst + distanceFromEnd)
        }.coerceIn(0f, 1f)
        val sizeFraction = ((decimalLast - decimalFirst) / layout.totalItemsCount.toFloat())
            .coerceIn(0.3f, 0.7f)

        if (round) {
            val diameterPx = size.minDimension
            val usableRadius = diameterPx / 2f - edgePaddingPx
            val arcRadius = usableRadius - indicatorWidthPx / 2f
            val gapSweep = pixelsToDegrees(indicatorWidthPx + gapHeightPx, usableRadius)
            val sweep = pixelsToDegrees(indicatorHeightPx, usableRadius) + gapSweep
            val arcTopLeft = Offset(size.width / 2f - arcRadius, size.height / 2f - arcRadius)
            val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
            val startAngle = -sweep / 2f
            val topSweep = sweep * positionFraction
            val midSweep = sweep * sizeFraction
            val bottomSweep = sweep * (1f - sizeFraction - positionFraction)
            drawArcSegment(startAngle, topSweep, arcTopLeft, arcSize, track, indicatorWidthPx, gapSweep)
            drawArcSegment(startAngle + topSweep, midSweep, arcTopLeft, arcSize, thumb, indicatorWidthPx, gapSweep)
            drawArcSegment(
                startAngle + topSweep + midSweep,
                bottomSweep,
                arcTopLeft,
                arcSize,
                track,
                indicatorWidthPx,
                gapSweep
            )
        } else {
            val x = size.width - edgePaddingPx - indicatorWidthPx / 2f
            val cy = size.height / 2f
            val top = cy - indicatorHeightPx / 2f
            drawLine(
                color = track,
                start = Offset(x, top),
                end = Offset(x, top + indicatorHeightPx),
                strokeWidth = indicatorWidthPx,
                cap = StrokeCap.Round
            )
            val midStart = top + indicatorHeightPx * positionFraction
            val midLen = indicatorHeightPx * sizeFraction
            drawLine(
                color = thumb,
                start = Offset(x, midStart),
                end = Offset(x, midStart + midLen),
                strokeWidth = indicatorWidthPx,
                cap = StrokeCap.Round
            )
        }
    }
}

private fun pixelsToDegrees(lengthPx: Float, radius: Float): Float {
    if (radius <= 0f) return 0f
    return 2f * asin((lengthPx / 2f / radius).coerceIn(-1f, 1f)) * (180f / Math.PI.toFloat())
}

private fun DrawScope.drawArcSegment(
    startAngle: Float,
    sweep: Float,
    arcTopLeft: Offset,
    arcSize: Size,
    color: Color,
    strokeWidth: Float,
    gapSweep: Float
) {
    if (sweep <= 0f) return
    if (sweep <= gapSweep) {
        val angle = Math.toRadians((startAngle + sweep / 2f).toDouble())
        val fraction = (sweep / gapSweep).coerceIn(0f, 1f)
        val dotRadius = strokeWidth / 2f * fraction
        if (dotRadius <= 0f) return
        val radius = arcSize.width / 2f
        drawCircle(
            color = color.copy(alpha = color.alpha * fraction),
            radius = dotRadius,
            center = Offset(
                arcTopLeft.x + radius + radius * cos(angle).toFloat(),
                arcTopLeft.y + radius + radius * sin(angle).toFloat()
            )
        )
    } else {
        drawArc(
            color = color,
            startAngle = startAngle + gapSweep / 2f,
            sweepAngle = max(sweep - gapSweep, 0f),
            useCenter = false,
            topLeft = arcTopLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )
    }
}
