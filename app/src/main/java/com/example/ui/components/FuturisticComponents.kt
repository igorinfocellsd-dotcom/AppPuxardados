package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun CyberHudBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val bg = MaterialTheme.colorScheme.background
    val cyan = MaterialTheme.colorScheme.primary
    val violet = MaterialTheme.colorScheme.tertiary
    val mint = MaterialTheme.colorScheme.secondary

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bg),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (size.width <= 1f || size.height <= 1f) return@Canvas
            val step = 42.dp.toPx().coerceAtLeast(16f)
            val gridColor = cyan.copy(alpha = 0.045f)

            var x = 0f
            while (x <= size.width) {
                drawLine(
                    color = gridColor,
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 1f,
                )
                x += step
            }
            var y = 0f
            while (y <= size.height) {
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f,
                )
                y += step
            }

            val topRadius = (size.width * 0.72f).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(cyan.copy(alpha = 0.14f), Color.Transparent),
                    center = Offset(size.width * 0.9f, size.height * 0.08f),
                    radius = topRadius,
                ),
                center = Offset(size.width * 0.9f, size.height * 0.08f),
                radius = topRadius,
            )

            val bottomRadius = (size.width * 0.65f).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(violet.copy(alpha = 0.11f), Color.Transparent),
                    center = Offset(size.width * 0.1f, size.height * 0.88f),
                    radius = bottomRadius,
                ),
                center = Offset(size.width * 0.1f, size.height * 0.88f),
                radius = bottomRadius,
            )

            drawCircle(
                color = mint.copy(alpha = 0.055f),
                radius = (size.width * 0.42f).coerceAtLeast(1f),
                center = Offset(size.width * 0.5f, size.height * 0.14f),
                style = Stroke(width = 1.5f),
            )
            drawCircle(
                color = cyan.copy(alpha = 0.04f),
                radius = (size.width * 0.58f).coerceAtLeast(1f),
                center = Offset(size.width * 0.5f, size.height * 0.14f),
                style = Stroke(width = 1f),
            )
            // Subtle holographic scanlines
            val scanStep = 14.dp.toPx().coerceAtLeast(8f)
            var sy = 0f
            while (sy < size.height) {
                drawLine(
                    color = cyan.copy(alpha = 0.015f),
                    start = Offset(0f, sy),
                    end = Offset(size.width, sy),
                    strokeWidth = 1f,
                )
                sy += scanStep
            }
        }
        content()
    }
}

@Composable
fun HudCard(
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
    onClick: (() -> Unit)? = null,
    showBrackets: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val bracketMod = if (showBrackets) {
        Modifier.drawWithContent {
            drawContent()
            val len = 14.dp.toPx()
            val strokeW = 2.dp.toPx()
            val c = accent.copy(alpha = 0.72f)
            val pad = 1.5.dp.toPx()

            // Top-left L bracket
            drawPath(
                path = Path().apply {
                    moveTo(pad, pad + len)
                    lineTo(pad, pad + 6.dp.toPx())
                    lineTo(pad + 6.dp.toPx(), pad)
                    lineTo(pad + len, pad)
                },
                color = c,
                style = Stroke(width = strokeW, cap = StrokeCap.Round),
            )
            // Bottom-right L bracket
            drawPath(
                path = Path().apply {
                    moveTo(size.width - pad, size.height - pad - len)
                    lineTo(size.width - pad, size.height - pad - 6.dp.toPx())
                    lineTo(size.width - pad - 6.dp.toPx(), size.height - pad)
                    lineTo(size.width - pad - len, size.height - pad)
                },
                color = c,
                style = Stroke(width = strokeW, cap = StrokeCap.Round),
            )
        }
    } else Modifier

    val shape = RoundedCornerShape(18.dp)
    val border = BorderStroke(
        width = 1.dp,
        brush = Brush.linearGradient(
            colors = listOf(accent.copy(alpha = 0.42f), accent.copy(alpha = 0.14f), accent.copy(alpha = 0.34f)),
        ),
    )
    val containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)

    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = shape,
            color = containerColor,
            border = border,
            modifier = modifier.then(bracketMod),
        ) {
            Column(content = content)
        }
    } else {
        Surface(
            shape = shape,
            color = containerColor,
            border = border,
            modifier = modifier.then(bracketMod),
        ) {
            Column(content = content)
        }
    }
}

@Composable
fun LiveBeaconDot(
    color: Color = MaterialTheme.colorScheme.secondary,
    size: Dp = 8.dp,
    active: Boolean = true,
) {
    if (!active) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.45f)),
        )
        return
    }

    val transition = rememberInfiniteTransition(label = "live_beacon")
    val pulseScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 2.1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_scale",
    )
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.65f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_alpha",
    )

    Box(
        modifier = Modifier.size(size * 2.1f),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = color.copy(alpha = pulseAlpha),
                radius = (size.toPx() / 2f) * pulseScale,
            )
            drawCircle(
                color = color,
                radius = size.toPx() / 2f,
            )
        }
    }
}

@Composable
fun CyberChipBadge(
    text: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
        shape = RoundedCornerShape(999.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}
