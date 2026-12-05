package app.aether.ui.lyrics

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aether.model.LyricLine
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VerseLyrics(
    lines: List<LyricLine>,
    currentTimeMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val density = LocalDensity.current.density

    val activeLineIndex = remember(lines, currentTimeMs) {
        val idx = lines.indexOfLast { it.startTimeMs <= currentTimeMs }
        if (idx >= 0) idx else 0
    }

    LaunchedEffect(activeLineIndex) {
        if (lines.isNotEmpty() && activeLineIndex in lines.indices) {
            listState.animateScrollToItem(
                index = (activeLineIndex - 1).coerceAtLeast(0),
                scrollOffset = 0
            )
        }
    }

    // Continuous subtle floating kinetic pulse for active lyrics
    val infiniteTransition = rememberInfiniteTransition(label = "needle_kinetic_wave")
    val floatPulse by infiniteTransition.animateFloat(
        initialValue = -2.5f,
        targetValue = 2.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "float_pulse"
    )
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_pulse"
    )

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 140.dp, bottom = 260.dp, start = 22.dp, end = 22.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp)
    ) {
        itemsIndexed(lines, key = { index, line -> "${line.startTimeMs}_$index" }) { index, line ->
            val distance = index - activeLineIndex
            val absDistance = abs(distance)
            val isActiveLine = index == activeLineIndex
            val isPastLine = index < activeLineIndex

            val nextLineStart = lines.getOrNull(index + 1)?.startTimeMs
                ?: (line.startTimeMs + 3500L)
            val lineDuration = (nextLineStart - line.startTimeMs).coerceAtLeast(450L)
            val lineProgress = if (isActiveLine) {
                ((currentTimeMs - line.startTimeMs).toFloat() / lineDuration.toFloat()).coerceIn(0f, 1f)
            } else if (isPastLine) {
                1f
            } else {
                0f
            }

            // 3D depth, tilt, scale & atmospheric blur per line
            val targetScale = when {
                isActiveLine -> 1.04f
                absDistance == 1 -> 0.90f
                absDistance == 2 -> 0.82f
                else -> 0.76f
            }
            val targetAlpha = when {
                isActiveLine -> 1.0f
                absDistance == 1 -> 0.44f
                absDistance == 2 -> 0.22f
                else -> 0.10f
            }
            val targetRotationX = when {
                isActiveLine -> 0f
                distance < 0 -> 18f
                else -> -18f
            }
            val blurRadius = when {
                isActiveLine -> 0.dp
                absDistance == 1 -> 1.5.dp
                absDistance == 2 -> 3.5.dp
                else -> 5.dp
            }

            val animatedScale by animateFloatAsState(
                targetValue = targetScale,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessLow
                ),
                label = "line_scale"
            )
            val animatedAlpha by animateFloatAsState(
                targetValue = targetAlpha,
                animationSpec = tween(durationMillis = 320),
                label = "line_alpha"
            )
            val animatedRotationX by animateFloatAsState(
                targetValue = targetRotationX,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                ),
                label = "line_rot_x"
            )

            val words = remember(line.text) {
                line.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSeek(line.startTimeMs) }
                    .graphicsLayer {
                        scaleX = animatedScale
                        scaleY = animatedScale
                        alpha = animatedAlpha
                        rotationX = animatedRotationX
                        cameraDistance = 14f * density
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                        if (isActiveLine) {
                            translationY = floatPulse
                        }
                    }
                    .then(
                        if (isActiveLine) {
                            Modifier.drawBehind {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = 0.16f * glowPulse),
                                            Color(0xFFD8E6FF).copy(alpha = 0.06f * glowPulse),
                                            Color.Transparent
                                        ),
                                        center = Offset(size.width * 0.5f, size.height * 0.5f),
                                        radius = size.maxDimension * 0.65f
                                    ),
                                    radius = size.maxDimension * 0.65f
                                )
                            }
                        } else {
                            Modifier
                        }
                    )
                    .blur(blurRadius)
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                if (words.isEmpty()) {
                    Text(
                        text = "• • •",
                        color = Color.White.copy(alpha = if (isActiveLine) 0.85f else 0.3f),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(
                            space = 9.dp,
                            alignment = Alignment.CenterHorizontally
                        ),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        words.forEachIndexed { wordIndex, word ->
                            val wordProgressThreshold =
                                wordIndex.toFloat() / words.size.coerceAtLeast(1).toFloat()
                            val nextWordThreshold =
                                (wordIndex + 1).toFloat() / words.size.coerceAtLeast(1).toFloat()

                            val isWordActive = isActiveLine &&
                                    lineProgress >= wordProgressThreshold &&
                                    lineProgress < nextWordThreshold
                            val isWordSung = isPastLine ||
                                    (isActiveLine && lineProgress >= nextWordThreshold)

                            // Spring pop + upward lift when word triggers
                            val wordPopScale by animateFloatAsState(
                                targetValue = when {
                                    isWordActive -> 1.16f
                                    isWordSung -> 1.0f
                                    else -> 0.92f
                                },
                                animationSpec = spring(
                                    dampingRatio = 0.48f,
                                    stiffness = Spring.StiffnessMediumLow
                                ),
                                label = "word_pop"
                            )
                            val wordLiftY by animateFloatAsState(
                                targetValue = when {
                                    isWordActive -> -5f
                                    isWordSung -> 0f
                                    else -> 4f
                                },
                                animationSpec = spring(
                                    dampingRatio = 0.55f,
                                    stiffness = Spring.StiffnessMediumLow
                                ),
                                label = "word_lift"
                            )
                            val wordAlpha by animateFloatAsState(
                                targetValue = when {
                                    isWordActive -> 1.0f
                                    isWordSung -> 0.92f
                                    isActiveLine -> 0.38f
                                    else -> 0.70f
                                },
                                animationSpec = tween(durationMillis = 180),
                                label = "word_alpha"
                            )

                            val glowShadow = if (isWordActive) {
                                Shadow(
                                    color = Color.White.copy(alpha = 0.95f),
                                    offset = Offset.Zero,
                                    blurRadius = 28f * glowPulse
                                )
                            } else if (isWordSung && isActiveLine) {
                                Shadow(
                                    color = Color.White.copy(alpha = 0.45f),
                                    offset = Offset.Zero,
                                    blurRadius = 12f
                                )
                            } else {
                                Shadow.None
                            }

                            Text(
                                text = word,
                                style = TextStyle(
                                    color = Color.White.copy(alpha = wordAlpha),
                                    fontSize = if (isActiveLine) 30.sp else 25.sp,
                                    fontWeight = if (isWordActive || isWordSung) {
                                        FontWeight.ExtraBold
                                    } else {
                                        FontWeight.SemiBold
                                    },
                                    letterSpacing = (-0.4).sp,
                                    shadow = glowShadow
                                ),
                                modifier = Modifier.graphicsLayer {
                                    scaleX = wordPopScale
                                    scaleY = wordPopScale
                                    translationY = wordLiftY
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
