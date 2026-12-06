package app.aether.ui.lyrics

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aether.core.lyrics.LyricsLine
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Quick toggles
private const val ALTERNATE_BUBBLE_SIDES = true
private const val ENABLE_AMBIENT_WATER_DROPS = true
private const val ENABLE_BUBBLE_DROPLETS = true
private const val ENABLE_LYRIC_SPLASH_RIPPLES = true
private const val ENABLE_TYPING_INDICATOR = true
private const val ENABLE_VIBE_EMOJIS = true
private const val WATER_DROP_COUNT = 22

// iMessage palette
private val IMessageBlueTop = Color(0xFF28A1FF)
private val IMessageBlueBottom = Color(0xFF007AFF)
private val IMessageBlueDimTop = Color(0xFF1A5E9E)
private val IMessageBlueDimBottom = Color(0xFF0E3C6E)
private val IncomingGlassTop = Color(0xFF34343A)
private val IncomingGlassBottom = Color(0xFF1F1F24)

@Composable
fun Verse(
    lines: List<LyricsLine>,
    glosses: List<String?>,
    positionNow: () -> Long,
    playing: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onFollowing: (Boolean) -> Unit = {},
    latinFirst: Boolean = false,
) {
    val vLines = remember(lines) { VLine.of(lines) }
    val hasExplicitAlignment = remember(vLines) { vLines.any { it.alignEnd } }
    val lineEmojis = remember(vLines) { buildSongLineEmojis(vLines) }
    val listState = rememberLazyListState()

    var posMs by remember { mutableLongStateOf(positionNow()) }
    var isFollowing by remember { mutableStateOf(true) }

    LaunchedEffect(playing, positionNow) {
        while (this.isActive) {
            if (playing) {
                withFrameMillis {
                    posMs = positionNow()
                }
            } else {
                posMs = positionNow()
                delay(120L)
            }
        }
    }

    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(isDragged) {
        if (isDragged) {
            isFollowing = false
            onFollowing(false)
        }
    }

    LaunchedEffect(isFollowing, isDragged) {
        if (!isFollowing && !isDragged) {
            delay(4500L)
            isFollowing = true
            onFollowing(true)
        }
    }

    val activeIndex = remember(vLines, posMs) {
        vLines.indexOfLast { posMs >= it.timeMs }
    }

    LaunchedEffect(activeIndex, isFollowing) {
        if (isFollowing && activeIndex in vLines.indices) {
            listState.animateScrollToItem(
                index = activeIndex,
                scrollOffset = -260,
            )
        }
    }

    if (vLines.isEmpty()) {
        Box(modifier = modifier.fillMaxSize())
        return
    }

    val isRightForIndex: (Int) -> Boolean = remember(vLines, hasExplicitAlignment) {
        { idx ->
            when {
                idx !in vLines.indices -> false
                hasExplicitAlignment -> vLines[idx].alignEnd
                ALTERNATE_BUBBLE_SIDES -> idx % 2 == 1
                else -> false
            }
        }
    }

    val activeAlignRight = remember(activeIndex, isRightForIndex) {
        isRightForIndex(activeIndex)
    }

    val showIntroTyping = ENABLE_TYPING_INDICATOR && playing && activeIndex < 0
    val nextIndex = activeIndex + 1
    val showNextTyping = remember(activeIndex, posMs, playing, vLines) {
        if (!ENABLE_TYPING_INDICATOR || !playing || activeIndex !in vLines.indices) {
            false
        } else {
            val nextLine = vLines.getOrNull(nextIndex) ?: return@remember false
            val currentLine = vLines[activeIndex]
            val currentEnd = currentLine.sungUntilMs
                ?.takeIf { it > currentLine.timeMs }
                ?: (nextLine.timeMs - 900L).coerceAtLeast(currentLine.timeMs + 1200L)
            val timeUntilNext = nextLine.timeMs - posMs
            posMs >= currentEnd || timeUntilNext in 1L..1600L
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (ENABLE_AMBIENT_WATER_DROPS || ENABLE_LYRIC_SPLASH_RIPPLES) {
            WaterDropsOverlay(
                playing = playing,
                activeIndex = activeIndex,
                alignRight = activeAlignRight,
                modifier = Modifier.fillMaxSize(),
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 140.dp,
                bottom = 260.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (showIntroTyping) {
                item(key = "intro_typing") {
                    TypingIndicatorRow(alignRight = isRightForIndex(0))
                }
            }

            itemsIndexed(
                items = vLines,
                key = { index, line -> "${index}_${line.timeMs}" },
            ) { index, vLine ->
                val isLineActive = index == activeIndex
                val isPast = activeIndex >= 0 && index < activeIndex
                val alignRight = isRightForIndex(index)
                val nextStartMs = vLines.getOrNull(index + 1)?.timeMs
                val gloss = glosses.getOrNull(index)?.takeIf { it.isNotBlank() }
                val emoji = if (ENABLE_VIBE_EMOJIS) lineEmojis.getOrNull(index).orEmpty() else ""

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ChatBubbleLyricRow(
                        index = index,
                        vLine = vLine,
                        nextStartMs = nextStartMs,
                        gloss = gloss,
                        emoji = emoji,
                        posMs = posMs,
                        playing = playing,
                        isLineActive = isLineActive,
                        isPast = isPast,
                        alignRight = alignRight,
                        latinFirst = latinFirst,
                        onTap = {
                            posMs = vLine.timeMs
                            isFollowing = true
                            onFollowing(true)
                            onSeek(vLine.timeMs)
                        },
                    )

                    if (isLineActive && showNextTyping && nextIndex in vLines.indices) {
                        TypingIndicatorRow(alignRight = isRightForIndex(nextIndex))
                    }
                }
            }
        }
    }
}

// ---------- Music-Vibe Emoji Engine ----------

private enum class SongVibe {
    ROMANTIC,
    HEARTBREAK,
    HYPE_PHONK,
    CHILL_NIGHT,
    UPLIFTING,
}

private data class EmojiRule(
    val keywords: List<String>,
    val emojis: List<String>,
)

private val LINE_EMOJI_RULES = listOf(
    EmojiRule(
        keywords = listOf(
            "rain", "drop", "water", "ocean", "sea", "wave", "river", "storm", "wet", "drip",
            "barish", "baarish", "barsaat", "boond", "paani", "pani", "samundar", "leher",
        ),
        emojis = listOf("🌧️", "💧", "🌊", "☔"),
    ),
    EmojiRule(
        keywords = listOf(
            "fire", "burn", "flame", "hot", "lit", "smoke", "spark", "heat", "blaze", "explode",
            "aag", "jal", "jala", "shola", "dhua", "dhuan",
        ),
        emojis = listOf("🔥", "❤️‍🔥", "⚡", "💥"),
    ),
    EmojiRule(
        keywords = listOf(
            "cry", "tear", "broken", "hurt", "pain", "lonely", "alone", "empty", "scar", "bleed",
            "gone", "leave", "left", "goodbye", "miss", "sorry", "lost", "sad", "ache", "drown",
            "dard", "rona", "roya", "aasu", "aansu", "ansoo", "tanha", "tanhai", "akela", "akeli",
            "toot", "tuta", "toota", "judai", "alvida", "bewafa", "zakhm", "khoya", "bichhad",
        ),
        emojis = listOf("💔", "🥀", "🥹", "🌧️", "🖤"),
    ),
    EmojiRule(
        keywords = listOf(
            "love", "heart", "baby", "darling", "honey", "sweet", "forever", "yours", "mine",
            "soul", "crush", "adore", "hold", "hug", "kiss", "lips", "touch", "close",
            "pyar", "pyaar", "ishq", "dil", "jaan", "jaanu", "mohabbat", "sanam", "mehboob",
            "tera", "tere", "teri", "mera", "mere", "meri", "tum", "tumse", "tumhe", "saath",
            "gale", "chahat", "dhadkan", "haseen", "sohni", "sohniye", "heeriye", "mahi", "yaara",
        ),
        emojis = listOf("❤️‍🔥", "💗", "💘", "🫂", "🫶", "💞"),
    ),
    EmojiRule(
        keywords = listOf(
            "moon", "night", "midnight", "dark", "shadow", "late", "3am", "2am", "evening",
            "raat", "raatein", "chaand", "chand", "chandni", "andhera", "shaam", "subah",
        ),
        emojis = listOf("🌙", "🌌", "🌃", "✨"),
    ),
    EmojiRule(
        keywords = listOf(
            "star", "sky", "heaven", "galaxy", "space", "shine", "glow", "light", "bright", "sun",
            "taare", "sitare", "aasman", "aasmaan", "roshni", "chamak", "suraj", "kiran",
        ),
        emojis = listOf("✨", "🌠", "🌟", "💫"),
    ),
    EmojiRule(
        keywords = listOf(
            "eye", "eyes", "look", "stare", "watch", "see", "sight", "vision", "blink",
            "aankh", "aankhein", "ankh", "naina", "nazar", "nazrein", "dekh", "dekha", "dekhu",
        ),
        emojis = listOf("👀", "✨", "🥹", "💫"),
    ),
    EmojiRule(
        keywords = listOf(
            "time", "clock", "wait", "moment", "second", "hour", "minute", "always", "never",
            "pal", "waqt", "samay", "lamha", "lamhe", "intezaar", "intezar", "kal", "aaj",
        ),
        emojis = listOf("⏳", "🕰️", "💫", "♾️"),
    ),
    EmojiRule(
        keywords = listOf(
            "car", "drive", "ride", "road", "highway", "fast", "speed", "wheel", "street", "city",
            "gaadi", "gaddi", "rasta", "raasta", "sadak", "shehar", "safar", "manzil",
        ),
        emojis = listOf("🏎️", "🛣️", "🌆", "💨"),
    ),
    EmojiRule(
        keywords = listOf(
            "music", "song", "beat", "bass", "dance", "club", "party", "vibe", "rhythm", "sound",
            "sing", "voice", "melody", "tempo", "drop",
            "gaana", "sangeet", "naach", "nach", "dhun", "aawaz", "awaaz", "mehfil",
        ),
        emojis = listOf("🎧", "🪩", "🎶", "🔊"),
    ),
    EmojiRule(
        keywords = listOf(
            "king", "queen", "crown", "money", "cash", "rich", "gold", "diamond", "flex", "boss",
            "win", "champion", "power", "empire", "drip", "beast", "legend", "war", "fight",
            "raja", "rani", "paisa", "sona", "jeet", "shaan", "sher", "taqat",
        ),
        emojis = listOf("👑", "💎", "💸", "⚡", "🦁"),
    ),
    EmojiRule(
        keywords = listOf(
            "cold", "ice", "freeze", "frozen", "snow", "winter", "chill", "wind", "breeze",
            "thand", "thanda", "barf", "hawa", "hawayein", "sardi", "mausam",
        ),
        emojis = listOf("❄️", "🧊", "🌬️", "🫧"),
    ),
    EmojiRule(
        keywords = listOf(
            "dream", "sleep", "cloud", "float", "fly", "wing", "high", "free", "magic", "wonder",
            "khwaab", "khwab", "sapna", "sapne", "baadal", "badal", "udna", "udd", "aazad", "jadu",
        ),
        emojis = listOf("💭", "☁️", "🕊️", "🪄", "✨"),
    ),
    EmojiRule(
        keywords = listOf(
            "call", "phone", "text", "message", "talk", "tell", "say", "whisper", "word", "name",
            "baat", "baatein", "naam", "pukaar", "bol", "sun", "suno", "kaha",
        ),
        emojis = listOf("💬", "📱", "🗣️", "✨"),
    ),
    EmojiRule(
        keywords = listOf(
            "angel", "god", "pray", "bless", "fate", "destiny", "soul", "spirit",
            "khuda", "rab", "rabba", "dua", "duaa", "kismat", "qismat", "naseeb", "farishta",
        ),
        emojis = listOf("🪽", "🙏", "✨", "🤍"),
    ),
    EmojiRule(
        keywords = listOf(
            "devil", "demon", "toxic", "danger", "killer", "blood", "ghost", "crazy", "mad", "wild",
            "zeher", "pagal", "deewana", "deewani", "junoon", "nasha", "nashila", "shaitan",
        ),
        emojis = listOf("😈", "🖤", "🌪️", "⚡"),
    ),
    EmojiRule(
        keywords = listOf(
            "smile", "laugh", "happy", "joy", "rose", "flower", "bloom", "beautiful", "pretty",
            "muskaan", "muskan", "hasi", "khushi", "phool", "gulab", "khubsurat", "sundar",
        ),
        emojis = listOf("🌹", "😊", "🌸", "✨"),
    ),
)

private val VIBE_FALLBACK_POOLS: Map<SongVibe, List<String>> = mapOf(
    SongVibe.ROMANTIC to listOf("💗", "✨", "🫶", "🌹", "💫", "🤍", "💘"),
    SongVibe.HEARTBREAK to listOf("🥀", "💔", "🌧️", "🖤", "🥹", "🌙", "💧"),
    SongVibe.HYPE_PHONK to listOf("🔥", "⚡", "😈", "💎", "🔊", "👑", "💥"),
    SongVibe.CHILL_NIGHT to listOf("🌙", "✨", "🌌", "🎧", "🫧", "🌊", "💭"),
    SongVibe.UPLIFTING to listOf("✨", "🌟", "🕊️", "🎶", "💫", "🌈", "🫶"),
)

private fun detectSongVibe(vLines: List<VLine>): SongVibe {
    var romantic = 0
    var heartbreak = 0
    var hype = 0
    var chill = 0
    var uplifting = 0

    val fullText = vLines.joinToString(" ") { it.text.lowercase() }
    val tokens = fullText.split(Regex("[^a-z0-9']+")).filter { it.isNotEmpty() }

    for (token in tokens) {
        when (token) {
            "love", "heart", "baby", "kiss", "forever", "pyar", "pyaar", "ishq", "dil", "jaan",
            "mohabbat", "sanam", "heeriye", "haseen", "chahat", "dhadkan",
            -> romantic += 2

            "cry", "tears", "broken", "pain", "lonely", "gone", "goodbye", "miss", "sad",
            "dard", "rona", "aasu", "aansu", "tanha", "toota", "judai", "alvida", "bewafa",
            -> heartbreak += 2

            "fire", "burn", "king", "flex", "bass", "club", "party", "money", "boss", "beast",
            "war", "ride", "fast", "drip", "toxic", "devil", "crazy", "wild", "nasha", "junoon",
            -> hype += 2

            "night", "moon", "rain", "ocean", "dream", "cloud", "slow", "cold", "breeze", "vibe",
            "raat", "chaand", "chand", "barish", "baarish", "khwaab", "sapne", "hawa", "shaam",
            -> chill += 2

            "shine", "rise", "fly", "light", "sun", "smile", "happy", "hope", "free", "magic",
            "khushi", "muskaan", "roshni", "aasman", "jeet", "aazad",
            -> uplifting += 2
        }
    }

    return listOf(
        SongVibe.ROMANTIC to romantic,
        SongVibe.HEARTBREAK to heartbreak,
        SongVibe.HYPE_PHONK to hype,
        SongVibe.CHILL_NIGHT to chill,
        SongVibe.UPLIFTING to uplifting,
    ).maxByOrNull { it.second }?.takeIf { it.second > 0 }?.first ?: SongVibe.CHILL_NIGHT
}

private fun buildSongLineEmojis(vLines: List<VLine>): List<String> {
    if (vLines.isEmpty()) return emptyList()
    val songVibe = detectSongVibe(vLines)
    val fallbackPool = VIBE_FALLBACK_POOLS[songVibe] ?: listOf("✨", "🎶", "💫")
    var lastPicked = ""

    return vLines.mapIndexed { index, vLine ->
        val raw = vLine.text.trim()
        if (raw.isEmpty()) {
            ""
        } else {
            val lower = raw.lowercase()
            val words = lower.split(Regex("[^a-z0-9']+")).filter { it.isNotEmpty() }.toSet()

            val matchedRule = LINE_EMOJI_RULES.firstOrNull { rule ->
                rule.keywords.any { kw ->
                    kw in words || (kw.length >= 4 && lower.contains(kw))
                }
            }

            val candidates = matchedRule?.emojis ?: fallbackPool
            var chosen = candidates[index % candidates.size]
            if (chosen == lastPicked && candidates.size > 1) {
                chosen = candidates[(index + 1) % candidates.size]
            }
            lastPicked = chosen
            chosen
        }
    }
}

// ---------- Typing Indicator Bubble ----------

@Composable
private fun TypingIndicatorRow(alignRight: Boolean) {
    val infinite = rememberInfiniteTransition(label = "typingDots")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI.toFloat()),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1050, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "typingPhase",
    )

    val bubbleShape = remember(alignRight) {
        if (alignRight) {
            RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = 20.dp,
                bottomEnd = 5.dp,
            )
        } else {
            RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = 5.dp,
                bottomEnd = 20.dp,
            )
        }
    }

    val bubbleBrush = remember(alignRight) {
        if (alignRight) {
            Brush.linearGradient(
                colors = listOf(
                    IMessageBlueTop.copy(alpha = 0.72f),
                    IMessageBlueBottom.copy(alpha = 0.65f),
                ),
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    IncomingGlassTop.copy(alpha = 0.80f),
                    IncomingGlassBottom.copy(alpha = 0.72f),
                ),
            )
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (alignRight) Arrangement.End else Arrangement.Start,
    ) {
        Row(
            modifier = Modifier
                .clip(bubbleShape)
                .background(bubbleBrush)
                .border(
                    width = 0.8.dp,
                    color = Color.White.copy(alpha = 0.25f),
                    shape = bubbleShape,
                )
                .padding(horizontal = 15.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (dot in 0 until 3) {
                val wave = ((sin(phase - dot * 0.95f) + 1f) * 0.5f)
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .graphicsLayer {
                            translationY = -wave * 5.5f
                            val s = 0.84f + wave * 0.26f
                            scaleX = s
                            scaleY = s
                            alpha = 0.42f + wave * 0.58f
                        }
                        .clip(CircleShape)
                        .background(Color.White),
                )
            }
        }
    }
}

// ---------- Water Drops & Lyric Splash Overlay ----------

private data class AmbientDrop(
    val xFraction: Float,
    val speed: Float,
    val radiusDp: Float,
    val phase: Float,
    val wobbleAmpDp: Float,
    val wobbleFreq: Float,
    val alpha: Float,
    val stretch: Float,
)

@Composable
private fun WaterDropsOverlay(
    playing: Boolean,
    activeIndex: Int,
    alignRight: Boolean,
    modifier: Modifier = Modifier,
) {
    var clockSec by remember { mutableFloatStateOf(0f) }
    val splashProgress = remember { Animatable(1f) }
    val dropPath = remember { Path() }

    val ambientDrops = remember {
        List(WATER_DROP_COUNT) { i ->
            val seed = (i + 1) * 1.6180339f
            val frac = { mult: Float -> ((seed * mult) % 1f + 1f) % 1f }
            val depth = frac(3.7f)
            AmbientDrop(
                xFraction = 0.05f + frac(1.9f) * 0.90f,
                speed = 0.09f + depth * 0.16f,
                radiusDp = 2.6f + depth * 4.4f,
                phase = frac(5.3f) * 1.3f,
                wobbleAmpDp = 2f + frac(7.1f) * 5f,
                wobbleFreq = 1.1f + frac(2.3f) * 1.8f,
                alpha = 0.32f + depth * 0.44f,
                stretch = 1.45f + depth * 0.35f,
            )
        }
    }

    LaunchedEffect(playing) {
        if (!ENABLE_AMBIENT_WATER_DROPS) return@LaunchedEffect
        var lastFrameMs = -1L
        while (this.isActive && playing) {
            withFrameMillis { frameMs ->
                if (lastFrameMs >= 0L) {
                    val dt = ((frameMs - lastFrameMs).coerceIn(0L, 50L)) / 1000f
                    clockSec += dt
                }
                lastFrameMs = frameMs
            }
        }
    }

    LaunchedEffect(activeIndex) {
        if (ENABLE_LYRIC_SPLASH_RIPPLES && activeIndex >= 0) {
            splashProgress.snapTo(0f)
            splashProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 720),
            )
        }
    }

    Canvas(modifier = modifier) {
        if (ENABLE_AMBIENT_WATER_DROPS) {
            ambientDrops.forEach { drop ->
                val yFrac = ((clockSec * drop.speed + drop.phase) % 1.24f) - 0.12f
                val cx = size.width * drop.xFraction +
                    sin(clockSec * drop.wobbleFreq + drop.phase * 6f) * drop.wobbleAmpDp.dp.toPx()
                val cy = size.height * yFrac
                val r = drop.radiusDp.dp.toPx()

                val edgeFade = when {
                    yFrac < 0.08f -> ((yFrac + 0.12f) / 0.20f).coerceIn(0f, 1f)
                    yFrac > 0.88f -> ((1.12f - yFrac) / 0.24f).coerceIn(0f, 1f)
                    else -> 1f
                }

                drawTeardrop(
                    path = dropPath,
                    cx = cx,
                    cy = cy,
                    radius = r,
                    stretch = drop.stretch,
                    alpha = drop.alpha * edgeFade,
                )
            }
        }

        if (ENABLE_LYRIC_SPLASH_RIPPLES && splashProgress.value < 0.99f) {
            val t = splashProgress.value
            val fade = (1f - t) * (1f - t)
            val originX = if (alignRight) size.width * 0.72f else size.width * 0.28f
            val originY = size.height * 0.30f
            val rippleColor = if (alignRight) Color(0xFF7CC4FF) else Color.White

            val outerRadius = (24.dp.toPx() + 135.dp.toPx() * t).coerceAtLeast(1f)
            drawCircle(
                color = rippleColor.copy(alpha = 0.28f * fade),
                radius = outerRadius,
                center = Offset(originX, originY),
                style = Stroke(width = (2.2f * (1f - t * 0.6f)).dp.toPx()),
            )

            val innerT = (t * 1.25f).coerceAtMost(1f)
            val innerFade = (1f - innerT) * (1f - innerT)
            val innerRadius = (12.dp.toPx() + 78.dp.toPx() * innerT).coerceAtLeast(1f)
            drawCircle(
                color = Color.White.copy(alpha = 0.38f * innerFade),
                radius = innerRadius,
                center = Offset(originX, originY),
                style = Stroke(width = 1.3.dp.toPx()),
            )

            val splashCount = 8
            for (k in 0 until splashCount) {
                val angle = (k * (2f * PI.toFloat() / splashCount)) + 0.35f
                val dist = (18.dp.toPx() + 76.dp.toPx() * t) * (0.82f + (k % 3) * 0.14f)
                val gravityDrop = 54.dp.toPx() * t * t
                val sx = originX + cos(angle) * dist
                val sy = originY + sin(angle) * dist * 0.65f + gravityDrop
                val sr = ((3.4f - (k % 2) * 0.9f) * (1f - t * 0.45f)).dp.toPx()

                drawGlassBead(
                    cx = sx,
                    cy = sy,
                    radius = sr,
                    alpha = 0.78f * fade,
                )
            }
        }
    }
}

// ---------- iMessage Chat Bubble Row ----------

private data class TimedWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatBubbleLyricRow(
    index: Int,
    vLine: VLine,
    nextStartMs: Long?,
    gloss: String?,
    emoji: String,
    posMs: Long,
    playing: Boolean,
    isLineActive: Boolean,
    isPast: Boolean,
    alignRight: Boolean,
    latinFirst: Boolean,
    onTap: () -> Unit,
) {
    val swingAngle = remember { Animatable(0f) }
    val popScale = remember { Animatable(1f) }
    val slideY = remember { Animatable(0f) }
    val dripProgress = remember { Animatable(0f) }
    val dripPath = remember { Path() }
    val bgVocal = vLine.background?.text?.takeIf { it.isNotBlank() }

    val timedWords = remember(vLine, nextStartMs) {
        if (vLine.words.isNotEmpty()) {
            vLine.words.mapIndexed { wIdx, w ->
                val fallbackEnd = vLine.words.getOrNull(wIdx + 1)?.startMs
                    ?: vLine.sungUntilMs?.takeIf { it > w.startMs }
                    ?: (w.startMs + 520L)
                val endMs = if (w.endMs > w.startMs) w.endMs else fallbackEnd
                TimedWord(text = w.text, startMs = w.startMs, endMs = endMs)
            }
        } else {
            val split = vLine.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (split.isEmpty()) {
                emptyList()
            } else {
                val estEnd = vLine.sungUntilMs?.takeIf { it > vLine.timeMs + 300L }
                    ?: nextStartMs?.let { (it - 220L).coerceAtLeast(vLine.timeMs + 700L) }
                    ?: (vLine.timeMs + 2800L)
                val totalDur = (estEnd - vLine.timeMs).coerceIn(650L, 6500L)
                val totalChars = split.sumOf { it.length.coerceAtLeast(2) }.coerceAtLeast(1)
                var cursor = vLine.timeMs
                split.map { token ->
                    val share = ((token.length.coerceAtLeast(2).toFloat() / totalChars) * totalDur)
                        .toLong()
                        .coerceAtLeast(90L)
                    val start = cursor
                    val end = (cursor + share).coerceAtMost(vLine.timeMs + totalDur)
                    cursor = end
                    TimedWord(text = token, startMs = start, endMs = end)
                }
            }
        }
    }

    LaunchedEffect(isLineActive) {
        if (isLineActive) {
            val initialTilt = if (alignRight) 8.0f else -8.0f
            swingAngle.snapTo(initialTilt)
            popScale.snapTo(0.84f)
            slideY.snapTo(28f)

            launch {
                swingAngle.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.36f,
                        stiffness = 230f,
                    ),
                )
            }
            launch {
                popScale.animateTo(
                    targetValue = 1.03f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = 320f,
                    ),
                )
            }
            launch {
                slideY.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.56f,
                        stiffness = 280f,
                    ),
                )
            }
        } else {
            launch { swingAngle.animateTo(0f, tween(220)) }
            launch { popScale.animateTo(if (isPast) 0.94f else 0.91f, tween(260)) }
            launch { slideY.animateTo(0f, tween(220)) }
        }
    }

    LaunchedEffect(isLineActive, playing) {
        if (ENABLE_BUBBLE_DROPLETS && isLineActive && playing) {
            while (this.isActive) {
                dripProgress.snapTo(0f)
                dripProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 2200),
                )
                delay(320L)
            }
        } else {
            dripProgress.snapTo(0f)
        }
    }

    val bubbleAlpha by animateFloatAsState(
        targetValue = when {
            isLineActive -> 1f
            isPast -> 0.56f
            else -> 0.34f
        },
        animationSpec = tween(260),
        label = "bubbleAlpha",
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isLineActive && alignRight -> Color(0xFF9CD4FF).copy(alpha = 0.65f)
            isLineActive -> Color.White.copy(alpha = 0.42f)
            alignRight -> Color(0xFF56B2FF).copy(alpha = 0.22f)
            else -> Color.White.copy(alpha = 0.12f)
        },
        animationSpec = tween(260),
        label = "borderColor",
    )

    val bubbleShape = remember(alignRight) {
        if (alignRight) {
            RoundedCornerShape(
                topStart = 22.dp,
                topEnd = 22.dp,
                bottomStart = 22.dp,
                bottomEnd = 5.dp,
            )
        } else {
            RoundedCornerShape(
                topStart = 22.dp,
                topEnd = 22.dp,
                bottomStart = 5.dp,
                bottomEnd = 22.dp,
            )
        }
    }

    val bubbleFill = remember(isLineActive, alignRight) {
        when {
            alignRight && isLineActive -> Brush.verticalGradient(
                colors = listOf(
                    IMessageBlueTop.copy(alpha = 0.94f),
                    IMessageBlueBottom.copy(alpha = 0.88f),
                ),
            )
            alignRight -> Brush.verticalGradient(
                colors = listOf(
                    IMessageBlueDimTop.copy(alpha = 0.68f),
                    IMessageBlueDimBottom.copy(alpha = 0.56f),
                ),
            )
            isLineActive -> Brush.verticalGradient(
                colors = listOf(
                    IncomingGlassTop.copy(alpha = 0.86f),
                    IncomingGlassBottom.copy(alpha = 0.78f),
                ),
            )
            else -> Brush.verticalGradient(
                colors = listOf(
                    IncomingGlassTop.copy(alpha = 0.46f),
                    IncomingGlassBottom.copy(alpha = 0.38f),
                ),
            )
        }
    }

    val glowColor = if (alignRight) Color(0xFF28A1FF) else Color.White

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (alignRight) Arrangement.End else Arrangement.Start,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 314.dp)
                .graphicsLayer {
                    transformOrigin = if (alignRight) {
                        TransformOrigin(1f, 0.90f)
                    } else {
                        TransformOrigin(0f, 0.90f)
                    }
                    rotationZ = swingAngle.value
                    scaleX = popScale.value
                    scaleY = popScale.value
                    translationY = slideY.value
                    alpha = bubbleAlpha
                }
                .drawWithContent {
                    drawContent()
                    if (ENABLE_BUBBLE_DROPLETS && (isLineActive || isPast)) {
                        drawBubbleWaterDrops(
                            path = dripPath,
                            seed = index,
                            isLineActive = isLineActive,
                            dripT = dripProgress.value,
                            alignRight = alignRight,
                        )
                    }
                }
                .drawBehind {
                    if (isLineActive) {
                        val glowRadius = size.maxDimension.coerceAtLeast(1f) * 0.76f
                        drawRoundRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    glowColor.copy(alpha = if (alignRight) 0.34f else 0.20f),
                                    Color.Transparent,
                                ),
                                center = center,
                                radius = glowRadius,
                            ),
                            cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx()),
                        )
                    }
                }
                .clip(bubbleShape)
                .background(bubbleFill)
                .border(
                    width = if (isLineActive) 1.2.dp else 0.7.dp,
                    color = borderColor,
                    shape = bubbleShape,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onTap,
                )
                .padding(horizontal = 17.dp, vertical = 12.dp),
        ) {
            Column(
                horizontalAlignment = if (alignRight) Alignment.End else Alignment.Start,
            ) {
                if (latinFirst && gloss != null) {
                    LyricPlainText(
                        text = if (emoji.isNotEmpty()) "$gloss $emoji" else gloss,
                        isLineActive = isLineActive,
                        isBackground = false,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    SecondaryGlossText(text = vLine.text, isLineActive = isLineActive)
                } else {
                    if (timedWords.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(
                                space = 5.5.dp,
                                alignment = if (alignRight) Alignment.End else Alignment.Start,
                            ),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            timedWords.forEach { word ->
                                val isWordActive = isLineActive && posMs in word.startMs..word.endMs
                                val isWordSung = isPast || (isLineActive && posMs > word.endMs)

                                AnimatedLyricWord(
                                    text = word.text,
                                    isLineActive = isLineActive,
                                    isWordActive = isWordActive,
                                    isWordSung = isWordSung,
                                    isBackground = false,
                                )
                            }

                            if (emoji.isNotEmpty()) {
                                AnimatedVibeEmoji(
                                    emoji = emoji,
                                    isLineActive = isLineActive,
                                    isBackground = false,
                                )
                            }
                        }
                    } else {
                        LyricPlainText(
                            text = if (emoji.isNotEmpty()) "${vLine.text} $emoji" else vLine.text,
                            isLineActive = isLineActive,
                            isBackground = false,
                        )
                    }

                    if (bgVocal != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        LyricPlainText(
                            text = bgVocal,
                            isLineActive = isLineActive,
                            isBackground = true,
                        )
                    }

                    if (gloss != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        SecondaryGlossText(text = gloss, isLineActive = isLineActive)
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimatedVibeEmoji(
    emoji: String,
    isLineActive: Boolean,
    isBackground: Boolean,
) {
    val emojiScale = remember { Animatable(1f) }
    val emojiRotate = remember { Animatable(0f) }

    LaunchedEffect(isLineActive) {
        if (isLineActive) {
            emojiScale.snapTo(0.45f)
            emojiRotate.snapTo(-18f)
            launch {
                emojiScale.animateTo(
                    targetValue = 1.08f,
                    animationSpec = spring(
                        dampingRatio = 0.35f,
                        stiffness = 300f,
                    ),
                )
            }
            launch {
                emojiRotate.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.32f,
                        stiffness = 220f,
                    ),
                )
            }
        } else {
            launch { emojiScale.animateTo(0.92f, tween(220)) }
            launch { emojiRotate.animateTo(0f, tween(200)) }
        }
    }

    BasicText(
        text = emoji,
        modifier = Modifier.graphicsLayer {
            scaleX = emojiScale.value
            scaleY = emojiScale.value
            rotationZ = emojiRotate.value
        },
        style = TextStyle(
            fontSize = if (isBackground) 16.sp else 20.sp,
            lineHeight = if (isBackground) 22.sp else 26.sp,
        ),
    )
}

// ---------- Water Drop Drawing Helpers ----------

private fun DrawScope.drawBubbleWaterDrops(
    path: Path,
    seed: Int,
    isLineActive: Boolean,
    dripT: Float,
    alignRight: Boolean,
) {
    val baseAlpha = if (isLineActive) 0.92f else 0.42f
    val jitter = ((seed * 37) % 10) / 100f

    drawGlassBead(
        cx = size.width * (0.10f + jitter * 0.5f),
        cy = 5.5.dp.toPx(),
        radius = 3.8.dp.toPx(),
        alpha = baseAlpha,
    )
    drawGlassBead(
        cx = size.width * (0.16f + jitter * 0.4f),
        cy = 10.dp.toPx(),
        radius = 2.0.dp.toPx(),
        alpha = baseAlpha * 0.85f,
    )
    drawGlassBead(
        cx = size.width * (0.86f - jitter * 0.4f),
        cy = 6.dp.toPx(),
        radius = 4.4.dp.toPx(),
        alpha = baseAlpha,
    )
    drawGlassBead(
        cx = size.width * (0.92f - jitter * 0.3f),
        cy = 14.dp.toPx(),
        radius = 2.2.dp.toPx(),
        alpha = baseAlpha * 0.8f,
    )
    drawGlassBead(
        cx = size.width * (0.76f - jitter * 0.5f),
        cy = size.height - 4.dp.toPx(),
        radius = 3.2.dp.toPx(),
        alpha = baseAlpha * 0.9f,
    )

    if (isLineActive && dripT > 0.01f) {
        val dripX = if (alignRight) {
            size.width * (0.24f + jitter * 0.6f)
        } else {
            size.width * (0.78f - jitter * 0.6f)
        }

        if (dripT < 0.45f) {
            val swell = dripT / 0.45f
            val r = (1.5f + 3.6f * swell).dp.toPx()
            drawTeardrop(
                path = path,
                cx = dripX,
                cy = size.height + r * 0.25f * swell,
                radius = r,
                stretch = 1.15f + 0.55f * swell,
                alpha = 0.92f * swell.coerceAtLeast(0.35f),
            )
        } else {
            val fall = (dripT - 0.45f) / 0.55f
            val fallDistance = 54.dp.toPx() * fall * fall
            val r = (5.1f * (1f - fall * 0.22f)).dp.toPx()
            drawTeardrop(
                path = path,
                cx = dripX,
                cy = size.height + 2.dp.toPx() + fallDistance,
                radius = r,
                stretch = 1.75f + 0.35f * fall,
                alpha = (1f - fall) * 0.92f,
            )
        }
    }
}

private fun DrawScope.drawGlassBead(
    cx: Float,
    cy: Float,
    radius: Float,
    alpha: Float,
) {
    if (radius <= 0.6f || alpha <= 0.01f) return
    val center = Offset(cx, cy)

    drawCircle(
        color = Color.Black.copy(alpha = 0.26f * alpha),
        radius = radius * 1.05f,
        center = Offset(cx + radius * 0.14f, cy + radius * 0.28f),
    )

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.54f * alpha),
                Color.White.copy(alpha = 0.18f * alpha),
                Color.White.copy(alpha = 0.06f * alpha),
            ),
            center = Offset(cx, cy + radius * 0.38f),
            radius = (radius * 1.25f).coerceAtLeast(1f),
        ),
        radius = radius,
        center = center,
    )

    drawCircle(
        color = Color.White.copy(alpha = 0.52f * alpha),
        radius = radius,
        center = center,
        style = Stroke(width = (radius * 0.14f).coerceIn(0.6f, 1.4f)),
    )

    drawCircle(
        color = Color.White.copy(alpha = 0.94f * alpha),
        radius = (radius * 0.26f).coerceAtLeast(0.7f),
        center = Offset(cx - radius * 0.30f, cy - radius * 0.30f),
    )
}

private fun DrawScope.drawTeardrop(
    path: Path,
    cx: Float,
    cy: Float,
    radius: Float,
    stretch: Float,
    alpha: Float,
) {
    if (radius <= 0.6f || alpha <= 0.01f) return

    val tipY = cy - radius * stretch
    path.reset()
    path.moveTo(cx, tipY)
    path.cubicTo(
        cx + radius * 0.24f,
        cy - radius * (stretch * 0.42f),
        cx + radius,
        cy - radius * 0.45f,
        cx + radius,
        cy,
    )
    path.cubicTo(
        cx + radius,
        cy + radius * 0.552f,
        cx + radius * 0.552f,
        cy + radius,
        cx,
        cy + radius,
    )
    path.cubicTo(
        cx - radius * 0.552f,
        cy + radius,
        cx - radius,
        cy + radius * 0.552f,
        cx - radius,
        cy,
    )
    path.cubicTo(
        cx - radius,
        cy - radius * 0.45f,
        cx - radius * 0.24f,
        cy - radius * (stretch * 0.42f),
        cx,
        tipY,
    )
    path.close()

    drawPath(
        path = path,
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.52f * alpha),
                Color.White.copy(alpha = 0.16f * alpha),
                Color.White.copy(alpha = 0.05f * alpha),
            ),
            center = Offset(cx, cy + radius * 0.38f),
            radius = (radius * stretch).coerceAtLeast(1f),
        ),
    )

    drawPath(
        path = path,
        color = Color.White.copy(alpha = 0.50f * alpha),
        style = Stroke(width = (radius * 0.13f).coerceIn(0.6f, 1.4f)),
    )

    drawCircle(
        color = Color.White.copy(alpha = 0.92f * alpha),
        radius = (radius * 0.22f).coerceAtLeast(0.6f),
        center = Offset(cx - radius * 0.30f, cy - radius * 0.10f),
    )

    drawCircle(
        color = Color.White.copy(alpha = 0.56f * alpha),
        radius = (radius * 0.14f).coerceAtLeast(0.5f),
        center = Offset(cx + radius * 0.22f, cy + radius * 0.44f),
    )
}

// ---------- Word & Text Composables ----------

@Composable
private fun AnimatedLyricWord(
    text: String,
    isLineActive: Boolean,
    isWordActive: Boolean,
    isWordSung: Boolean,
    isBackground: Boolean,
) {
    val wordScale by animateFloatAsState(
        targetValue = if (isWordActive) 1.11f else 1f,
        animationSpec = spring(
            dampingRatio = 0.50f,
            stiffness = 420f,
        ),
        label = "wordScale",
    )

    val wordLift by animateFloatAsState(
        targetValue = if (isWordActive) -3.5f else 0f,
        animationSpec = spring(
            dampingRatio = 0.55f,
            stiffness = 380f,
        ),
        label = "wordLift",
    )

    val textColor by animateColorAsState(
        targetValue = when {
            isWordActive -> Color.White
            isWordSung && isLineActive -> Color.White.copy(alpha = 0.94f)
            isLineActive -> Color.White.copy(alpha = 0.42f)
            else -> Color.White.copy(alpha = 0.80f)
        },
        animationSpec = tween(140),
        label = "wordColor",
    )

    val glowShadow = if (isWordActive) {
        Shadow(
            color = Color.White.copy(alpha = 0.80f),
            offset = Offset.Zero,
            blurRadius = 18f,
        )
    } else if (isWordSung && isLineActive) {
        Shadow(
            color = Color.White.copy(alpha = 0.28f),
            offset = Offset.Zero,
            blurRadius = 8f,
        )
    } else {
        null
    }

    BasicText(
        text = text,
        modifier = Modifier.graphicsLayer {
            scaleX = wordScale
            scaleY = wordScale
            translationY = wordLift
        },
        style = TextStyle(
            color = textColor,
            fontSize = if (isBackground) 15.sp else 20.sp,
            lineHeight = if (isBackground) 21.sp else 26.sp,
            fontWeight = if (isWordActive || isLineActive) FontWeight.Bold else FontWeight.SemiBold,
            shadow = glowShadow,
        ),
    )
}

@Composable
private fun LyricPlainText(
    text: String,
    isLineActive: Boolean,
    isBackground: Boolean,
) {
    BasicText(
        text = text,
        style = TextStyle(
            color = when {
                isBackground && isLineActive -> Color.White.copy(alpha = 0.78f)
                isBackground -> Color.White.copy(alpha = 0.50f)
                isLineActive -> Color.White
                else -> Color.White.copy(alpha = 0.80f)
            },
            fontSize = if (isBackground) 15.sp else 20.sp,
            lineHeight = if (isBackground) 21.sp else 26.sp,
            fontWeight = if (isLineActive && !isBackground) FontWeight.Bold else FontWeight.SemiBold,
            shadow = if (isLineActive && !isBackground) {
                Shadow(
                    color = Color.White.copy(alpha = 0.65f),
                    offset = Offset.Zero,
                    blurRadius = 14f,
                )
            } else {
                null
            },
        ),
    )
}

@Composable
private fun SecondaryGlossText(
    text: String,
    isLineActive: Boolean,
) {
    BasicText(
        text = text,
        style = TextStyle(
            color = if (isLineActive) Color.White.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.48f),
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
        ),
    )
}
