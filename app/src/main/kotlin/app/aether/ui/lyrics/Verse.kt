package app.aether.ui.lyrics

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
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
import kotlinx.coroutines.launch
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

    // Heavy Lift & Slam Physics triggered each time activeIndex changes
    val dropProgress = remember { Animatable(1f) }
    val impactSquash = remember { Animatable(0f) }
    val shockwaveAlpha = remember { Animatable(0f) }

    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0 && !reduce) {
            dropProgress.snapTo(0f)
            impactSquash.snapTo(0f)
            shockwaveAlpha.snapTo(0f)

            // 1. Plush Muse drops down carrying the heavy word
            dropProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 165, easing = FastOutSlowInEasing)
            )

            // 2. Heavy landing thud & shockwave ring on placement
            launch {
                shockwaveAlpha.snapTo(1f)
                shockwaveAlpha.animateTo(0f, animationSpec = tween(durationMillis = 420))
            }
            impactSquash.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 65)
            )
            impactSquash.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
        } else {
            dropProgress.snapTo(1f)
            impactSquash.snapTo(0f)
            shockwaveAlpha.snapTo(0f)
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
        initialValue = -2.0f,
        targetValue = 2.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "floatPulse",
    )
    val effortShake by infiniteTransition.animateFloat(
        initialValue = -1.8f,
        targetValue = 1.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 170, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "effortShake",
    )

    val isEvenWord = activeIndex % 2 == 0
    val targetMuseX = when {
        activeIndex < 0 -> 0f
        isEvenWord -> -54f
        else -> 54f
    }
    val animMuseX by animateFloatAsState(
        targetValue = targetMuseX,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "museX"
    )

    val density = LocalDensity.current.density

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (tokens.isNotEmpty() && activeIndex >= 0) {
            val startIdx = (activeIndex - 1).coerceAtLeast(0)
            val endIdx = (activeIndex + 3).coerceAtMost(tokens.lastIndex)

            // Impact shockwave ring under the newly placed heavy word
            if (!reduce && shockwaveAlpha.value > 0.01f) {
                val ringRadius = (48f + (1f - shockwaveAlpha.value) * 145f) * density
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { translationY = -126f * density }
                ) {
                    val center = Offset(size.width * 0.5f, size.height)
                    drawOval(
                        color = Color.White.copy(alpha = 0.45f * shockwaveAlpha.value),
                        topLeft = Offset(center.x - ringRadius, center.y - ringRadius * 0.24f),
                        size = Size(ringRadius * 2f, ringRadius * 0.48f),
                        style = Stroke(width = 3.dp.toPx() * shockwaveAlpha.value)
                    )
                }
            }

            // BIG Plush Hooded Muse Mascot standing behind & slamming each heavy word into place
            if (!reduce) {
                val isCarrying = dropProgress.value < 0.98f
                val shakeX = if (isCarrying && playing) effortShake else 0f
                val dropHeightY = (1f - dropProgress.value) * -175f
                val squatOffsetY = impactSquash.value * 20f
                val hoverY = if (!isCarrying && playing) floatPulse * 2.2f else 0f

                val museSquashX = 1f + impactSquash.value * 0.18f
                val museSquashY = 1f - impactSquash.value * 0.24f

                BigPlushMusePlacer(
                    glowPulse = glowPulse,
                    isCarrying = isCarrying,
                    impactSquash = impactSquash.value,
                    leanRight = isEvenWord,
                    modifier = Modifier
                        .size(148.dp)
                        .graphicsLayer {
                            translationX = (animMuseX + shakeX) * density
                            translationY = (-196f + dropHeightY + squatOffsetY + hoverY) * density
                            scaleX = museSquashX
                            scaleY = museSquashY
                            rotationZ = if (isCarrying) (if (isEvenWord) 9f else -9f) else (if (isEvenWord) 3f else -3f)
                        },
                )
            }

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

                val popSpringSpec = Motion.fluid(SettleS, 0.58f, 0.001f)
                val smoothSpec = Motion.fluid(SettleS, 0.78f, 0.001f)

                val animScale by animateFloatAsState(targetScale, popSpringSpec, label = "needleScale_${token.id}")
                val animTy by animateFloatAsState(targetTranslateYDp, popSpringSpec, label = "needleTy_${token.id}")
                val animAlpha by animateFloatAsState(targetAlpha, Motion.fluid(0.26f, 1f, 0.001f), label = "needleAlpha_${token.id}")
                val animBlur by animateFloatAsState(if (glowing) targetBlurDp else 0f, smoothSpec, label = "needleBlur_${token.id}")
                val animRotX by animateFloatAsState(if (reduce) 0f else targetRotX, popSpringSpec, label = "needleRotX_${token.id}")

                if (animAlpha > 0.01f) {
                    val activePulse = if (isHero && !reduce) glowPulse else 1f
                    val activeFloat = if (isHero && !reduce && playing) floatPulse * density else 0f

                    val dropOffsetY = if (isHero && !reduce) {
                        (1f - dropProgress.value) * -175f * density
                    } else 0f

                    val heavyScaleX = if (isHero && !reduce) {
                        animScale * (1f + impactSquash.value * 0.16f)
                    } else animScale

                    val heavyScaleY = if (isHero && !reduce) {
                        animScale * (1f - impactSquash.value * 0.22f)
                    } else animScale

                    val heavyTiltZ = if (isHero && !reduce) {
                        (1f - dropProgress.value) * (if (isEvenWord) -8f else 8f)
                    } else 0f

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
                                scaleX = heavyScaleX
                                scaleY = heavyScaleY
                                translationY = (animTy * density) + activeFloat + dropOffsetY +
                                        (if (isHero && !reduce) impactSquash.value * 12f * density else 0f)
                                rotationX = animRotX
                                rotationZ = heavyTiltZ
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

@Composable
private fun BigPlushMusePlacer(
    glowPulse: Float,
    isCarrying: Boolean,
    impactSquash: Float,
    leanRight: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f

        // Warm oatmeal / beige plush palette matching the Meta-Muse reference
        val plushHighlight = Color(0xFFF5E6D0)
        val plushMid = Color(0xFFDDC3A1)
        val plushShadow = Color(0xFFAE8E6A)
        val plushDeep = Color(0xFF8C6E4D)

        // 1. Soft Ambient Glow Aura behind the plush character
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFF2DF).copy(alpha = 0.28f * glowPulse),
                    Color(0xFFE5C9A3).copy(alpha = 0.12f * glowPulse),
                    Color.Transparent,
                ),
                center = Offset(cx, h * 0.48f),
                radius = w * 0.52f,
            ),
            radius = w * 0.52f,
            center = Offset(cx, h * 0.48f),
        )

        // 2. Ground Contact Shadow (widens on heavy word impact!)
        val shadowExpand = 1f + impactSquash * 0.34f
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF0A0806).copy(alpha = 0.62f),
                    Color.Transparent,
                ),
                center = Offset(cx, h * 0.93f),
                radius = w * 0.32f * shadowExpand,
            ),
            topLeft = Offset(cx - w * 0.30f * shadowExpand, h * 0.87f),
            size = Size(w * 0.60f * shadowExpand, h * 0.11f),
        )

        // 3. Stubby Little Plush Legs (left & right, bracing outward on heavy slam)
        val legSpread = impactSquash * 14f
        // Left stubby leg
        rotate(degrees = 6f + legSpread, pivot = Offset(cx - w * 0.13f, h * 0.78f)) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(plushMid, plushShadow, plushDeep),
                ),
                topLeft = Offset(cx - w * 0.21f, h * 0.75f),
                size = Size(w * 0.16f, h * 0.16f),
                cornerRadius = CornerRadius(24f, 24f),
            )
        }
        // Right stubby leg
        rotate(degrees = -6f - legSpread, pivot = Offset(cx + w * 0.13f, h * 0.78f)) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(plushMid, plushShadow, plushDeep),
                ),
                topLeft = Offset(cx + w * 0.05f, h * 0.75f),
                size = Size(w * 0.16f, h * 0.16f),
                cornerRadius = CornerRadius(24f, 24f),
            )
        }

        // 4. Pear-Shaped Hooded Plush Body (smooth continuous silhouette from rounded head down to wide belly)
        val bodyPath = Path().apply {
            // Top center of rounded hood
            moveTo(cx, h * 0.08f)
            // Right side of hood curving gently into wide chubby torso
            cubicTo(
                cx + w * 0.24f, h * 0.08f,
                cx + w * 0.27f, h * 0.28f,
                cx + w * 0.29f, h * 0.42f,
            )
            cubicTo(
                cx + w * 0.34f, h * 0.58f,
                cx + w * 0.34f, h * 0.76f,
                cx + w * 0.22f, h * 0.81f,
            )
            // Bottom belly curve
            cubicTo(
                cx + w * 0.10f, h * 0.84f,
                cx - w * 0.10f, h * 0.84f,
                cx - w * 0.22f, h * 0.81f,
            )
            // Left side curving back up to top of hood
            cubicTo(
                cx - w * 0.34f, h * 0.76f,
                cx - w * 0.34f, h * 0.58f,
                cx - w * 0.29f, h * 0.42f,
            )
            cubicTo(
                cx - w * 0.27f, h * 0.28f,
                cx - w * 0.24f, h * 0.08f,
                cx, h * 0.08f,
            )
            close()
        }

        drawPath(
            path = bodyPath,
            brush = Brush.radialGradient(
                colors = listOf(
                    plushHighlight,
                    plushMid,
                    plushShadow,
                    plushDeep,
                ),
                center = Offset(cx - w * 0.06f, h * 0.35f),
                radius = h * 0.68f,
            ),
        )

        // Subtle fuzzy plush rim highlight along top-left edge
        drawPath(
            path = bodyPath,
            color = Color(0xFFFFF8EE).copy(alpha = 0.45f),
            style = Stroke(width = 2.2.dp.toPx()),
        )

        // 5. Chubby Plush Arms (lifted forward when carrying/placing heavy word, relaxed at sides after)
        val leftArmAngle = if (isCarrying) -38f else 18f
        val rightArmAngle = if (isCarrying) 38f else -18f

        // Left chubby plush arm
        rotate(degrees = leftArmAngle, pivot = Offset(cx - w * 0.25f, h * 0.48f)) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(plushHighlight, plushMid, plushShadow),
                ),
                topLeft = Offset(cx - w * 0.37f, h * 0.45f),
                size = Size(w * 0.15f, h * 0.28f),
                cornerRadius = CornerRadius(26f, 26f),
            )
        }
        // Right chubby plush arm
        rotate(degrees = rightArmAngle, pivot = Offset(cx + w * 0.25f, h * 0.48f)) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(plushHighlight, plushMid, plushShadow),
                ),
                topLeft = Offset(cx + w * 0.22f, h * 0.45f),
                size = Size(w * 0.15f, h * 0.28f),
                cornerRadius = CornerRadius(26f, 26f),
            )
        }

        // 6. Recessed Rounded Cream Face Opening inside the Hood
        val faceLeft = cx - w * 0.195f
        val faceTop = h * 0.175f
        val faceW = w * 0.39f
        val faceH = h * 0.255f

        // Inner hood shadow rim around the face opening for 3D plush depth
        drawRoundRect(
            color = Color(0xFF7D6040).copy(alpha = 0.55f),
            topLeft = Offset(faceLeft - 2.dp.toPx(), faceTop - 2.dp.toPx()),
            size = Size(faceW + 4.dp.toPx(), faceH + 4.dp.toPx()),
            cornerRadius = CornerRadius(faceH * 0.48f, faceH * 0.48f),
        )

        // Warm creamy skin face pad
        drawRoundRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFF4E4),
                    Color(0xFFF6DFC1),
                    Color(0xFFE0BE96),
                ),
                center = Offset(cx, faceTop + faceH * 0.42f),
                radius = faceW * 0.68f,
            ),
            topLeft = Offset(faceLeft, faceTop),
            size = Size(faceW, faceH),
            cornerRadius = CornerRadius(faceH * 0.46f, faceH * 0.46f),
        )

        // 7. Rosy Coral-Peach Cheek Blush (just like the reference image)
        val cheekY = faceTop + faceH * 0.62f
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFE87A6B).copy(alpha = 0.62f),
                    Color(0xFFE87A6B).copy(alpha = 0f),
                ),
                center = Offset(cx - faceW * 0.28f, cheekY),
                radius = faceW * 0.18f,
            ),
            topLeft = Offset(cx - faceW * 0.44f, cheekY - faceH * 0.14f),
            size = Size(faceW * 0.32f, faceH * 0.28f),
        )
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFE87A6B).copy(alpha = 0.62f),
                    Color(0xFFE87A6B).copy(alpha = 0f),
                ),
                center = Offset(cx + faceW * 0.28f, cheekY),
                radius = faceW * 0.18f,
            ),
            topLeft = Offset(cx + faceW * 0.12f, cheekY - faceH * 0.14f),
            size = Size(faceW * 0.32f, faceH * 0.28f),
        )

        // 8. Wide-Set Glossy Black Dot Eyes with Crisp White Catchlights + Tiny U-Smile
        val lookShiftX = if (leanRight) 2.5f else -2.5f
        val eyeY = faceTop + faceH * 0.46f
        val leftEyeCenter = Offset(cx - faceW * 0.24f + lookShiftX, eyeY)
        val rightEyeCenter = Offset(cx + faceW * 0.24f + lookShiftX, eyeY)
        val eyeRadius = faceW * 0.068f

        // Left glossy black dot eye
        drawCircle(
            color = Color(0xFF14110E),
            radius = eyeRadius,
            center = leftEyeCenter,
        )
        drawCircle(
            color = Color.White,
            radius = eyeRadius * 0.36f,
            center = Offset(leftEyeCenter.x - eyeRadius * 0.30f, leftEyeCenter.y - eyeRadius * 0.32f),
        )

        // Right glossy black dot eye
        drawCircle(
            color = Color(0xFF14110E),
            radius = eyeRadius,
            center = rightEyeCenter,
        )
        drawCircle(
            color = Color.White,
            radius = eyeRadius * 0.36f,
            center = Offset(rightEyeCenter.x - eyeRadius * 0.30f, rightEyeCenter.y - eyeRadius * 0.32f),
        )

        // Cute tiny curved U-smile right between the cheeks
        val smileY = faceTop + faceH * 0.56f
        val smileWidth = faceW * 0.13f
        val smilePath = Path().apply {
            moveTo(cx - smileWidth * 0.5f + lookShiftX, smileY)
            quadraticTo(
                cx + lookShiftX, smileY + faceH * 0.13f,
                cx + smileWidth * 0.5f + lookShiftX, smileY,
            )
        }
        drawPath(
            path = smilePath,
            color = Color(0xFF1A1512),
            style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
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
