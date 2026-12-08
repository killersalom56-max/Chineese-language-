package com.discipline.assistant.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.discipline.assistant.voice.Phase
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/** Four layered sine strands that breathe at rest and swell with the microphone level while listening. */
@Composable
fun VoiceWave(phase: Phase, level: Float, modifier: Modifier = Modifier) {
    val infinite = rememberInfiniteTransition(label = "wave")
    val t by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(4000, easing = LinearEasing)),
        label = "t"
    )
    val target = when (phase) {
        Phase.LISTENING -> 0.12f + 0.88f * level
        Phase.SPEAKING -> 0.55f
        Phase.THINKING -> 0.28f
        Phase.WAKE -> 0.07f
        Phase.IDLE -> 0.03f
    }
    val amp by animateFloatAsState(target, spring(stiffness = Spring.StiffnessLow), label = "amp")

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val cy = h / 2f
        val center = Offset(w / 2f, cy)

        drawCircle(
            brush = Brush.radialGradient(
                listOf(Accent.copy(alpha = 0.06f + 0.18f * amp), Color.Transparent),
                center = center, radius = h * 0.9f
            ),
            radius = h * 0.9f, center = center
        )

        val pi = PI.toFloat()
        for (i in 0 until 4) {
            val path = Path()
            val speed = 1f + i * 0.35f
            val dir = if (i % 2 == 0) 1f else -1f
            val freq = 1.4f + i * 0.6f
            val mod = if (phase == Phase.SPEAKING) 0.6f + 0.4f * sin(t * 3f + i) else 1f
            var x = 0f
            while (x <= w) {
                val nx = x / w
                val env = sin(pi * nx).pow(2)
                val y = cy + sin(nx * 2f * pi * freq + t * speed * dir + i) *
                    amp * mod * (h * 0.42f) * env * (1f - i * 0.18f)
                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                x += 3f
            }
            drawPath(
                path,
                color = Accent.copy(alpha = 1f - i * 0.22f),
                style = Stroke(width = (2.6f - i * 0.45f).dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}
