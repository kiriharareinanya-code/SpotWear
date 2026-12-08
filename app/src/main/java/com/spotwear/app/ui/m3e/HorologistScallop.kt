package com.spotwear.app.ui.m3e

import android.graphics.Matrix
import android.graphics.PathMeasure
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.pillStar
import androidx.graphics.shapes.toPath

/**
 * M3 Expressive Morphing Scallop Shape:
 * Smoothly morphs between a pure circle (`morphProgress = 0f`, paused) and a 10-petal
 * Horologist scalloped polygon (`morphProgress = 1f`, playing) via `androidx.graphics.shapes.Morph`.
 */
class MorphingScallopShape(
    private val morphProgress: Float = 1f,
    private val verticesPerRadius: Int = 10,
    private val innerRadiusRatio: Float = 0.8f,
    private val cornerRadius: Dp = 12.dp
) : Shape {

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val width = size.width.coerceAtLeast(1f)
        val height = size.height.coerceAtLeast(1f)
        val cornerPx = with(density) { cornerRadius.toPx() }
        val p = morphProgress.coerceIn(0f, 1f)

        val circlePoly = RoundedPolygon.circle(
            numVertices = verticesPerRadius,
            radius = width / 2f,
            centerX = width / 2f,
            centerY = height / 2f
        )
        val scallopPoly = RoundedPolygon.pillStar(
            width = width / 2f,
            height = height / 2f,
            numVerticesPerRadius = verticesPerRadius,
            innerRadiusRatio = innerRadiusRatio,
            rounding = CornerRounding(cornerPx),
            centerX = width / 2f,
            centerY = height / 2f
        )
        val morphedPath = Morph(circlePoly, scallopPoly).toPath(progress = p)
        return Outline.Generic(morphedPath.asComposePath())
    }
}

/**
 * Generates the outer progress ring path matching the inner button's exact morph progress & petal phase.
 */
fun morphedScallopRingPath(
    outerRadius: Float,
    corner: Float,
    center: Offset,
    morphProgress: Float = 1f
): android.graphics.Path {
    val p = morphProgress.coerceIn(0f, 1f)
    val circlePoly = RoundedPolygon.circle(
        numVertices = 10,
        radius = outerRadius,
        centerX = 0f,
        centerY = 0f
    )
    val scallopPoly = RoundedPolygon.pillStar(
        width = outerRadius,
        height = outerRadius,
        numVerticesPerRadius = 10,
        innerRadiusRatio = 0.8f,
        rounding = CornerRounding(corner),
        centerX = 0f,
        centerY = 0f
    )
    val path = Morph(circlePoly, scallopPoly).toPath(progress = p)
    Matrix().apply {
        setTranslate(center.x, center.y)
        path.transform(this)
    }
    return path
}

fun topLengthOn(measure: PathMeasure, total: Float): Float {
    if (total <= 0f) return 0f
    val pos = FloatArray(2)
    var best = 0f
    var bestY = Float.MAX_VALUE
    var d = 0f
    while (d < total) {
        measure.getPosTan(d, pos, null)
        if (pos[1] < bestY) {
            bestY = pos[1]
            best = d
        }
        d += 1f
    }
    return best
}

fun progressSegment(
    measure: PathMeasure,
    start: Float,
    total: Float,
    progress: Float
): android.graphics.Path {
    val out = android.graphics.Path()
    val len = total * progress
    if (len <= 0f || total <= 0f) return out
    val end = start + len
    if (end <= total) {
        measure.getSegment(start, end, out, true)
    } else {
        measure.getSegment(start, total, out, true)
        val tail = android.graphics.Path()
        measure.getSegment(0f, end - total, tail, true)
        out.addPath(tail)
    }
    return out
}
