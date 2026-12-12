package com.droid.dolphy

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class Snowflake(
    val xFraction: Float,
    val startYOffsetDp: Float,
    val radiusDp: Float,
    val speedDpPerSec: Float,
    val swayAmplitudeDp: Float,
    val swayFrequency: Float,
    val swayPhase: Float,
    val alpha: Float,
    val isCrystal: Boolean,
)





@Composable
fun AccentSnowOverlay(
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    flakeCount: Int = 52,
    intensity: Float = 1f,
) {
    val safeIntensity = intensity.coerceIn(0f, 1f)
    val effectiveCount = (flakeCount * safeIntensity).toInt().coerceAtLeast(0)
    var elapsedSeconds by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(effectiveCount) {
        if (effectiveCount <= 0) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    elapsedSeconds += dt
                }
                lastNanos = frameNanos
            }
        }
    }

    val flakes = remember(effectiveCount) {
        val random = Random(2026)
        List(effectiveCount) { index ->
            val depth = random.nextFloat()
            Snowflake(
                xFraction = random.nextFloat(),
                startYOffsetDp = random.nextFloat() * 1400f,
                radiusDp = 1.4f + depth * 2.6f,
                speedDpPerSec = 26f + depth * 44f,
                swayAmplitudeDp = 6f + random.nextFloat() * 14f,
                swayFrequency = 0.55f + random.nextFloat() * 1.15f,
                swayPhase = random.nextFloat() * (2f * PI.toFloat()),
                alpha = 0.24f + depth * 0.48f,
                isCrystal = index % 5 == 0,
            )
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val time = elapsedSeconds
        val marginPx = 24.dp.toPx()
        val spanY = height + marginPx * 2f

        for (flake in flakes) {
            val radiusPx = flake.radiusDp.dp.toPx()
            val speedPx = flake.speedDpPerSec.dp.toPx()
            val startYPx = flake.startYOffsetDp.dp.toPx()
            val swayAmpPx = flake.swayAmplitudeDp.dp.toPx()

            val y = ((startYPx + time * speedPx) % spanY) - marginPx
            val sway = sin(time * flake.swayFrequency + flake.swayPhase) * swayAmpPx
            val x = ((flake.xFraction * width + sway) % width + width) % width

            val center = Offset(x, y)

            drawCircle(
                color = accentColor.copy(alpha = flake.alpha * 0.28f * safeIntensity),
                radius = radiusPx * 1.9f,
                center = center,
            )

            drawCircle(
                color = accentColor.copy(alpha = flake.alpha * safeIntensity),
                radius = radiusPx,
                center = center,
            )

            if (flake.isCrystal) {
                val arm = radiusPx * 1.65f
                val stroke = (radiusPx * 0.38f).coerceAtLeast(1f)
                val rotation = time * 0.5f + flake.swayPhase
                val sparkColor = accentColor.copy(alpha = (flake.alpha * 0.85f * safeIntensity).coerceAtMost(0.85f))
                for (branch in 0..2) {
                    val angle = rotation + branch * (PI.toFloat() / 3f)
                    val dx = cos(angle) * arm
                    val dy = sin(angle) * arm
                    drawLine(
                        color = sparkColor,
                        start = Offset(x - dx, y - dy),
                        end = Offset(x + dx, y + dy),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}
