package com.spotwear.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Icon
import coil.compose.AsyncImage

/**
 * Renders real album artwork via Coil when available, and falls back to a bespoke
 * procedural vinyl-gradient badge so offline/demo tracks always look crisp on round screens.
 */
@Composable
fun AlbumArtwork(
    artworkUrl: String?,
    primaryColor: Color,
    secondaryColor: Color,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    shape: Shape = RoundedCornerShape(12.dp),
    circular: Boolean = false
) {
    val resolvedShape = if (circular) CircleShape else shape

    Box(
        modifier = modifier
            .size(size)
            .clip(resolvedShape)
            .background(
                brush = Brush.linearGradient(
                    colors = listOf(primaryColor.copy(alpha = 0.9f), secondaryColor)
                )
            )
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.16f),
                shape = resolvedShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.55f),
                        Color.Transparent
                    ),
                    center = Offset(this.size.width * 0.25f, this.size.height * 0.25f),
                    radius = this.size.minDimension * 0.85f
                )
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.16f),
                radius = this.size.minDimension * 0.36f,
                style = Stroke(width = 1.5f)
            )
            drawCircle(
                color = Color.Black.copy(alpha = 0.35f),
                radius = this.size.minDimension * 0.14f
            )
        }

        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = contentDescription,
            tint = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.size(size * 0.44f)
        )

        if (!artworkUrl.isNullOrBlank()) {
            AsyncImage(
                model = artworkUrl,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
