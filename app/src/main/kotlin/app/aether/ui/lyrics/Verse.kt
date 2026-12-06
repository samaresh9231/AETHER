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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aether.core.lyrics.LyricsLine
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

// Quick toggles
private const val ALTERNATE_BUBBLE_SIDES = true
private const val ENABLE_TYPING_INDICATOR = true
private const val ENABLE_VIBE_EMOJIS = true

// Custom Chancery calligraphy font path inside app/src/main/assets/
private const val CUSTOM_FONT_FOLDER = "fonts"
private const val CUSTOM_FONT_FILE = "lyric_calligraphy.ttf"
private const val LYRIC_FONT_SIZE_SP = 26f // Set to 32f if using Tangerine-Bold.ttf

// Chat bubble palette (Purple outgoing + Dark Glass incoming)
private val OutgoingPurpleTop = Color(0xFFA855F7)
private val OutgoingPurpleBottom = Color(0xFF7C3AED)
private val OutgoingPurpleDimTop = Color(0xFF6B3AA0)
private val OutgoingPurpleDimBottom = Color(0xFF43216E)
private val OutgoingPurpleBorderActive = Color(0xFFD8B4FE)
private val OutgoingPurpleBorderDim = Color(0xFFC084FC)
private val OutgoingPurpleGlow = Color(0xFFA855F7)
private val IncomingGlassTop = Color(0xFF34343A)
private val IncomingGlassBottom = Color(0xFF1F1F24)

private data class LyricTypography(
    val fontFamily: FontFamily,
    val fontStyle: FontStyle,
)

@Composable
private fun rememberCalligraphyTypography(): LyricTypography {
    val context = LocalContext.current
    return remember(context) {
        val hasCustomFont = runCatching {
            context.assets.list(CUSTOM_FONT_FOLDER)?.contains(CUSTOM_FONT_FILE) == true
        }.getOrDefault(false)

        if (hasCustomFont) {
            val assetPath = "$CUSTOM_FONT_FOLDER/$CUSTOM_FONT_FILE"
            val customFamily = FontFamily(
                Font(
                    path = assetPath,
                    assetManager = context.assets,
                    weight = FontWeight.Normal,
                    style = FontStyle.Normal,
                ),
                Font(
                    path = assetPath,
                    assetManager = context.assets,
                    weight = FontWeight.Medium,
                    style = FontStyle.Normal,
                ),
                Font(
                    path = assetPath,
                    assetManager = context.assets,
                    weight = FontWeight.Bold,
                    style = FontStyle.Normal,
                ),
            )
            // Keep FontStyle.Normal so the calligraphy font's natural nib slant is preserved
            LyricTypography(fontFamily = customFamily, fontStyle = FontStyle.Normal)
        } else {
            LyricTypography(fontFamily = FontFamily.Cursive, fontStyle = FontStyle.Italic)
        }
    }
}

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
    val lyricTypography = rememberCalligraphyTypography()
    val vLines = remember(lines) { VLine.of(lines) }
    val hasExplicitAlignment = remember(vLines) { vLines.any { it.alignEnd } }
    val lineEmojis = remember(vLines, glosses) { buildSongLineEmojis(vLines, glosses) }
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

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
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
                    vLine = vLine,
                    nextStartMs = nextStartMs,
                    gloss = gloss,
                    emoji = emoji,
                    posMs = posMs,
                    isLineActive = isLineActive,
                    isPast = isPast,
                    alignRight = alignRight,
                    latinFirst = latinFirst,
                    typography = lyricTypography,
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

// ---------- Full Android Vibe Emoji Engine (English + Hinglish + Hindi Devanagari) ----------

private enum class SongMood {
    ROMANTIC,
    HEARTBREAK,
    HYPE,
    NIGHT_CHILL,
    HAPPY_VIBES,
}

private data class LyricEmojiCategory(
    val mood: SongMood,
    val exactWords: Set<String>,
    val stems: List<String>,
    val emojis: List<String>,
)

private val EMOJI_CATEGORIES = listOf(
    LyricEmojiCategory(
        mood = SongMood.ROMANTIC,
        exactWords = setOf(
            "love", "loved", "loving", "lover", "heart", "hearts", "baby", "babe", "darling",
            "honey", "sweetheart", "forever", "yours", "mine", "soulmate", "crush", "adore",
            "hug", "hugs", "kiss", "kisses", "lips", "embrace", "romance", "romantic", "cuddle",
            "pyar", "pyaar", "ishq", "dil", "jaan", "jaanu", "mohabbat", "sanam", "mehboob",
            "chahat", "dhadkan", "haseen", "sohni", "sohniye", "heeriye", "mahi", "yaara", "jaaneman",
            "aashiqui", "ashiq", "humdum", "humsafar", "saajan", "piya", "sajna", "dildar",
            "प्यार", "इश्क़", "इश्क", "दिल", "जान", "मोहब्बत", "सनम", "महबूब", "चाहत",
            "धड़कन", "आशिकी", "हमसफर", "साजन", "पिया", "सजना", "हीरिये", "माही", "यारा",
        ),
        stems = listOf("love", "heart", "kiss", "darl", "roman", "pyar", "pyaa", "ishq", "mohabb", "chahat", "dhadk", "प्यार", "इश्", "मोहब्ब", "धड़क"),
        emojis = listOf("❤️", "💖", "💗", "💓", "💞", "💕", "💘", "💝", "❤️‍🔥", "🫶", "😍", "🥰", "😘", "🫂", "💌", "💍", "🤍", "🩷", "💏", "💑"),
    ),
    LyricEmojiCategory(
        mood = SongMood.HEARTBREAK,
        exactWords = setOf(
            "cry", "cries", "crying", "cried", "tear", "tears", "broken", "break", "broke",
            "heartbreak", "hurt", "hurts", "hurting", "pain", "painful", "lonely", "alone",
            "empty", "scar", "scars", "bleed", "bleeding", "goodbye", "bye", "farewell",
            "miss", "missed", "missing", "sorry", "regret", "lost", "sad", "ache", "drown",
            "shatter", "shattered", "leaving", "left", "gone", "betray", "cheated",
            "dard", "rona", "roya", "royi", "rote", "aasu", "aansu", "ansoo", "tanha", "tanhai",
            "akela", "akeli", "toota", "tooti", "tuta", "judai", "alvida", "bewafa", "zakhm",
            "khoya", "bichhad", "udaas", "udas", "gham", "gam", "bikhar", "bikhra", "saza",
            "दर्द", "रोना", "रोया", "आँसू", "आंसू", "तन्हा", "तन्हाई", "अकेला", "अकेली",
            "टूटा", "टूटी", "जुदाई", "अलविदा", "बेवफा", "जख्म", "ज़ख्म", "खोया", "उदास", "गम", "ग़म", "बिखर",
        ),
        stems = listOf("cry", "tear", "brok", "hurt", "pain", "lone", "miss", "sad", "shatt", "dard", "aans", "tanha", "toot", "bewaf", "zakhm", "दर्द", "आंसू", "आँसू", "तन्हा", "टूट", "जुदा", "बेवफ", "उदास"),
        emojis = listOf("💔", "❤️‍🩹", "😢", "😭", "🥹", "😔", "😞", "😟", "😥", "😰", "🥀", "🖤", "🩹", "😿", "😣", "😖", "😫", "😩"),
    ),
    LyricEmojiCategory(
        mood = SongMood.NIGHT_CHILL,
        exactWords = setOf(
            "rain", "raining", "rainy", "raindrop", "drop", "drops", "water", "ocean", "sea",
            "wave", "waves", "river", "storm", "thunder", "lightning", "wet", "drip", "dripping",
            "flood", "shore", "beach", "tide", "umbrella", "puddle", "splash", "mist", "fog",
            "barish", "baarish", "barsaat", "barsat", "boond", "boondein", "paani", "pani",
            "samundar", "samandar", "leher", "lehrein", "nadi", "toofan", "tufan", "bheega", "bheegi",
            "बारिश", "बरसात", "बूंद", "बूँद", "पानी", "समंदर", "समुंदर", "लहर", "नदी", "तूफान", "तूफ़ान", "भीगा", "भीगी",
        ),
        stems = listOf("rain", "water", "ocean", "wave", "storm", "thund", "barish", "baarish", "barsa", "boond", "samund", "toofan", "बारिश", "बरसात", "समंद", "तूफ"),
        emojis = listOf("🌧️", "💧", "💦", "🌊", "☔", "☂️", "⛈️", "🌩️", "🫧", "🐚", "🏝️", "⚓", "🌫️", "🐬"),
    ),
    LyricEmojiCategory(
        mood = SongMood.HYPE,
        exactWords = setOf(
            "fire", "burn", "burns", "burning", "burnt", "flame", "flames", "hot", "lit",
            "smoke", "smoking", "spark", "sparks", "heat", "blaze", "explode", "explosion",
            "ashes", "wildfire", "lava", "boom", "ignite", "spicy",
            "aag", "jal", "jala", "jalta", "jalti", "shola", "sholay", "dhua", "dhuan", "chingari", "garmi",
            "आग", "जल", "जला", "जलता", "शोला", "धुआं", "धुआँ", "चिंगारी", "गर्मी",
        ),
        stems = listOf("fire", "burn", "flam", "smok", "spark", "blaz", "explod", "aag", "shola", "dhua", "आग", "जल", "शोल", "धुआ"),
        emojis = listOf("🔥", "❤️‍🔥", "💥", "☄️", "🌋", "🧨", "🥵", "🌶️", "⚡", "🎇", "🎆"),
    ),
    LyricEmojiCategory(
        mood = SongMood.NIGHT_CHILL,
        exactWords = setOf(
            "moon", "moonlight", "night", "nights", "midnight", "dark", "darkness", "shadow",
            "shadows", "late", "3am", "2am", "4am", "evening", "dusk", "twilight", "eclipse",
            "raat", "raatein", "ratein", "chaand", "chand", "chandni", "andhera", "andheri",
            "shaam", "sham", "saanjh", "sanjh", "saya", "saaya", "parchai", "parchhai",
            "रात", "रातें", "चाँद", "चांद", "चांदनी", "अंधेरा", "अँधेरा", "शाम", "साया", "परछाई",
        ),
        stems = listOf("moon", "night", "dark", "shado", "raat", "chaand", "chand", "andher", "shaam", "रात", "चांद", "चाँद", "अंधेर", "शाम"),
        emojis = listOf("🌙", "🌒", "🌓", "🌔", "🌕", "🌖", "🌗", "🌘", "🌚", "🌝", "🌌", "🌃", "🌆", "🌉", "🕯️", "🌑", "🦉"),
    ),
    LyricEmojiCategory(
        mood = SongMood.HAPPY_VIBES,
        exactWords = setOf(
            "star", "stars", "sky", "skies", "heaven", "galaxy", "universe", "space", "cosmos",
            "shine", "shines", "shining", "glow", "glowing", "light", "lights", "bright",
            "sun", "sunshine", "sunlight", "sunrise", "sunset", "morning", "dawn", "rainbow", "sparkle",
            "taare", "tare", "sitare", "sitara", "aasman", "aasmaan", "asman", "roshni", "chamak",
            "suraj", "sooraj", "kiran", "subah", "savera", "ujala", "jhilmil", "falak",
            "तारे", "सितारे", "आसमान", "रोशनी", "चमक", "सूरज", "किरण", "सुबह", "सवेरा", "उजाला", "फलक",
        ),
        stems = listOf("star", "galax", "shin", "glow", "bright", "sun", "sparkl", "sitar", "aasma", "roshn", "chamak", "suraj", "सितार", "आसमान", "रोशन", "सूरज"),
        emojis = listOf("✨", "⭐", "🌟", "💫", "🌠", "☀️", "🌤️", "🌅", "🌄", "🌇", "🌈", "🔆", "💡", "🪩"),
    ),
    LyricEmojiCategory(
        mood = SongMood.ROMANTIC,
        exactWords = setOf(
            "eye", "eyes", "look", "looks", "looking", "stare", "staring", "watch", "watching",
            "see", "seeing", "sight", "vision", "blink", "glance", "wink", "gaze",
            "aankh", "aankhein", "ankh", "ankhein", "naina", "nain", "nazar", "nazrein",
            "dekh", "dekha", "dekhu", "dekhna", "palkein", "kajal", "kaajal", "surma",
            "आँख", "आंख", "आँखें", "आंखें", "नैना", "नैन", "नजर", "नज़र", "नज़रें", "देख", "देखा", "पलकें", "काजल",
        ),
        stems = listOf("eye", "star", "look", "watch", "aankh", "ankh", "nain", "nazar", "dekh", "kajal", "आँख", "आंख", "नैन", "नजर", "नज़र", "देख", "काजल"),
        emojis = listOf("👀", "👁️", "🥹", "😍", "🫣", "😉", "😌", "🥺", "🤩", "😏", "✨"),
    ),
    LyricEmojiCategory(
        mood = SongMood.HAPPY_VIBES,
        exactWords = setOf(
            "smile", "smiles", "smiling", "laugh", "laughs", "laughing", "happy", "happiness",
            "joy", "joyful", "cheer", "glad", "bliss", "fun", "funny", "giggle", "awesome",
            "muskaan", "muskan", "muskurana", "hasi", "hansi", "hasna", "khushi", "khush", "masti", "maza",
            "मुस्कान", "मुस्कुराना", "हंसी", "हँसी", "खुशी", "ख़ुशी", "खुश", "मस्ती", "मज़ा",
        ),
        stems = listOf("smil", "laugh", "happ", "joy", "musk", "hasi", "hansi", "khush", "मुस्क", "हंसी", "हँसी", "खुश", "ख़ुश"),
        emojis = listOf("😊", "😁", "😄", "😃", "😀", "😆", "😂", "🤣", "😇", "🥳", "🤩", "😋", "🤗", "🙌", "👏"),
    ),
    LyricEmojiCategory(
        mood = SongMood.ROMANTIC,
        exactWords = setOf(
            "rose", "roses", "flower", "flowers", "bloom", "blooming", "petal", "petals",
            "garden", "spring", "butterfly", "butterflies", "leaf", "leaves", "tree", "trees",
            "forest", "woods", "mountain", "mountains", "valley", "nature", "green", "autumn",
            "phool", "phul", "gulab", "gulaab", "kali", "bagh", "baag", "bahar", "bahaar",
            "titli", "patte", "ped", "pahad", "pahaad", "wadi", "vaadi", "khushboo", "khushbu", "mahak",
            "फूल", "गुलाब", "कली", "बाग", "बहार", "तितली", "पत्ते", "पेड़", "पहाड़", "वादी", "खुशबू", "महक",
        ),
        stems = listOf("rose", "flow", "bloom", "butterfl", "gard", "mount", "phool", "gulab", "bahar", "titli", "khushb", "फूल", "गुलाब", "तितल", "बहार", "खुशबू"),
        emojis = listOf("🌹", "🌷", "🌸", "🌺", "🌻", "🌼", "💐", "🪷", "🪻", "🦋", "🍃", "🌿", "🍀", "🌱", "🌳", "🌴", "🍁", "🍂"),
    ),
    LyricEmojiCategory(
        mood = SongMood.HAPPY_VIBES,
        exactWords = setOf(
            "music", "song", "songs", "beat", "beats", "bass", "dance", "dancing", "dancer",
            "club", "party", "vibe", "vibes", "rhythm", "sound", "sing", "singing", "singer",
            "voice", "melody", "tempo", "dj", "stage", "concert", "guitar", "piano", "drum",
            "lyrics", "tune", "chorus", "speaker", "volume", "groove",
            "gaana", "gana", "sangeet", "naach", "nach", "nachna", "dhun", "aawaz", "awaaz",
            "mehfil", "jashn", "dhol", "taal", "sur", "raag", "geet", "saaz",
            "गाना", "संगीत", "नाच", "धुन", "आवाज़", "आवाज", "महफ़िल", "महफिल", "जश्न", "ढोल", "ताल", "सुर", "गीत", "साज़",
        ),
        stems = listOf("music", "song", "danc", "part", "sing", "melod", "guit", "pian", "gaana", "sangeet", "naach", "awaaz", "mehfil", "गाना", "संगीत", "नाच", "आवा"),
        emojis = listOf("🎵", "🎶", "🎧", "🎤", "🎸", "🎹", "🥁", "🎷", "🎺", "🎻", "🪩", "🎉", "🎊", "💃", "🕺", "🔊", "📻", "🎙️"),
    ),
    LyricEmojiCategory(
        mood = SongMood.HYPE,
        exactWords = setOf(
            "car", "cars", "drive", "driving", "ride", "riding", "road", "roads", "highway",
            "fast", "speed", "wheel", "wheels", "street", "streets", "city", "town", "bike",
            "motorcycle", "drift", "race", "racing", "flight", "plane", "train", "journey", "trip",
            "gaadi", "gaddi", "gadi", "rasta", "raasta", "sadak", "shehar", "shahar", "safar",
            "manzil", "raahi", "rahi", "musafir", "gali", "galiyan", "tez",
            "गाड़ी", "रास्ता", "सड़क", "शहर", "सफर", "सफ़र", "मंज़िल", "मंजिल", "मुसाफिर", "गली", "गलियां", "तेज़",
        ),
        stems = listOf("driv", "rid", "road", "highw", "speed", "stree", "race", "journ", "gaad", "gadd", "raast", "safar", "manzil", "musaf", "गाड़ी", "रास्त", "सफर", "मंजिल", "मुसाफ"),
        emojis = listOf("🏎️", "🚗", "🚙", "🏍️", "🛵", "🛣️", "🚦", "🌆", "🏙️", "✈️", "🛫", "🚂", "🚢", "🗺️", "🧭", "💨", "🌍"),
    ),
    LyricEmojiCategory(
        mood = SongMood.HYPE,
        exactWords = setOf(
            "king", "queen", "crown", "throne", "money", "cash", "rich", "wealth", "gold",
            "golden", "diamond", "diamonds", "ice", "flex", "boss", "win", "winner", "winning",
            "champion", "power", "empire", "drip", "legend", "royal", "luxury", "famous", "fame",
            "million", "billion", "gucci", "rolex", "level", "top", "goat",
            "raja", "rani", "badshah", "baadshah", "paisa", "paise", "sona", "heera", "jeet",
            "shaan", "sher", "taqat", "takat", "daulat", "shohrat", "sultan", "nawabi", "swag",
            "राजा", "रानी", "बादशाह", "पैसा", "पैसे", "सोना", "हीरा", "जीत", "शान", "शेर", "ताकत", "दौलत", "शोहरत", "सुल्तान",
        ),
        stems = listOf("king", "queen", "crown", "money", "gold", "diam", "boss", "champ", "legen", "royal", "badsh", "paisa", "daulat", "sultan", "बादश", "पैस", "दौलत", "सुल्तान"),
        emojis = listOf("👑", "💎", "💍", "💸", "💰", "💵", "💳", "🏆", "🥇", "🎖️", "🕶️", "😎", "🦁", "🦅", "💯", "🔝", "🥂"),
    ),
    LyricEmojiCategory(
        mood = SongMood.HYPE,
        exactWords = setOf(
            "devil", "demon", "toxic", "poison", "danger", "dangerous", "killer", "kill",
            "blood", "ghost", "crazy", "mad", "wild", "savage", "monster", "villain", "hell",
            "chaos", "psycho", "insane", "angry", "rage", "hate", "revenge", "enemy", "curse",
            "zeher", "zahar", "pagal", "paagal", "deewana", "deewani", "diwana", "junoon",
            "nasha", "nashila", "shaitan", "khatra", "khatarnak", "khoon", "dushman", "badla", "gussa", "tabahi",
            "ज़हर", "जहर", "पागल", "दीवाना", "दीवानी", "जुनून", "नशा", "शैतान", "खतरा", "खून", "दुश्मन", "बदला", "गुस्सा", "तबाही",
        ),
        stems = listOf("devil", "demon", "toxic", "pois", "dang", "kill", "craz", "savag", "monst", "vill", "pagal", "deewan", "junoon", "nasha", "shait", "पागल", "दीवान", "जुनून", "शैतान", "खतर"),
        emojis = listOf("😈", "👿", "💀", "☠️", "👻", "🤡", "🃏", "🌪️", "🐍", "🦂", "🕷️", "🖤", "🩸", "⛓️", "💣", "😤", "😡", "🤯", "🤪"),
    ),
    LyricEmojiCategory(
        mood = SongMood.NIGHT_CHILL,
        exactWords = setOf(
            "dream", "dreams", "dreaming", "sleep", "sleeping", "asleep", "cloud", "clouds",
            "float", "floating", "fly", "flying", "wing", "wings", "high", "free", "freedom",
            "magic", "magical", "wonder", "fantasy", "fairy", "wish", "wishes", "imagine", "breeze", "wind",
            "khwaab", "khwab", "sapna", "sapne", "neend", "nind", "baadal", "badal", "udna",
            "udd", "udaan", "pankh", "aazad", "azad", "aazadi", "jadu", "jaadu", "hawa", "hawayein", "pari",
            "ख़्वाब", "ख्वाब", "सपना", "सपने", "नींद", "बादल", "उड़ना", "उड़ान", "पंख", "आज़ाद", "आजाद", "जादू", "हवा", "हवाएं", "परी",
        ),
        stems = listOf("dream", "sleep", "cloud", "float", "wing", "free", "magic", "khwa", "sapn", "neend", "baad", "udaa", "aaza", "jaad", "ख्वाब", "ख़्वाब", "सपन", "बादल", "उड़", "आजाद", "आज़ाद", "जादू"),
        emojis = listOf("💭", "💤", "😴", "☁️", "⛅", "🕊️", "🦅", "🪽", "🎈", "🪁", "🪄", "🔮", "🦄", "🧚", "🌬️"),
    ),
    LyricEmojiCategory(
        mood = SongMood.NIGHT_CHILL,
        exactWords = setOf(
            "cold", "colder", "ice", "icy", "freeze", "freezing", "frozen", "snow", "snowing",
            "winter", "chill", "chilly", "frost", "shiver", "numb",
            "thand", "thanda", "thandi", "barf", "baraf", "sardi", "sard", "mausam", "kohra", "dhund",
            "ठंड", "ठंडा", "ठंडी", "बर्फ", "बर्फ़", "सर्दी", "सर्द", "मौसम", "कोहरा", "धुंध",
        ),
        stems = listOf("cold", "freez", "froz", "snow", "wint", "chill", "frost", "thand", "barf", "sard", "ठंड", "बर्फ", "सर्द"),
        emojis = listOf("❄️", "🧊", "🥶", "☃️", "⛄", "🌨️", "🌬️", "🏔️", "🫧", "🩵", "🤍"),
    ),
    LyricEmojiCategory(
        mood = SongMood.NIGHT_CHILL,
        exactWords = setOf(
            "time", "clock", "wait", "waiting", "moment", "moments", "second", "seconds",
            "hour", "hours", "minute", "minutes", "always", "never", "yesterday", "tomorrow",
            "today", "memory", "memories", "remember", "past", "future", "forever", "eternity", "story",
            "pal", "waqt", "wakt", "samay", "lamha", "lamhe", "intezaar", "intezar", "kal",
            "aaj", "yaad", "yaadein", "yadein", "kahani", "kahaani", "daastan", "dastan", "umr", "umar", "zindagi",
            "पल", "वक़्त", "वक्त", "समय", "लम्हा", "लम्हे", "इंतज़ार", "इंतजार", "कल", "आज", "याद", "यादें", "कहानी", "दास्तान", "ज़िंदगी", "जिंदगी",
        ),
        stems = listOf("time", "clock", "wait", "momen", "memor", "remem", "waqt", "lamh", "intez", "yaad", "kahan", "zindag", "वक़्त", "वक्त", "लम्ह", "इंतज", "याद", "कहान", "ज़िंदग", "जिंदग"),
        emojis = listOf("⏳", "⌛", "⏰", "🕰️", "⏱️", "♾️", "📸", "🎞️", "📖", "📝", "🔄"),
    ),
    LyricEmojiCategory(
        mood = SongMood.ROMANTIC,
        exactWords = setOf(
            "call", "calling", "phone", "text", "texting", "message", "talk", "talking",
            "tell", "say", "saying", "whisper", "word", "words", "name", "secret", "secrets",
            "ring", "reply", "seen", "chat", "listen", "hear", "silence", "quiet",
            "baat", "baatein", "batein", "naam", "pukaar", "pukar", "bol", "bolo", "sun",
            "suno", "kaha", "kehna", "raaz", "raz", "khamosh", "khamoshi", "chup", "alfaz", "alfaaz", "lafz",
            "बात", "बातें", "नाम", "पुकार", "बोल", "सुन", "सुनो", "कहना", "राज़", "राज", "खामोश", "खामोशी", "चुप", "अल्फ़ाज़", "लफ़्ज़",
        ),
        stems = listOf("call", "phon", "text", "messag", "talk", "whisp", "secr", "baat", "puka", "khamo", "alfaa", "बात", "पुकार", "खामोश", "अल्फ़"),
        emojis = listOf("💬", "📱", "📞", "☎️", "💌", "📩", "🗣️", "🤫", "🤐", "👂", "🔔"),
    ),
    LyricEmojiCategory(
        mood = SongMood.ROMANTIC,
        exactWords = setOf(
            "angel", "angels", "god", "lord", "pray", "prayer", "praying", "bless", "blessed",
            "blessing", "fate", "destiny", "soul", "spirit", "miracle", "faith", "believe", "halo", "karma",
            "khuda", "rab", "rabb", "rabba", "dua", "duaa", "duaayein", "kismat", "qismat",
            "naseeb", "farishta", "ishwar", "bhagwan", "maula", "ibadat", "ibaadat", "rooh", "ruh", "mannat", "sajda",
            "खुदा", "ख़ुदा", "रब", "रब्बा", "दुआ", "किस्मत", "क़िस्मत", "नसीब", "फरिश्ता", "भगवान", "मौला", "इबादत", "रूह", "मन्नत", "सजदा",
        ),
        stems = listOf("angel", "pray", "bless", "destin", "miracl", "khuda", "rabba", "kismat", "qismat", "naseeb", "ibada", "mannat", "sajda", "खुदा", "ख़ुदा", "किस्म", "नसीब", "इबाद", "मन्नत"),
        emojis = listOf("🪽", "🙏", "👼", "😇", "✨", "🕊️", "🕯️", "🧿", "🪬", "🤍", "🌟"),
    ),
    LyricEmojiCategory(
        mood = SongMood.NIGHT_CHILL,
        exactWords = setOf(
            "wine", "drink", "drinks", "drinking", "drunk", "bottle", "glass", "champagne",
            "whiskey", "vodka", "beer", "bar", "cheers", "coffee", "tea", "cup", "sip", "toast",
            "sharab", "sharaab", "jaam", "jam", "paimana", "chai", "peena", "piya", "madhosh", "behosh",
            "शराब", "जाम", "पैमाना", "चाय", "पीना", "मदहोश",
        ),
        stems = listOf("wine", "drink", "drunk", "bottl", "champag", "whisk", "coff", "sharab", "sharaab", "madhos", "शराब", "मदहोश"),
        emojis = listOf("🍷", "🥂", "🍸", "🍹", "🥃", "🍺", "🍾", "☕", "🍵", "🧋", "💨"),
    ),
    LyricEmojiCategory(
        mood = SongMood.ROMANTIC,
        exactWords = setOf(
            "hand", "hands", "touch", "touching", "hold", "holding", "finger", "fingers",
            "promise", "swear", "trust", "together", "side", "close", "closer", "near", "hug",
            "haath", "hath", "haathon", "hathon", "chhuna", "chhua", "thama", "thaam", "wada",
            "waada", "kasam", "qasam", "bharosa", "saath", "sath", "kareeb", "qareeb", "paas", "gale",
            "हाथ", "हाथों", "छूना", "थाम", "वादा", "कसम", "क़सम", "भरोसा", "साथ", "करीब", "क़रीब", "पास", "गले",
        ),
        stems = listOf("hand", "touch", "hold", "promis", "togeth", "haath", "waada", "kasam", "bharos", "karee", "हाथ", "वादा", "कसम", "भरोस", "करीब"),
        emojis = listOf("🤝", "🤞", "🫶", "🫂", "🙌", "👏", "🤙", "✌️", "🤟", "🤌", "🤍"),
    ),
    LyricEmojiCategory(
        mood = SongMood.HYPE,
        exactWords = setOf(
            "war", "fight", "fighting", "battle", "soldier", "warrior", "strong", "stronger",
            "strength", "hustle", "grind", "rise", "rising", "conquer", "victory", "unstoppable",
            "bullet", "gun", "sword", "shield", "target", "beast", "wolf", "tiger", "lion", "fearless",
            "jang", "jung", "ladai", "ladaai", "himmat", "hosla", "hausla", "junoon", "mehnat",
            "yoddha", "shikar", "shikaar", "nishana", "goli", "bandook", "talwar", "baazi",
            "जंग", "लड़ाई", "हिम्मत", "हौसला", "मेहनत", "योद्धा", "शिकार", "निशाना", "गोली", "बंदूक", "तलवार", "बाज़ी",
        ),
        stems = listOf("fight", "battl", "warri", "stron", "hustl", "grind", "victo", "fearl", "himmat", "hausl", "mehnat", "bandook", "लड़ाई", "हिम्मत", "हौसल", "मेहनत"),
        emojis = listOf("⚔️", "🛡️", "🥊", "🏹", "🎯", "💪", "🦾", "🦁", "🐺", "🦅", "🚀", "🏁", "🏆", "🔥", "⚡"),
    ),
    LyricEmojiCategory(
        mood = SongMood.ROMANTIC,
        exactWords = setOf(
            "shy", "blush", "blushing", "cute", "pretty", "beautiful", "gorgeous", "angel",
            "sweet", "sugar", "candy", "chocolate", "cherry", "strawberry", "flirt", "tease",
            "charm", "magic", "crush", "butterflies", "melt", "melting",
            "sharma", "sharm", "sharmili", "pyari", "pyaari", "khubsurat", "khoobsurat",
            "sundar", "ada", "adaayein", "nakhra", "nakhre", "meetha", "meethi", "chori", "ishara",
            "शर्म", "शर्मा", "प्यारी", "खूबसूरत", "ख़ूबसूरत", "सुंदर", "अदा", "नखरे", "नखरा", "मीठा", "मीठी", "इशारा",
        ),
        stems = listOf("blush", "cute", "prett", "beaut", "gorge", "sweet", "flirt", "sharm", "khubsu", "khoobsu", "nakhra", "nakhr", "खूबसूर", "सुंदर", "नखर"),
        emojis = listOf("🫣", "🤭", "😳", "🥺", "🫠", "😏", "😉", "😜", "🥰", "💓", "🎀", "🧸", "🍓", "🍒", "🍯", "🌸"),
    ),
    LyricEmojiCategory(
        mood = SongMood.NIGHT_CHILL,
        exactWords = setOf(
            "mind", "head", "think", "thinking", "overthink", "thought", "thoughts", "confused",
            "dizzy", "spinning", "spiral", "blur", "blurry", "numb", "stuck", "trapped", "question",
            "why", "what", "how", "maybe", "wonder", "doubt", "maze",
            "dimag", "dimaag", "soch", "socha", "sochta", "uljhan", "uljha", "paheli", "sawal",
            "sawaal", "kyun", "kyu", "kaise", "kahan", "bhool", "bhula", "khayal", "khayaal",
            "दिमाग", "सोच", "उलझन", "पहेली", "सवाल", "क्यों", "कैसे", "कहाँ", "भूल", "ख़याल", "ख्याल",
        ),
        stems = listOf("think", "though", "confus", "dizz", "spinn", "quest", "dimaa", "uljh", "sawa", "khayaa", "दिमाग", "उलझ", "सवाल", "खयाल", "ख़याल"),
        emojis = listOf("😵‍💫", "🤯", "🤔", "😶‍🌫️", "🫥", "🫤", "😕", "🙃", "🌀", "💭", "❓"),
    ),
    LyricEmojiCategory(
        mood = SongMood.HAPPY_VIBES,
        exactWords = setOf(
            "home", "house", "room", "door", "window", "friend", "friends", "homie", "homies",
            "bro", "brother", "sister", "family", "crew", "squad", "gang", "team", "people",
            "ghar", "kamra", "darwaza", "khidki", "dost", "dosti", "yaar", "yaari", "bhai",
            "apne", "apna", "parivar", "duniya", "jag",
            "घर", "कमरा", "दरवाज़ा", "खिड़की", "दोस्त", "दोस्ती", "यार", "यारी", "भाई", "अपने", "परिवार", "दुनिया",
        ),
        stems = listOf("home", "hous", "frien", "famil", "squad", "dost", "yaar", "pariv", "duniy", "दोस्त", "यारी", "परिवार", "दुनिया"),
        emojis = listOf("🏠", "🏡", "🫂", "👯", "🫶", "🤝", "🤜", "🤛", "🌍", "❤️", "🎉"),
    ),
    LyricEmojiCategory(
        mood = SongMood.HAPPY_VIBES,
        exactWords = setOf(
            "color", "colors", "colour", "colours", "paint", "red", "blue", "black", "white",
            "pink", "purple", "green", "yellow", "silver", "neon", "art", "picture", "frame", "mirror",
            "rang", "rangeen", "laal", "lal", "neela", "nila", "kala", "kaala", "safed", "gulabi",
            "tasveer", "tasvir", "aaina", "aina", "sheesha", "shisha", "chaandi", "chandi",
            "रंग", "रंगीन", "लाल", "नीला", "काला", "सफेद", "गुलाबी", "तस्वीर", "आईना", "शीशा", "चांदी",
        ),
        stems = listOf("colo", "paint", "pictu", "mirro", "rang", "gulab", "tasve", "aaina", "sheesh", "रंग", "तस्वीर", "आईन", "शीश"),
        emojis = listOf("🌈", "🎨", "🔮", "🪩", "✨", "💫", "🫧", "🦋", "🪞", "🖼️", "💙", "💜", "🩷", "🩵", "🖤", "🤍"),
    ),
)

private val MOOD_FALLBACK_POOLS: Map<SongMood, List<String>> = mapOf(
    SongMood.ROMANTIC to listOf("❤️", "💖", "💗", "💕", "💘", "🫶", "🥰", "😍", "🌹", "🦋", "✨", "🤍", "🩷", "💌", "🫂"),
    SongMood.HEARTBREAK to listOf("💔", "❤️‍🩹", "😢", "🥹", "😔", "🥀", "🖤", "🌧️", "💧", "🌙", "🌫️", "🕯️", "💭", "⏳"),
    SongMood.HYPE to listOf("🔥", "⚡", "💥", "👑", "💎", "😎", "😈", "🚀", "🏆", "💯", "🦁", "🏎️", "🔊", "🪩", "🎯"),
    SongMood.NIGHT_CHILL to listOf("🌙", "✨", "⭐", "🌟", "🌌", "🌃", "🌊", "🫧", "☁️", "💭", "🎧", "🕊️", "🦋", "💫", "🔮"),
    SongMood.HAPPY_VIBES to listOf("🎵", "🎶", "🎧", "✨", "😊", "🥳", "🎉", "🌸", "🌺", "☀️", "🌈", "🦋", "💫", "🪩", "🫶"),
)

private val NON_WORD_REGEX = Regex("[^\\p{L}\\p{N}\\p{M}]")
private val WHITESPACE_REGEX = Regex("\\s+")

private fun extractNormalizedWords(text: String): List<String> =
    text.lowercase()
        .split(WHITESPACE_REGEX)
        .map { it.replace(NON_WORD_REGEX, "") }
        .filter { it.isNotEmpty() }

private fun scoreLineAgainstCategory(
    words: List<String>,
    joinedLine: String,
    category: LyricEmojiCategory,
): Int {
    var score = 0
    for (w in words) {
        if (w in category.exactWords) {
            score += 5
        } else if (w.length >= 3 && category.stems.any { stem -> w.startsWith(stem) || w.contains(stem) }) {
            score += 2
        }
    }
    if (score == 0 && joinedLine.length >= 4) {
        for (w in category.exactWords) {
            if (w.length >= 4 && joinedLine.contains(w)) {
                score += 1
            }
        }
    }
    return score
}

private fun detectDominantMood(vLines: List<VLine>, glosses: List<String?>): SongMood {
    val totals = mutableMapOf(
        SongMood.ROMANTIC to 0,
        SongMood.HEARTBREAK to 0,
        SongMood.HYPE to 0,
        SongMood.NIGHT_CHILL to 0,
        SongMood.HAPPY_VIBES to 0,
    )
    vLines.forEachIndexed { idx, line ->
        val combined = buildString {
            append(line.text)
            val gloss = glosses.getOrNull(idx)
            if (!gloss.isNullOrBlank()) {
                append(' ')
                append(gloss)
            }
        }
        val words = extractNormalizedWords(combined)
        val joined = words.joinToString(" ")
        for (cat in EMOJI_CATEGORIES) {
            totals[cat.mood] = (totals[cat.mood] ?: 0) + scoreLineAgainstCategory(words, joined, cat)
        }
    }
    return totals.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.key ?: SongMood.NIGHT_CHILL
}

private fun buildSongLineEmojis(vLines: List<VLine>, glosses: List<String?>): List<String> {
    if (vLines.isEmpty()) return emptyList()
    val dominantMood = detectDominantMood(vLines, glosses)
    val fallbackPool = MOOD_FALLBACK_POOLS[dominantMood] ?: listOf("🎵", "✨", "🎶", "💫")
    val recent = ArrayDeque<String>()

    return vLines.mapIndexed { index, vLine ->
        val combined = buildString {
            append(vLine.text)
            val gloss = glosses.getOrNull(index)
            if (!gloss.isNullOrBlank()) {
                append(' ')
                append(gloss)
            }
        }
        val words = extractNormalizedWords(combined)
        if (words.isEmpty()) {
            ""
        } else {
            val joined = words.joinToString(" ")
            val bestCategory = EMOJI_CATEGORIES
                .map { cat -> cat to scoreLineAgainstCategory(words, joined, cat) }
                .filter { it.second > 0 }
                .maxByOrNull { it.second }
                ?.first

            val candidates = bestCategory?.emojis ?: fallbackPool
            val seed = ((joined.hashCode() + index * 31) and 0x7FFFFFFF)
            var picked = candidates[seed % candidates.size]

            if (picked in recent && candidates.size > 1) {
                for (offset in 1 until candidates.size) {
                    val alt = candidates[(seed + offset) % candidates.size]
                    if (alt !in recent) {
                        picked = alt
                        break
                    }
                }
            }

            recent.addLast(picked)
            if (recent.size > 4) recent.removeFirst()
            picked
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
                    OutgoingPurpleTop.copy(alpha = 0.72f),
                    OutgoingPurpleBottom.copy(alpha = 0.65f),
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

// ---------- Chat Bubble Row ----------

private data class TimedWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatBubbleLyricRow(
    vLine: VLine,
    nextStartMs: Long?,
    gloss: String?,
    emoji: String,
    posMs: Long,
    isLineActive: Boolean,
    isPast: Boolean,
    alignRight: Boolean,
    latinFirst: Boolean,
    typography: LyricTypography,
    onTap: () -> Unit,
) {
    val swingAngle = remember { Animatable(0f) }
    val popScale = remember { Animatable(1f) }
    val slideY = remember { Animatable(0f) }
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
            val split = vLine.text.trim().split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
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
            isLineActive && alignRight -> OutgoingPurpleBorderActive.copy(alpha = 0.68f)
            isLineActive -> Color.White.copy(alpha = 0.42f)
            alignRight -> OutgoingPurpleBorderDim.copy(alpha = 0.24f)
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
                    OutgoingPurpleTop.copy(alpha = 0.94f),
                    OutgoingPurpleBottom.copy(alpha = 0.88f),
                ),
            )
            alignRight -> Brush.verticalGradient(
                colors = listOf(
                    OutgoingPurpleDimTop.copy(alpha = 0.68f),
                    OutgoingPurpleDimBottom.copy(alpha = 0.56f),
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

    val glowColor = if (alignRight) OutgoingPurpleGlow else Color.White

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
                .drawBehind {
                    if (isLineActive) {
                        val glowRadius = size.maxDimension.coerceAtLeast(1f) * 0.76f
                        drawRoundRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    glowColor.copy(alpha = if (alignRight) 0.36f else 0.20f),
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
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Column(
                horizontalAlignment = if (alignRight) Alignment.End else Alignment.Start,
            ) {
                if (latinFirst && gloss != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(
                            space = 6.dp,
                            alignment = if (alignRight) Alignment.End else Alignment.Start,
                        ),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        LyricPlainText(
                            text = gloss,
                            isLineActive = isLineActive,
                            isBackground = false,
                            typography = typography,
                        )
                        if (emoji.isNotEmpty()) {
                            AnimatedVibeEmoji(
                                emoji = emoji,
                                isLineActive = isLineActive,
                                isBackground = false,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    SecondaryGlossText(
                        text = vLine.text,
                        isLineActive = isLineActive,
                        typography = typography,
                    )
                } else {
                    if (timedWords.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(
                                space = 7.dp,
                                alignment = if (alignRight) Alignment.End else Alignment.Start,
                            ),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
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
                                    typography = typography,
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
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(
                                space = 6.dp,
                                alignment = if (alignRight) Alignment.End else Alignment.Start,
                            ),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            LyricPlainText(
                                text = vLine.text,
                                isLineActive = isLineActive,
                                isBackground = false,
                                typography = typography,
                            )
                            if (emoji.isNotEmpty()) {
                                AnimatedVibeEmoji(
                                    emoji = emoji,
                                    isLineActive = isLineActive,
                                    isBackground = false,
                                )
                            }
                        }
                    }

                    if (bgVocal != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        LyricPlainText(
                            text = bgVocal,
                            isLineActive = isLineActive,
                            isBackground = true,
                            typography = typography,
                        )
                    }

                    if (gloss != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        SecondaryGlossText(
                            text = gloss,
                            isLineActive = isLineActive,
                            typography = typography,
                        )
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
            fontFamily = FontFamily.Default,
            fontStyle = FontStyle.Normal,
            fontSize = if (isBackground) 16.sp else 20.sp,
            lineHeight = if (isBackground) 22.sp else 26.sp,
        ),
    )
}

// ---------- Calligraphy Word & Text Composables ----------

@Composable
private fun AnimatedLyricWord(
    text: String,
    isLineActive: Boolean,
    isWordActive: Boolean,
    isWordSung: Boolean,
    isBackground: Boolean,
    typography: LyricTypography,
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

    val baseSize = if (isBackground) LYRIC_FONT_SIZE_SP - 6f else LYRIC_FONT_SIZE_SP

    BasicText(
        text = text,
        modifier = Modifier.graphicsLayer {
            scaleX = wordScale
            scaleY = wordScale
            translationY = wordLift
        },
        style = TextStyle(
            color = textColor,
            fontFamily = typography.fontFamily,
            fontStyle = typography.fontStyle,
            fontSize = baseSize.sp,
            lineHeight = (baseSize + 8f).sp,
            letterSpacing = 0.3.sp,
            fontWeight = if (isWordActive || isLineActive) FontWeight.Bold else FontWeight.Medium,
            shadow = glowShadow,
        ),
    )
}

@Composable
private fun LyricPlainText(
    text: String,
    isLineActive: Boolean,
    isBackground: Boolean,
    typography: LyricTypography,
) {
    val baseSize = if (isBackground) LYRIC_FONT_SIZE_SP - 6f else LYRIC_FONT_SIZE_SP

    BasicText(
        text = text,
        style = TextStyle(
            color = when {
                isBackground && isLineActive -> Color.White.copy(alpha = 0.78f)
                isBackground -> Color.White.copy(alpha = 0.50f)
                isLineActive -> Color.White
                else -> Color.White.copy(alpha = 0.80f)
            },
            fontFamily = typography.fontFamily,
            fontStyle = typography.fontStyle,
            fontSize = baseSize.sp,
            lineHeight = (baseSize + 8f).sp,
            letterSpacing = 0.3.sp,
            fontWeight = if (isLineActive && !isBackground) FontWeight.Bold else FontWeight.Medium,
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
    typography: LyricTypography,
) {
    BasicText(
        text = text,
        style = TextStyle(
            color = if (isLineActive) Color.White.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.48f),
            fontFamily = typography.fontFamily,
            fontStyle = typography.fontStyle,
            fontSize = (LYRIC_FONT_SIZE_SP - 9f).coerceAtLeast(15f).sp,
            lineHeight = (LYRIC_FONT_SIZE_SP - 3f).coerceAtLeast(21f).sp,
            letterSpacing = 0.25.sp,
            fontWeight = FontWeight.Normal,
        ),
    )
}
