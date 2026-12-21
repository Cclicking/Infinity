package moe.megurine.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.translate

@Composable
internal fun InfinityLogo(color: Color, modifier: Modifier = Modifier) {
    val mark = remember {
        // Scheme C uses a 256-unit viewBox with a circle of radius 96.
        Path().apply {
            moveTo(120.581f, 147.234f)
            cubicTo(110.26f, 173.72f, 87.4825f, 174.812f, 78.212f, 146.28f)
            cubicTo(68.3235f, 115.846f, 89.9128f, 104.626f, 128f, 128f)
            cubicTo(166.087f, 151.374f, 187.676f, 140.154f, 177.788f, 109.72f)
            cubicTo(168.517f, 81.1883f, 145.74f, 82.2803f, 135.419f, 108.766f)
        }
    }
    Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        drawCircle(color)
        translate(center.x, center.y) {
            scale(size.minDimension / 192f, pivot = Offset.Zero) {
                translate(-128f, -128f) {
                    drawPath(mark, Color.Transparent, style = Stroke(16f), blendMode = BlendMode.Clear)
                }
            }
        }
    }
}
