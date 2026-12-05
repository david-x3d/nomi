package com.nomi.app.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import com.nomi.app.ui.theme.animationsAreDisabled

private const val RevealMillis = 1_100
private const val InkMillis = 380
private const val FeatherPixels = 1.5f
private const val FeatherSteps = 3

private val LightInk = listOf(Color(0xFF8A2EDB), Color(0xFFF06BB8), Color(0xFFE07A2E), Color(0xFF6B38F0))
private val DarkInk = listOf(Color(0xFFC28AFF), Color(0xFFFFB86B), Color.White, Color(0xFFE09EFF))

/** Replaces two independently laid-out strings in the same three-line text block. */
@Composable
internal fun AmySummaryWipe(
    original: String,
    summary: String,
    reveal: Boolean,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    ink: Color = MaterialTheme.colorScheme.onSurface,
    dark: Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f,
    onFinished: () -> Unit = {},
) {
    val reduceMotion = animationsAreDisabled()
    val onFinish = rememberUpdatedState(onFinished)
    val progress = remember(original, summary) { Animatable(0f) }
    val inkBlend = remember(original, summary) { Animatable(0f) }
    LaunchedEffect(original, summary, reveal, reduceMotion) {
        if (!reveal) {
            progress.snapTo(0f)
            inkBlend.snapTo(0f)
        } else {
            if (reduceMotion || original == summary) {
                progress.snapTo(1f)
                inkBlend.snapTo(1f)
            } else {
                progress.snapTo(0f)
                inkBlend.snapTo(0f)
                progress.animateTo(1f, tween(RevealMillis, easing = FastOutSlowInEasing))
                inkBlend.animateTo(1f, tween(InkMillis, easing = LinearEasing))
            }
            onFinish.value()
        }
    }

    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val palette = if (dark) DarkInk else LightInk
    val accessibleText = remember(original, summary, reveal) {
        AnnotatedString(if (reveal) summary else original)
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widthPx = if (constraints.hasBoundedWidth) constraints.maxWidth else Constraints.Infinity
        val textConstraints = Constraints(maxWidth = widthPx)
        val oldLayout = measurer.measure(original, style, maxLines = 3, overflow = TextOverflow.Ellipsis, constraints = textConstraints)
        val newLayout = measurer.measure(summary, style, maxLines = 3, overflow = TextOverflow.Ellipsis, constraints = textConstraints)
        val height = with(density) { maxOf(oldLayout.size.height, newLayout.size.height).toDp() }
        val brushWidth = maxOf(oldLayout.size.width, newLayout.size.width).toFloat().coerceAtLeast(1f)
        val gradient = remember(palette, brushWidth) { inkGradient(palette, brushWidth) }

        Box(
            Modifier.fillMaxWidth().height(height)
                .clearAndSetSemantics { text = accessibleText }
                .drawWithContent {
                    val position = if (reduceMotion && reveal) 1f else if (reveal) progress.value else 0f
                    val blend = if (reduceMotion && reveal) 1f else inkBlend.value
                    when {
                        position == 0f -> drawText(oldLayout, color = ink, alpha = 1f)
                        position == 1f && blend == 1f -> drawText(newLayout, color = ink, alpha = 1f)
                        position == 1f -> {
                            val fill = if (blend == 0f) gradient else {
                                inkGradient(palette.map { lerp(it, ink, blend) }, brushWidth)
                            }
                            drawText(newLayout, brush = fill, alpha = 1f)
                        }
                        else -> {
                            // Let the entire sentence fade before the final letters disappear.
                            // The incoming ink still reveals left to right with a feathered edge.
                            val oldAlpha = 1f - (position / 0.60f).coerceIn(0f, 1f)
                            val newAlpha = ((position - 0.08f) / 0.64f).coerceIn(0f, 1f)
                            if (oldAlpha > 0f) drawText(oldLayout, color = ink, alpha = oldAlpha)
                            if (newAlpha > 0f) {
                                drawFeatheredReveal(size.width * position) { coverage ->
                                    drawText(newLayout, brush = gradient, alpha = newAlpha * coverage)
                                }
                            }
                        }
                    }
                },
        )
    }
}

private fun inkGradient(colors: List<Color>, width: Float): Brush = Brush.horizontalGradient(
    0f to colors[0], 0.32f to colors[1], 0.62f to colors[2], 1f to colors[3],
    startX = 0f,
    endX = width,
)

/** The solid part of the reveal uses one glyph pass; only the narrow edge is feathered. */
private inline fun DrawScope.drawFeatheredReveal(
    revealX: Float,
    drawGlyphs: DrawScope.(alpha: Float) -> Unit,
) {
    val left = (revealX - FeatherPixels / 2f).coerceIn(0f, size.width)
    val right = (revealX + FeatherPixels / 2f).coerceIn(0f, size.width)
    if (left > 0f) clipRect(right = left) { drawGlyphs(1f) }
    val step = (right - left) / FeatherSteps
    repeat(FeatherSteps) { index ->
        val start = left + index * step
        val coverage = 1f - (index + 0.5f) / FeatherSteps
        clipRect(left = start, right = start + step) { drawGlyphs(coverage) }
    }
}
