package app.aether.ui.lyrics

import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aether.core.designsystem.glass.LocalReduceMotion
import app.aether.core.designsystem.theme.Ink
import app.aether.core.designsystem.theme.Motion
import app.aether.core.designsystem.theme.Sans
import app.aether.core.designsystem.theme.Serif
import app.aether.core.lyrics.LyricsLine
import app.aether.ui.lyrics.line.LyricClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class NeedleToken(
    val id: Int,
    val text: String,
    val subText: String?,
    val startMs: Long,
    val endMs: Long,
    val seekMs: Long,
)

private val NeedleHeroStyle = TextStyle(
    fontFamily = Sans,
    fontWeight = FontWeight.Black,
    fontSize = 52.sp,
    lineHeight = 56.sp,
    letterSpacing = (-1.6).sp,
    textAlign = TextAlign.Center,
)

private val NeedleSubStyle = TextStyle(
    fontFamily = Serif,
    fontStyle = FontStyle.Italic,
    fontWeight = FontWeight.Medium,
    fontSize = 18.sp,
    lineHeight = 22.sp,
    textAlign = TextAlign.Center,
)

private const val SettleS = 0.36f
private const val PausedPollMs = 120L

@Composable
internal fun Verse(
    lines: List<LyricsLine>,
    glosses: List<String?>,
    positionNow: () -> Long,
    playing: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onFollowing: (Boolean) -> Unit = {},
    latinFirst: Boolean = false,
) {
    val reduce = LocalReduceMotion.current
    val glowing = !reduce && Build.VERSION.SDK_INT >= 31
    val rows = remember(lines) { VLine.of(lines) }
    val clock = rememberVerseClock(rows, positionNow, playing)

    LaunchedEffect(Unit) { onFollowing(true) }

    val latinRows by produceState(emptyList<VLine?>(), rows, glosses, latinFirst) {
        value = if (!latinFirst || glosses.isEmpty()) emptyList() else withContext(Dispatchers.Default) {
            val japanese = Romaniser.japanese(lines.map { it.text })
            rows.map { row ->
                glosses.getOrNull(row.origin)?.takeIf { it.isNotBlank() }?.let { whole ->
                    VLine.latin(row, whole) { Romaniser.romanise(it, japanese) }
                }
            }
        }
    }

    val tokens = remember(rows, glosses, latinRows, latinFirst) {
        buildNeedleTokens(rows, glosses, latinRows, latinFirst)
    }

    val activeIndex by remember(tokens) {
        derivedStateOf {
            if (tokens.isEmpty()) -1
            else {
                val now = clock.longValue
                val idx = tokens.indexOfLast { now >= it.startMs }
                if (idx < 0) 0 else idx
            }
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "needle_kinetic_glow")
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glowPulse",
    )
    val floatPulse by infiniteTransition.animateFloat(
        initialValue = -2.5f,
        targetValue = 2.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "floatPulse",
    )

    val density = LocalDensity.current.density

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (tokens.isNotEmpty() && activeIndex >= 0) {
            val startIdx = (activeIndex - 1).coerceAtLeast(0)
            val endIdx = (activeIndex + 3).coerceAtMost(tokens.lastIndex)

            for (index in startIdx..endIdx) {
                val token = tokens[index]
                val slotOffset = index - activeIndex // -1 = exiting front, 0 = active hero, +1..+3 = approaching from back
                val isHero = slotOffset == 0

                val targetScale = when (slotOffset) {
                    -1 -> 1.42f
                    0 -> 1.06f
                    1 -> 0.62f
                    2 -> 0.38f
                    else -> 0.22f
                }

                val targetTranslateYDp = when (slotOffset) {
                    -1 -> 92f
                    0 -> -134f
                    1 -> -228f
                    2 -> -292f
                    else -> -338f
                }

                val targetAlpha = when (slotOffset) {
                    -1 -> 0f
                    0 -> 1f
                    1 -> 0.52f
                    2 -> 0.24f
                    else -> 0f
                }

                val targetBlurDp = when (slotOffset) {
                    -1 -> 12f
                    0 -> 0f
                    1 -> 1.6f
                    2 -> 3.4f
                    else -> 5.5f
                }

                val targetRotX = when (slotOffset) {
                    -1 -> -14f
                    0 -> 0f
                    1 -> 11f
                    2 -> 19f
                    else -> 25f
                }

                // Bouncy spring-pop entrance for Needle kinetic feel
                val popSpringSpec = Motion.fluid(SettleS, 0.56f, 0.001f)
                val smoothSpec = Motion.fluid(SettleS, 0.78f, 0.001f)

                val animScale by animateFloatAsState(targetScale, popSpringSpec, label = "needleScale_${token.id}")
                val animTy by animateFloatAsState(targetTranslateYDp, popSpringSpec, label = "needleTy_${token.id}")
                val animAlpha by animateFloatAsState(targetAlpha, Motion.fluid(0.26f, 1f, 0.001f), label = "needleAlpha_${token.id}")
                val animBlur by animateFloatAsState(if (glowing) targetBlurDp else 0f, smoothSpec, label = "needleBlur_${token.id}")
                val animRotX by animateFloatAsState(if (reduce) 0f else targetRotX, popSpringSpec, label = "needleRotX_${token.id}")

                if (animAlpha > 0.01f) {
                    val activePulse = if (isHero && !reduce) glowPulse else 1f
                    val activeFloat = if (isHero && !reduce && playing) floatPulse * density else 0f

                    val heroTextStyle = if (isHero && !reduce) {
                        NeedleHeroStyle.copy(
                            shadow = Shadow(
                                color = Color.White.copy(alpha = 0.85f * activePulse),
                                offset = Offset.Zero,
                                blurRadius = 26f * activePulse,
                            )
                        )
                    } else {
                        NeedleHeroStyle
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .padding(horizontal = 24.dp)
                            .graphicsLayer {
                                scaleX = animScale
                                scaleY = animScale
                                translationY = (animTy * density) + activeFloat
                                rotationX = animRotX
                                alpha = animAlpha.coerceIn(0f, 1f)
                                cameraDistance = 14f * density
                            }
                            .then(
                                if (isHero && !reduce) {
                                    Modifier.drawBehind {
                                        val haloRadius = (size.maxDimension * 0.75f).coerceAtLeast(120f)
                                        drawCircle(
                                            brush = Brush.radialGradient(
                                                colors = listOf(
                                                    Color.White.copy(alpha = 0.24f * activePulse),
                                                    Color(0xFFD6E6FF).copy(alpha = 0.09f * activePulse),
                                                    Color.Transparent,
                                                ),
                                                center = Offset(size.width * 0.5f, size.height * 0.5f),
                                                radius = haloRadius,
                                            ),
                                            radius = haloRadius,
                                        )
                                    }
                                } else {
                                    Modifier
                                }
                            )
                            .then(
                                if (glowing && animBlur > 0.2f) {
                                    Modifier.blur(animBlur.dp, BlurredEdgeTreatment.Unbounded)
                                } else {
                                    Modifier
                                }
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                onSeek(token.seekMs)
                            },
                    ) {
                        BasicText(
                            text = token.text,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Visible,
                            style = heroTextStyle,
                            color = { Ink.White },
                        )
                        if (isHero && !token.subText.isNullOrBlank()) {
                            BasicText(
                                text = token.subText,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                style = NeedleSubStyle,
                                color = { Color.White.copy(alpha = 0.78f) },
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun buildNeedleTokens(
    rows: List<VLine>,
    glosses: List<String?>,
    latinRows: List<VLine?>,
    latinFirst: Boolean,
): List<NeedleToken> {
    val result = ArrayList<NeedleToken>(rows.size * 6)
    var idCounter = 0

    for (i in rows.indices) {
        val baseRow = rows[i]
        if (baseRow.isGap || baseRow.text.isBlank()) continue

        val latin = if (latinFirst) latinRows.getOrNull(i) else null
        val activeRow = latin ?: baseRow
        val lineSub = if (latin != null) {
            baseRow.text
        } else {
            glosses.getOrNull(baseRow.origin)?.takeIf { it.isNotBlank() }
        }

        val nextStartMs = rows.getOrNull(i + 1)?.timeMs ?: (activeRow.endMs + 1_200L)

        if (activeRow.words.isNotEmpty()) {
            for (wIdx in activeRow.words.indices) {
                val w = activeRow.words[wIdx]
                val clean = w.text.trim()
                if (clean.isEmpty()) continue
                result += NeedleToken(
                    id = idCounter++,
                    text = clean,
                    subText = if (wIdx == 0) lineSub else null,
                    startMs = w.startMs,
                    endMs = w.endMs,
                    seekMs = w.startMs,
                )
            }
        } else {
            val words = activeRow.text.split(Regex("""\s+""")).filter { it.isNotBlank() }
            if (words.isEmpty()) continue
            val rawSpan = (nextStartMs - activeRow.timeMs).coerceIn(450L, 4_200L)
            val weights = words.map { estimateSyllables(it).toFloat() }
            val totalWeight = weights.sum().coerceAtLeast(1f)

            var cursorMs = activeRow.timeMs
            for (wIdx in words.indices) {
                val sliceMs = ((weights[wIdx] / totalWeight) * rawSpan).toLong()
                val endMs = if (wIdx == words.lastIndex) activeRow.timeMs + rawSpan else cursorMs + sliceMs
                result += NeedleToken(
                    id = idCounter++,
                    text = words[wIdx],
                    subText = if (wIdx == 0) lineSub else null,
                    startMs = cursorMs,
                    endMs = maxOf(cursorMs + 110L, endMs),
                    seekMs = activeRow.timeMs,
                )
                cursorMs = endMs
            }
        }
    }
    return result
}

private fun estimateSyllables(word: String): Int {
    val clean = word.lowercase().replace(Regex("[^a-z]"), "")
    if (clean.length <= 3) return 1
    val groups = Regex("[aeiouy]{1,2}").findAll(clean).count()
    return maxOf(1, groups)
}

@Composable
private fun rememberVerseClock(key: Any, positionNow: () -> Long, playing: Boolean): MutableLongState {
    val clock = remember(key) { mutableLongStateOf(positionNow()) }
    val engine = remember(key) { LyricClock() }
    LaunchedEffect(engine, playing) {
        engine.reset()
        if (!playing) {
            while (true) {
                clock.longValue = positionNow()
                delay(PausedPollMs)
            }
        }
        while (true) {
            withFrameNanos { nanos -> clock.longValue = engine.update(nanos, positionNow(), true).toLong() }
        }
    }
    return clock
}
