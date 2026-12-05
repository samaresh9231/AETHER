package app.aether.ui.lyrics

import android.os.Build
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aether.core.designsystem.glass.LocalReduceMotion
import app.aether.core.designsystem.theme.Sans
import app.aether.core.lyrics.LyricsLine
import app.aether.ui.lyrics.line.LyricClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class BubbleKind {
    OUTGOING_BLUE,
    INCOMING_DARK,
    MAPS_CARD,
}

private data class ChatWordSlice(
    val word: String,
    val startMs: Long,
    val endMs: Long,
)

private data class ChatLyricItem(
    val id: Int,
    val text: String,
    val subText: String?,
    val startMs: Long,
    val endMs: Long,
    val kind: BubbleKind,
    val words: List<ChatWordSlice>,
)

private val BubbleWordStyle = TextStyle(
    fontFamily = Sans,
    fontWeight = FontWeight.Medium,
    fontSize = 18.sp,
    lineHeight = 23.sp,
    letterSpacing = (-0.25).sp,
)

private val MapHeroWordStyle = TextStyle(
    fontFamily = Sans,
    fontWeight = FontWeight.SemiBold,
    fontSize = 20.sp,
    lineHeight = 25.sp,
    letterSpacing = (-0.35).sp,
)

private val MapMetaStyle = TextStyle(
    fontFamily = Sans,
    fontWeight = FontWeight.Normal,
    fontSize = 11.5.sp,
    lineHeight = 14.sp,
)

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
    val supportsBlur = !reduce && Build.VERSION.SDK_INT >= 31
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

    val chatItems = remember(rows, glosses, latinRows, latinFirst) {
        buildChatLyricItems(rows, glosses, latinRows, latinFirst)
    }

    val activeIndex by remember(chatItems) {
        derivedStateOf {
            if (chatItems.isEmpty()) -1
            else {
                val now = clock.longValue
                val idx = chatItems.indexOfLast { now >= it.startMs }
                if (idx < 0) 0 else idx
            }
        }
    }

    // Subtle continuous 3D camera sway matching the smooth drifting feel in the video
    val infiniteTransition = rememberInfiniteTransition(label = "chat_stage_sway")
    val stageRotZ by infiniteTransition.animateFloat(
        initialValue = -1.1f,
        targetValue = 1.1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "stageRotZ",
    )
    val stageRotY by infiniteTransition.animateFloat(
        initialValue = -3.2f,
        targetValue = 3.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "stageRotY",
    )
    val mapPulse by infiniteTransition.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "mapPulse",
    )

    val density = LocalDensity.current.density

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (chatItems.isNotEmpty() && activeIndex >= 0) {
            val startIdx = (activeIndex - 2).coerceAtLeast(0)
            val nowMs = clock.longValue

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        if (!reduce && playing) {
                            rotationZ = stageRotZ
                            rotationY = stageRotY
                            cameraDistance = 18f * density
                        }
                    }
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = 0.78f,
                            stiffness = Spring.StiffnessMediumLow,
                        )
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                for (index in startIdx..activeIndex) {
                    val item = chatItems[index]
                    val age = activeIndex - index // 0 = active hero, 1 = recent past, 2 = fading older past

                    key(item.id) {
                        val visibleWordCount = if (age == 0) {
                            val reached = item.words.count { nowMs >= it.startMs }
                            reached.coerceIn(1, item.words.size.coerceAtLeast(1))
                        } else {
                            item.words.size
                        }

                        if (item.kind == BubbleKind.MAPS_CARD) {
                            MapsLyricCardRow(
                                item = item,
                                visibleWordCount = visibleWordCount,
                                age = age,
                                mapPulse = mapPulse,
                                supportsBlur = supportsBlur,
                                reduceMotion = reduce,
                                onClick = { onSeek(item.startMs) },
                            )
                        } else {
                            GrowingMessageBubbleRow(
                                item = item,
                                visibleWordCount = visibleWordCount,
                                age = age,
                                supportsBlur = supportsBlur,
                                reduceMotion = reduce,
                                onClick = { onSeek(item.startMs) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrowingMessageBubbleRow(
    item: ChatLyricItem,
    visibleWordCount: Int,
    age: Int,
    supportsBlur: Boolean,
    reduceMotion: Boolean,
    onClick: () -> Unit,
) {
    val isOutgoing = item.kind == BubbleKind.OUTGOING_BLUE
    val isActive = age == 0
    val density = LocalDensity.current.density

    // Spring-swing entrance animation when the bubble first appears
    val enterScale = remember { Animatable(if (reduceMotion) 1f else 0.74f) }
    val enterSwing = remember {
        Animatable(if (reduceMotion) 0f else if (isOutgoing) 7.5f else -7.5f)
    }
    val enterSlideY = remember { Animatable(if (reduceMotion) 0f else 28f) }

    LaunchedEffect(Unit) {
        if (!reduceMotion) {
            launch {
                enterScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.56f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            }
            launch {
                enterSwing.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.44f,
                        stiffness = Spring.StiffnessLow,
                    ),
                )
            }
            launch {
                enterSlideY.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.66f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            }
        }
    }

    // Smoothly shrink and fade past bubbles as they move upward
    val ageScale by animateFloatAsState(
        targetValue = when (age) {
            0 -> 1.0f
            1 -> 0.90f
            else -> 0.80f
        },
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "bubbleAgeScale",
    )
    val ageAlpha by animateFloatAsState(
        targetValue = when (age) {
            0 -> 1.0f
            1 -> 0.62f
            else -> 0.28f
        },
        animationSpec = tween(durationMillis = 320),
        label = "bubbleAgeAlpha",
    )

    val bubbleShape = if (isOutgoing) {
        RoundedCornerShape(topStart = 21.dp, topEnd = 21.dp, bottomStart = 21.dp, bottomEnd = 6.dp)
    } else {
        RoundedCornerShape(topStart = 21.dp, topEnd = 21.dp, bottomStart = 6.dp, bottomEnd = 21.dp)
    }

    val bubbleBrush = if (isOutgoing) {
        Brush.linearGradient(
            colors = listOf(Color(0xFF1A8EFF), Color(0xFF007AFF)),
        )
    } else {
        Brush.linearGradient(
            colors = listOf(Color(0xFF313136).copy(alpha = 0.94f), Color(0xFF232328).copy(alpha = 0.94f)),
        )
    }

    val pivot = if (isOutgoing) TransformOrigin(0.95f, 0.90f) else TransformOrigin(0.05f, 0.90f)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isOutgoing) Arrangement.End else Arrangement.Start,
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 52.dp, max = 284.dp)
                .graphicsLayer {
                    val combinedScale = enterScale.value * ageScale
                    scaleX = combinedScale
                    scaleY = combinedScale
                    rotationZ = enterSwing.value
                    translationY = enterSlideY.value * density
                    alpha = ageAlpha
                    transformOrigin = pivot
                }
                .clip(bubbleShape)
                .background(bubbleBrush)
                .border(
                    width = 0.75.dp,
                    color = Color.White.copy(alpha = if (isOutgoing) 0.22f else 0.12f),
                    shape = bubbleShape,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                )
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = 0.74f,
                        stiffness = Spring.StiffnessMedium,
                    )
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Column {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val wordsToShow = item.words.take(visibleWordCount)
                    wordsToShow.forEachIndexed { wIdx, slice ->
                        key("${item.id}_$wIdx") {
                            BlurPopWord(
                                word = slice.word,
                                style = BubbleWordStyle,
                                animateIn = isActive && !reduceMotion,
                                supportsBlur = supportsBlur,
                            )
                        }
                    }
                }
                if (!item.subText.isNullOrBlank() && visibleWordCount >= item.words.size) {
                    Spacer(modifier = Modifier.height(3.dp))
                    BasicText(
                        text = item.subText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MapMetaStyle,
                        color = { Color.White.copy(alpha = 0.74f) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapsLyricCardRow(
    item: ChatLyricItem,
    visibleWordCount: Int,
    age: Int,
    mapPulse: Float,
    supportsBlur: Boolean,
    reduceMotion: Boolean,
    onClick: () -> Unit,
) {
    val isActive = age == 0
    val density = LocalDensity.current.density

    val enterScale = remember { Animatable(if (reduceMotion) 1f else 0.78f) }
    val enterSwing = remember { Animatable(if (reduceMotion) 0f else -5.5f) }
    val enterSlideY = remember { Animatable(if (reduceMotion) 0f else 34f) }

    LaunchedEffect(Unit) {
        if (!reduceMotion) {
            launch {
                enterScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.60f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            }
            launch {
                enterSwing.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.48f,
                        stiffness = Spring.StiffnessLow,
                    ),
                )
            }
            launch {
                enterSlideY.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.68f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            }
        }
    }

    // Matches the clip: centered & bold while active, then tucks smaller to the left when past
    val cardScale by animateFloatAsState(
        targetValue = when (age) {
            0 -> 1.0f
            1 -> 0.78f
            else -> 0.66f
        },
        animationSpec = spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessMediumLow),
        label = "mapCardScale",
    )
    val cardAlpha by animateFloatAsState(
        targetValue = when (age) {
            0 -> 1.0f
            1 -> 0.56f
            else -> 0.24f
        },
        animationSpec = tween(durationMillis = 320),
        label = "mapCardAlpha",
    )
    val tuckLeftDp by animateFloatAsState(
        targetValue = if (age == 0) 0f else -36f,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessMediumLow),
        label = "mapTuckLeft",
    )

    val cardShape = RoundedCornerShape(22.dp)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
    ) {
        Column(
            modifier = Modifier
                .width(292.dp)
                .graphicsLayer {
                    val combinedScale = enterScale.value * cardScale
                    scaleX = combinedScale
                    scaleY = combinedScale
                    rotationZ = enterSwing.value
                    translationX = tuckLeftDp * density
                    translationY = enterSlideY.value * density
                    alpha = cardAlpha
                    transformOrigin = TransformOrigin(0.18f, 0.50f)
                }
                .clip(cardShape)
                .background(Color(0xFF1D2028).copy(alpha = 0.96f))
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = if (isActive) 0.22f else 0.10f),
                    shape = cardShape,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                ),
        ) {
            // Stylized Dark Apple Maps Preview Header with pulsing blue location beacon
            DarkAppleMapPreview(
                pulse = mapPulse,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp),
            )

            // Frosted bottom panel with Maps label, live word-by-word lyric, and pin subtitle
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF23262F), Color(0xFF1A1C23)),
                        )
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                // Tiny "Maps" badge row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF0A84FF)),
                    )
                    BasicText(
                        text = "Maps",
                        style = MapMetaStyle.copy(fontWeight = FontWeight.Medium),
                        color = { Color(0xFFA0A8B8) },
                    )
                }

                Spacer(modifier = Modifier.height(5.dp))

                // Growing word-by-word lyric inside the Maps card
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val wordsToShow = item.words.take(visibleWordCount)
                    wordsToShow.forEachIndexed { wIdx, slice ->
                        key("map_${item.id}_$wIdx") {
                            BlurPopWord(
                                word = slice.word,
                                style = MapHeroWordStyle,
                                animateIn = isActive && !reduceMotion,
                                supportsBlur = supportsBlur,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(5.dp))

                // Subtitle row with mini drawn navigation arrow
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Canvas(modifier = Modifier.size(10.dp)) {
                        val arrowPath = Path().apply {
                            moveTo(size.width * 0.1f, size.height * 0.45f)
                            lineTo(size.width * 0.92f, size.height * 0.08f)
                            lineTo(size.width * 0.55f, size.height * 0.92f)
                            lineTo(size.width * 0.46f, size.height * 0.54f)
                            close()
                        }
                        drawPath(arrowPath, color = Color(0xFFCBD5E1))
                    }
                    BasicText(
                        text = item.subText?.takeIf { it.isNotBlank() } ?: "Now Playing • AETHER",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MapMetaStyle,
                        color = { Color(0xFF9EA8BA) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkAppleMapPreview(
    pulse: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Deep night-mode Apple Maps navy base
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF1A2538), Color(0xFF131B2A), Color(0xFF1B2B42)),
                start = Offset.Zero,
                end = Offset(w, h),
            )
        )

        // Subtle dark city blocks
        drawRoundRect(
            color = Color(0xFF223047),
            topLeft = Offset(w * 0.06f, h * 0.12f),
            size = Size(w * 0.22f, h * 0.36f),
            cornerRadius = CornerRadius(6f, 6f),
        )
        drawRoundRect(
            color = Color(0xFF1F2D42),
            topLeft = Offset(w * 0.68f, h * 0.18f),
            size = Size(w * 0.26f, h * 0.44f),
            cornerRadius = CornerRadius(6f, 6f),
        )
        drawRoundRect(
            color = Color(0xFF1E3245),
            topLeft = Offset(w * 0.32f, h * 0.52f),
            size = Size(w * 0.24f, h * 0.34f),
            cornerRadius = CornerRadius(6f, 6f),
        )

        // Intersecting dark-mode streets & main avenue
        drawLine(
            color = Color(0xFF33496B),
            start = Offset(0f, h * 0.66f),
            end = Offset(w, h * 0.24f),
            strokeWidth = 6.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(
            color = Color(0xFF283B58),
            start = Offset(w * 0.18f, 0f),
            end = Offset(w * 0.42f, h),
            strokeWidth = 4.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(
            color = Color(0xFF2B4161),
            start = Offset(w * 0.72f, 0f),
            end = Offset(w * 0.56f, h),
            strokeWidth = 3.5.dp.toPx(),
            cap = StrokeCap.Round,
        )

        // Glowing curved route line
        val routePath = Path().apply {
            moveTo(w * 0.12f, h * 0.85f)
            quadraticTo(w * 0.46f, h * 0.52f, w * 0.86f, h * 0.30f)
        }
        drawPath(
            path = routePath,
            color = Color(0xFF3B82F6).copy(alpha = 0.45f),
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
        )

        // Center pulsing iOS blue location beacon
        val pinCenter = Offset(w * 0.50f, h * 0.48f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF0A84FF).copy(alpha = 0.42f * pulse),
                    Color(0xFF0A84FF).copy(alpha = 0.14f * pulse),
                    Color.Transparent,
                ),
                center = pinCenter,
                radius = 28.dp.toPx() * (0.9f + 0.18f * pulse),
            ),
            radius = 28.dp.toPx() * (0.9f + 0.18f * pulse),
            center = pinCenter,
        )
        drawCircle(
            color = Color.White,
            radius = 7.dp.toPx(),
            center = pinCenter,
        )
        drawCircle(
            color = Color(0xFF0A84FF),
            radius = 4.8.dp.toPx(),
            center = pinCenter,
        )

        // Soft bottom fade into the text panel
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color(0xFF23262F).copy(alpha = 0.88f)),
                startY = h * 0.58f,
                endY = h,
            )
        )
    }
}

@Composable
private fun BlurPopWord(
    word: String,
    style: TextStyle,
    animateIn: Boolean,
    supportsBlur: Boolean,
) {
    val reveal = remember { Animatable(if (animateIn) 0f else 1f) }
    val density = LocalDensity.current.density

    LaunchedEffect(Unit) {
        if (animateIn) {
            reveal.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            )
        }
    }

    val p = reveal.value
    val blurDp = if (supportsBlur) (1f - p) * 6.5f else 0f

    BasicText(
        text = word,
        style = style,
        color = { Color.White },
        modifier = Modifier
            .graphicsLayer {
                alpha = p
                val s = 0.86f + 0.14f * p
                scaleX = s
                scaleY = s
                translationY = (1f - p) * 5f * density
            }
            .then(
                if (supportsBlur && blurDp > 0.25f) {
                    Modifier.blur(blurDp.dp, BlurredEdgeTreatment.Unbounded)
                } else {
                    Modifier
                }
            ),
    )
}

private fun buildChatLyricItems(
    rows: List<VLine>,
    glosses: List<String?>,
    latinRows: List<VLine?>,
    latinFirst: Boolean,
): List<ChatLyricItem> {
    val items = ArrayList<ChatLyricItem>(rows.size)
    var indexCounter = 0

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

        val nextStartMs = rows.getOrNull(i + 1)?.timeMs ?: (activeRow.endMs + 1_300L)
        val slices = if (activeRow.words.isNotEmpty()) {
            activeRow.words.mapNotNull { w ->
                val clean = w.text.trim()
                if (clean.isEmpty()) null else ChatWordSlice(clean, w.startMs, w.endMs)
            }
        } else {
            val rawWords = activeRow.text.split(Regex("""\s+""")).filter { it.isNotBlank() }
            if (rawWords.isEmpty()) continue
            val spanMs = (nextStartMs - activeRow.timeMs).coerceIn(450L, 4_200L)
            val weights = rawWords.map { estimateSyllables(it).toFloat() }
            val totalWeight = weights.sum().coerceAtLeast(1f)
            var cursor = activeRow.timeMs
            rawWords.mapIndexed { wIdx, w ->
                val sliceDuration = ((weights[wIdx] / totalWeight) * spanMs).toLong()
                val end = if (wIdx == rawWords.lastIndex) activeRow.timeMs + spanMs else cursor + sliceDuration
                val slice = ChatWordSlice(w, cursor, maxOf(cursor + 110L, end))
                cursor = end
                slice
            }
        }

        if (slices.isEmpty()) continue

        // Matches the clip's natural paired chat + featured Apple Maps card cadence
        val kind = when (indexCounter % 5) {
            0, 1 -> BubbleKind.OUTGOING_BLUE
            2, 3 -> BubbleKind.INCOMING_DARK
            else -> BubbleKind.MAPS_CARD
        }

        items += ChatLyricItem(
            id = indexCounter,
            text = activeRow.text,
            subText = lineSub,
            startMs = activeRow.timeMs,
            endMs = nextStartMs,
            kind = kind,
            words = slices,
        )
        indexCounter++
    }
    return items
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
