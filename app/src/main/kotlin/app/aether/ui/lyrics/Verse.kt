package app.aether.ui.lyrics

import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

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
        initialValue = 0.74f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glowPulse",
    )
    val floatPulse by infiniteTransition.animateFloat(
        initialValue = -3.0f,
        targetValue = 3.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "floatPulse",
    )
    val limbKick by infiniteTransition.animateFloat(
        initialValue = -16f,
        targetValue = 18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 560, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "limbKick",
    )

    // Full-body cute 3D Muse hops from left & right alternating to carry/deliver each word
    val isEvenWord = activeIndex % 2 == 0
    val targetMuseX = when {
        activeIndex < 0 -> 0f
        isEvenWord -> -112f
        else -> 112f
    }
    val targetMuseTilt = if (isEvenWord) 11f else -11f

    val museSpring = Motion.fluid(0.40f, 0.50f, 0.001f)
    val animMuseX by animateFloatAsState(targetMuseX, museSpring, label = "museX")
    val animMuseTilt by animateFloatAsState(if (reduce) 0f else targetMuseTilt, museSpring, label = "museTilt")

    // Arc hop height as the Muse darts across between left and right
    val hopArc = (1f - (abs(animMuseX) / 112f).coerceIn(0f, 1f)) * 28f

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

            // Full-Body Cute 3D Chibi Meta-Muse Figurine delivering each word
            if (!reduce) {
                val petHoverY = if (playing) (floatPulse * 2.0f) else 0f
                val kickAngle = if (playing) limbKick else 0f
                val facingSign = if (isEvenWord) 1f else -1f

                FullBodyCute3DMuse(
                    glowPulse = glowPulse,
                    limbKick = kickAngle,
                    modifier = Modifier
                        .size(84.dp)
                        .graphicsLayer {
                            translationX = animMuseX * density
                            translationY = (-188f - hopArc + petHoverY) * density
                            rotationZ = animMuseTilt
                            scaleX = facingSign
                        },
                )
            }
        }
    }
}

@Composable
private fun FullBodyCute3DMuse(
    glowPulse: Float,
    limbKick: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.48f

        // 1. Soft 3D Ambient Stage Aura behind the whole figurine
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.26f * glowPulse),
                    Color(0xFFC4DEFF).copy(alpha = 0.11f * glowPulse),
                    Color.Transparent,
                ),
                center = Offset(cx, h * 0.50f),
                radius = w * 0.52f,
            ),
            radius = w * 0.52f,
            center = Offset(cx, h * 0.50f),
        )

        // 2. Soft 3D Ground/Floating Drop Shadow beneath feet
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF0A1224).copy(alpha = 0.52f),
                    Color.Transparent,
                ),
                center = Offset(cx, h * 0.92f),
                radius = w * 0.26f,
            ),
            topLeft = Offset(cx - w * 0.24f, h * 0.87f),
            size = Size(w * 0.48f, h * 0.09f),
        )

        // 3. Cute Plump 3D Tail curving behind the body
        val tailPath = Path().apply {
            moveTo(cx - w * 0.10f, h * 0.72f)
            cubicTo(
                cx - w * 0.36f, h * 0.70f,
                cx - w * 0.40f, h * 0.48f,
                cx - w * 0.24f, h * 0.46f,
            )
            cubicTo(
                cx - w * 0.16f, h * 0.46f,
                cx - w * 0.22f, h * 0.62f,
                cx - w * 0.08f, h * 0.66f,
            )
            close()
        }
        drawPath(
            path = tailPath,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White,
                    Color(0xFFAEC8EC),
                    Color(0xFF708CB8),
                ),
                start = Offset(cx - w * 0.34f, h * 0.46f),
                end = Offset(cx - w * 0.10f, h * 0.72f),
            ),
        )

        // 4. Back Arm (3D Capsule reaching forward toward the word)
        rotate(degrees = -18f - limbKick * 0.45f, pivot = Offset(cx + w * 0.08f, h * 0.56f)) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFD5E4FA), Color(0xFF7C97C2)),
                ),
                topLeft = Offset(cx + w * 0.05f, h * 0.52f),
                size = Size(w * 0.22f, h * 0.09f),
                cornerRadius = CornerRadius(14f, 14f),
            )
        }

        // 5. Cute Stubby 3D Legs (kicking happily in the air)
        // Back leg
        rotate(degrees = 16f - limbKick * 0.6f, pivot = Offset(cx - w * 0.05f, h * 0.75f)) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFD8E6FC), Color(0xFF7D98C4)),
                ),
                topLeft = Offset(cx - w * 0.10f, h * 0.73f),
                size = Size(w * 0.11f, h * 0.15f),
                cornerRadius = CornerRadius(18f, 18f),
            )
        }
        // Front leg
        rotate(degrees = -14f + limbKick * 0.6f, pivot = Offset(cx + w * 0.05f, h * 0.75f)) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White, Color(0xFF9EB9E2)),
                ),
                topLeft = Offset(cx + w * 0.00f, h * 0.73f),
                size = Size(w * 0.11f, h * 0.15f),
                cornerRadius = CornerRadius(18f, 18f),
            )
        }

        // 6. Full-Body Plump Chibi 3D Torso (Pear-shaped Pixar figurine shading)
        val bodyCenter = Offset(cx, h * 0.64f)
        val bodyRadius = w * 0.175f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White,
                    Color(0xFFEAF2FF),
                    Color(0xFF9BB7E0),
                    Color(0xFF5D77A3),
                ),
                center = Offset(cx + bodyRadius * 0.22f, bodyCenter.y - bodyRadius * 0.28f),
                radius = bodyRadius * 1.45f,
            ),
            radius = bodyRadius,
            center = bodyCenter,
        )
        // Glowing heart/music core emblem on chest
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF9BE7FF),
                    Color(0xFF4CA8FF).copy(alpha = 0.6f),
                    Color.Transparent,
                ),
                center = Offset(cx + bodyRadius * 0.35f, bodyCenter.y),
                radius = bodyRadius * 0.42f,
            ),
            radius = bodyRadius * 0.36f,
            center = Offset(cx + bodyRadius * 0.35f, bodyCenter.y),
        )

        // 7. Front Arm (3D porcelain arm reaching out to present/deliver the word!)
        rotate(degrees = -26f + limbKick * 0.35f, pivot = Offset(cx - w * 0.02f, h * 0.57f)) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White, Color(0xFF96B2DC)),
                ),
                topLeft = Offset(cx - w * 0.02f, h * 0.53f),
                size = Size(w * 0.25f, h * 0.095f),
                cornerRadius = CornerRadius(16f, 16f),
            )
            // Tiny glowing magic spark at the tip of its hand
            drawCircle(
                color = Color.White.copy(alpha = 0.95f * glowPulse),
                radius = 3.2.dp.toPx(),
                center = Offset(cx + w * 0.25f, h * 0.575f),
            )
        }

        // 8. Cute 3D Sculpted Cat/Muse Ears on top of head
        val headCenter = Offset(cx, h * 0.34f)
        val headRadius = w * 0.245f

        val backEar = Path().apply {
            moveTo(cx - headRadius * 0.55f, headCenter.y - headRadius * 0.58f)
            lineTo(cx - headRadius * 0.72f, headCenter.y - headRadius * 1.32f)
            lineTo(cx - headRadius * 0.12f, headCenter.y - headRadius * 0.85f)
            close()
        }
        drawPath(
            path = backEar,
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFFE6F0FF), Color(0xFF839EC9)),
            ),
        )

        val frontEar = Path().apply {
            moveTo(cx + headRadius * 0.05f, headCenter.y - headRadius * 0.82f)
            lineTo(cx + headRadius * 0.45f, headCenter.y - headRadius * 1.36f)
            lineTo(cx + headRadius * 0.62f, headCenter.y - headRadius * 0.56f)
            close()
        }
        drawPath(
            path = frontEar,
            brush = Brush.verticalGradient(
                colors = listOf(Color.White, Color(0xFFB8D0F5)),
            ),
        )
        // Soft pink inner ear blush
        val innerEar = Path().apply {
            moveTo(cx + headRadius * 0.16f, headCenter.y - headRadius * 0.80f)
            lineTo(cx + headRadius * 0.40f, headCenter.y - headRadius * 1.16f)
            lineTo(cx + headRadius * 0.50f, headCenter.y - headRadius * 0.66f)
            close()
        }
        drawPath(
            path = innerEar,
            color = Color(0xFFFFB5D0).copy(alpha = 0.72f),
        )

        // 9. Oversized Cute Chibi 3D Head (Glossy porcelain 3D shading + ambient neck shadow)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White,
                    Color(0xFFF2F7FF),
                    Color(0xFFA7C1E8),
                    Color(0xFF627CA8),
                ),
                center = Offset(cx + headRadius * 0.25f, headCenter.y - headRadius * 0.30f),
                radius = headRadius * 1.38f,
            ),
            radius = headRadius,
            center = headCenter,
        )

        // Top-left 3D studio rim specular highlight on forehead
        drawOval(
            color = Color.White.copy(alpha = 0.82f),
            topLeft = Offset(cx - headRadius * 0.42f, headCenter.y - headRadius * 0.68f),
            size = Size(headRadius * 0.46f, headRadius * 0.22f),
        )

        // 10. Big Glossy Pixar/Muse Eyes with Dual Catchlights & Rosy Cheeks
        // Front Eye
        val frontEye = Offset(cx + headRadius * 0.44f, headCenter.y + headRadius * 0.06f)
        drawOval(
            color = Color(0xFF0E1626),
            topLeft = Offset(frontEye.x - headRadius * 0.15f, frontEye.y - headRadius * 0.21f),
            size = Size(headRadius * 0.30f, headRadius * 0.42f),
        )
        // Primary & secondary glossy eye catchlights
        drawCircle(
            color = Color.White,
            radius = headRadius * 0.085f,
            center = Offset(frontEye.x + headRadius * 0.05f, frontEye.y - headRadius * 0.08f),
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.85f),
            radius = headRadius * 0.042f,
            center = Offset(frontEye.x - headRadius * 0.04f, frontEye.y + headRadius * 0.09f),
        )

        // Far Eye (slightly smaller for 3/4 3D perspective)
        val backEye = Offset(cx + headRadius * 0.02f, headCenter.y + headRadius * 0.06f)
        drawOval(
            color = Color(0xFF0E1626),
            topLeft = Offset(backEye.x - headRadius * 0.12f, backEye.y - headRadius * 0.19f),
            size = Size(headRadius * 0.24f, headRadius * 0.38f),
        )
        drawCircle(
            color = Color.White,
            radius = headRadius * 0.07f,
            center = Offset(backEye.x + headRadius * 0.04f, backEye.y - headRadius * 0.07f),
        )

        // Cute Rosy 3D Cheek Blush
        drawOval(
            color = Color(0xFFFF8FB8).copy(alpha = 0.55f),
            topLeft = Offset(cx + headRadius * 0.36f, headCenter.y + headRadius * 0.26f),
            size = Size(headRadius * 0.28f, headRadius * 0.15f),
        )
        drawOval(
            color = Color(0xFFFF8FB8).copy(alpha = 0.42f),
            topLeft = Offset(cx - headRadius * 0.10f, headCenter.y + headRadius * 0.26f),
            size = Size(headRadius * 0.24f, headRadius * 0.14f),
        )

        // Tiny cute 'w' smile
        val mouthPath = Path().apply {
            moveTo(cx + headRadius * 0.18f, headCenter.y + headRadius * 0.28f)
            quadraticTo(
                cx + headRadius * 0.24f, headCenter.y + headRadius * 0.36f,
                cx + headRadius * 0.29f, headCenter.y + headRadius * 0.28f,
            )
            quadraticTo(
                cx + headRadius * 0.34f, headCenter.y + headRadius * 0.36f,
                cx + headRadius * 0.40f, headCenter.y + headRadius * 0.28f,
            )
        }
        drawPath(
            path = mouthPath,
            color = Color(0xFF33476B),
            style = Stroke(width = 2.2f, cap = StrokeCap.Round),
        )

        // 11. Sleek 3D Meta-Muse Headphones Cup on side of head with glowing cyan LED ring
        val cupCenter = Offset(cx - headRadius * 0.32f, headCenter.y + headRadius * 0.04f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF4B628A), Color(0xFF1D293E)),
                center = cupCenter,
                radius = headRadius * 0.36f,
            ),
            radius = headRadius * 0.34f,
            center = cupCenter,
        )
        drawCircle(
            color = Color(0xFF8BE4FF).copy(alpha = 0.85f * glowPulse),
            radius = headRadius * 0.22f,
            center = cupCenter,
            style = Stroke(width = 2.5f),
        )

        // 12. Orbiting Musical Sparkle Particles around the Muse's outstretched hand
        val orbitAngle = glowPulse * 4.2f
        val spark1 = Offset(
            cx + w * 0.28f + cos(orbitAngle) * 8f,
            h * 0.54f + sin(orbitAngle) * 8f,
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.92f * glowPulse),
            radius = 2.5.dp.toPx(),
            center = spark1,
        )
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
