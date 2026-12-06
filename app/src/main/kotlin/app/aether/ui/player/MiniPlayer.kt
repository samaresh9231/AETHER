package app.aether.ui.player

import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.media.audiofx.Visualizer
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.aether.core.designsystem.art.ArtTreatment
import app.aether.core.designsystem.art.TreatedArtwork
import app.aether.core.designsystem.component.Glyph
import app.aether.core.designsystem.component.IconAction
import app.aether.core.designsystem.component.LocalHaptics
import app.aether.core.designsystem.component.Txt
import app.aether.core.designsystem.glass.GlassWeight
import app.aether.core.designsystem.glass.LocalReduceMotion
import app.aether.core.designsystem.glass.liquidGlass
import app.aether.core.designsystem.glass.liquidTouch
import app.aether.core.designsystem.glass.rememberLiquidState
import app.aether.core.designsystem.motion.anchor
import app.aether.core.designsystem.theme.Corners
import app.aether.core.designsystem.theme.Ink
import app.aether.core.designsystem.theme.Type
import app.aether.core.model.PlaybackState
import app.aether.core.model.PlaybackStatus
import app.aether.core.model.Track
import app.aether.ui.LocalActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The song that's playing, wherever you are: a capsule of glass above the rooms. Tap or lift it to
 * open Now Playing (its play and next keys only do what they say); a hairline of light along its
 * foot is where the song has got to. Now Playing grows out of it ([PlayerWindow]), so it says where
 * it and its cover are. [face] draws only what's written on it (no glass, no cover, nothing to
 * touch): the island's copy of it, riding the island's top edge for the first moment of the way.
 */
@Composable
fun MiniPlayer(state: PlaybackState, onOpen: () -> Unit, modifier: Modifier = Modifier, face: Boolean = false) {
    val track = state.current ?: return
    val actions = LocalActions.current
    val haptics = LocalHaptics.current
    val liquid = rememberLiquidState()
    val position = actions.playback.position.collectAsStateWithLifecycle()
    val duration = state.durationMs
    val smokePalette = if (face) DefaultMiniSmokePalette else rememberMiniSmokePalette(track)

    Box(
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .then(
                if (face) Modifier else Modifier
                    .anchor(actions.anchors, PillKey)
                    .semantics { contentDescription = "Now playing: ${track.title}, ${track.artistLine}. Open" }
                    .liquidGlass(Corners.Pill, GlassWeight.Control, liquid)
                    .liquidTouch(liquid, LocalReduceMotion.current, childrenFirst = true) { onOpen() }
                    .pointerInput(Unit) { detectVerticalDragGestures { _, dy -> if (dy < -12) onOpen() } },
            ),
    ) {
        // Tightly contained, audio-reactive volumetric smoke rising inside the glass pill
        if (!face) {
            MiniPlayerSmokeLayer(
                position = position,
                durationMs = duration,
                playing = state.isPlaying,
                palette = smokePalette,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(Corners.Pill),
            )
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp)
                .align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (face) Spacer(Modifier.size(44.dp))
            else TreatedArtwork(
                track.artwork,
                ArtTreatment.Original,
                Modifier
                    .size(44.dp)
                    .anchor(actions.anchors, PillArtKey)
                    .clip(Corners.Pill),
                sizeHintPx = 160,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                app.aether.core.designsystem.component.MarkedLine(track.title, track.explicit, Type.TitleSmall)
                Txt(
                    if (state.status == PlaybackStatus.ERROR) state.error ?: "" else track.artistLine,
                    Type.Meta,
                    color = Ink.Grey,
                    maxLines = 1,
                )
            }
            IconAction(
                if (state.isPlaying || state.status == PlaybackStatus.BUFFERING || state.status == PlaybackStatus.LOADING) Glyph.Pause else Glyph.Play,
                if (state.isPlaying) "Pause" else "Play",
                { if (!face) { haptics.strong(); actions.playback.toggle() } },
            )
            IconAction(Glyph.Next, "Next", { if (!face) { haptics.strong(); actions.playback.next() } })
        }

        // The position is read while drawing: a tick redraws this hairline and nothing else.
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .align(Alignment.BottomCenter)
                .padding(horizontal = 22.dp),
        ) {
            val y = size.height - 1.dp.toPx()
            val fraction = if (duration > 0) (position.value.toFloat() / duration).coerceIn(0f, 1f) else 0f
            val endX = size.width * fraction

            drawLine(
                color = Ink.White.copy(alpha = 0.12f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1.dp.toPx(),
                cap = StrokeCap.Round,
            )

            if (endX > 0.5f) {
                if (!face) {
                    // Subtle backlit glow hugging strictly along the played hairline
                    drawLine(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                smokePalette.secondary.copy(alpha = 0.35f),
                                smokePalette.primary.copy(alpha = 0.58f),
                                smokePalette.highlight.copy(alpha = 0.78f),
                            ),
                            startX = 0f,
                            endX = endX.coerceAtLeast(1f),
                        ),
                        start = Offset(0f, y),
                        end = Offset(endX, y),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                drawLine(
                    brush = if (face) {
                        Brush.horizontalGradient(listOf(Ink.White.copy(alpha = 0.8f), Ink.White.copy(alpha = 0.8f)))
                    } else {
                        Brush.horizontalGradient(
                            colors = listOf(
                                smokePalette.primary.copy(alpha = 0.88f),
                                smokePalette.highlight.copy(alpha = 0.96f),
                                Color.White.copy(alpha = 0.98f),
                            ),
                            startX = 0f,
                            endX = endX.coerceAtLeast(1f),
                        )
                    },
                    start = Offset(0f, y),
                    end = Offset(endX, y),
                    strokeWidth = 1.25.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

// ---------- Live Loudness & Bass Audio Probe ----------

private class MiniAudioProbe {
    @Volatile var liveBass: Float = 0f
    @Volatile var liveLoudness: Float = 0f
    @Volatile var lastLiveNanos: Long = 0L
}

@Composable
private fun rememberMiniAudioProbe(active: Boolean): MiniAudioProbe {
    val probe = remember { MiniAudioProbe() }

    DisposableEffect(active) {
        if (!active) return@DisposableEffect onDispose {}

        val visualizer = runCatching {
            Visualizer(0).apply {
                enabled = false
                val range = Visualizer.getCaptureSizeRange()
                if (range.isNotEmpty()) {
                    captureSize = range[0]
                }
                val captureRate = (Visualizer.getMaxCaptureRate() / 2).coerceAtLeast(1000)
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(
                            visualizer: Visualizer?,
                            waveform: ByteArray?,
                            samplingRate: Int,
                        ) {
                            if (waveform == null || waveform.isEmpty()) return
                            var sumSq = 0.0
                            for (b in waveform) {
                                val sample = ((b.toInt() and 0xFF) - 128) / 128.0
                                sumSq += sample * sample
                            }
                            val rms = sqrt(sumSq / waveform.size).toFloat()
                            val loudness = (rms * 3.1f).coerceIn(0f, 1f)
                            probe.liveLoudness = loudness
                            if (loudness > 0.008f) {
                                probe.lastLiveNanos = System.nanoTime()
                            }
                        }

                        override fun onFftDataCapture(
                            visualizer: Visualizer?,
                            fft: ByteArray?,
                            samplingRate: Int,
                        ) {
                            if (fft == null || fft.size < 16) return
                            // Low frequency bins (sub-bass & punchy kick region)
                            val maxBin = min(7, fft.size / 2 - 1)
                            var bassSum = 0f
                            var count = 0
                            for (k in 1..maxBin) {
                                val re = fft[2 * k].toFloat()
                                val im = fft[2 * k + 1].toFloat()
                                val weight = if (k <= 3) 1.35f else 0.85f
                                bassSum += hypot(re, im) * weight
                                count++
                            }
                            if (count > 0) {
                                val avgMag = bassSum / count
                                val bass = ((avgMag - 6f) / 72f).coerceIn(0f, 1f)
                                probe.liveBass = bass
                                if (bass > 0.015f) {
                                    probe.lastLiveNanos = System.nanoTime()
                                }
                            }
                        }
                    },
                    captureRate,
                    true,
                    true,
                )
                enabled = true
            }
        }.getOrNull()

        onDispose {
            runCatching {
                visualizer?.enabled = false
                visualizer?.release()
            }
        }
    }

    return probe
}

// ---------- Compact Hyper-Realistic Volumetric Smoke Shader ----------

private const val MINI_VOLUMETRIC_SMOKE_AGSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float iProgress;
uniform float iBass;
uniform float iLoudness;
uniform float iInsetX;
uniform float3 iColor1;
uniform float3 iColor2;
uniform float3 iColor3;

float2 rot(float2 p) {
    return float2(p.x * 0.80 - p.y * 0.60, p.x * 0.60 + p.y * 0.80);
}

float hash21(float2 p) {
    p = fract(p * float2(127.1, 311.7));
    p += dot(p, p + 34.23);
    return fract(p.x * p.y);
}

float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm5(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 5; i++) {
        v += a * noise(p);
        p = rot(p) * 2.04 + float2(13.7, 29.3);
        a *= 0.5;
    }
    return v;
}

float fbm3(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 3; i++) {
        v += a * noise(p);
        p = rot(p) * 2.02 + float2(7.1, 19.4);
        a *= 0.5;
    }
    return v;
}

float ridgedFbm(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        float n = 1.0 - abs(noise(p) * 2.0 - 1.0);
        v += a * n * n;
        p = rot(p) * 2.07 + float2(5.3, 14.9);
        a *= 0.5;
    }
    return v;
}

float smokeField(float2 p, float t, float bassBoost) {
    float2 q = float2(
        fbm3(p),
        fbm3(p + float2(4.7, 1.9))
    );
    // Pseudo-curl vortex warp for curling smoke tendrils
    float2 curl = float2(q.y - 0.5, -(q.x - 0.5)) * (0.95 + bassBoost * 0.75);
    float2 r = float2(
        fbm3(p + 2.1 * q + curl + float2(1.3, 7.8) + float2(0.18, 0.26) * t),
        fbm3(p + 2.1 * q - curl + float2(6.9, 2.4) + float2(-0.14, 0.22) * t)
    );
    float body = fbm5(p + 2.35 * r);
    float filaments = ridgedFbm(p * 1.95 + 1.55 * r + float2(0.0, t * 0.34));
    return clamp(body * 0.68 + filaments * 0.44 - 0.20, 0.0, 1.0);
}

half4 main(float2 fragCoord) {
    float w = max(iResolution.x, 1.0);
    float h = max(iResolution.y, 1.0);

    // Coordinates mapped to the played progress bar along the bottom of the pill
    float trackSpan = max(w - iInsetX * 2.0, 1.0);
    float trackX = (fragCoord.x - iInsetX) / trackSpan;
    // yUp = 0 at the bottom hairline, 1 at the top edge of the pill
    float yUp = clamp(1.0 - fragCoord.y / h, 0.0, 1.0);

    // Compact vertical reach: stays low & tight when quiet, billows slightly higher on loudness/bass
    float reach = 0.46 + iLoudness * 0.24 + iBass * 0.18;
    float yNorm = yUp / max(reach, 0.01);
    if (yNorm >= 1.35 || iProgress <= 0.002) {
        return half4(0.0);
    }

    // Soft horizontal mask tied tightly to the played segment (minimal side spread)
    float leftEdge = smoothstep(-0.02, 0.03, trackX);
    float headSoft = 0.035 + yNorm * 0.065 + iBass * 0.03;
    float playedMask = leftEdge * (1.0 - smoothstep(iProgress - 0.015, iProgress + headSoft, trackX));

    // Compact aspect-correct flow coordinates
    float2 uv = float2((fragCoord.x - iInsetX) / h, yUp);
    float t = iTime;
    float2 flowUv = uv * float2(1.65, 2.25);
    flowUv.y -= t * (0.48 + iLoudness * 0.32 + iBass * 0.38);
    flowUv.x -= t * 0.14;

    float d = smokeField(flowUv, t, iBass);
    // Directional light sample closer to the glowing bottom hairline for volumetric 3D self-shadowing
    float dLit = smokeField(flowUv + float2(0.0, 0.14), t, iBass);
    float selfLight = clamp((d - dLit) * 2.4 + 0.55, 0.0, 1.0);

    float density = pow(max(d, 0.0001), 1.28);

    // Vertical falloff keeps the top of the pill crisp and never overly spready
    float verticalFade = exp(-yNorm * (2.05 - iLoudness * 0.42)) * (1.0 - smoothstep(0.72, 1.18, yNorm));
    float baseContact = smoothstep(0.0, 0.06, yUp);

    // Bass-reactive glowing mist pocket right above the moving playback tip
    float tipDx = (trackX - iProgress) * (trackSpan / h);
    float tipDy = (yUp - 0.08 - iBass * 0.06) * 1.45;
    float tipDistSq = tipDx * tipDx + tipDy * tipDy;
    float tipBurst = exp(-tipDistSq * (5.2 - iBass * 2.0)) * (0.38 + iBass * 0.85) * smoothstep(0.0, 0.025, iProgress);

    // Thin incandescent rim haze right along the played bottom hairline
    float rimGlow = exp(-yUp * (12.0 - iBass * 4.2)) * playedMask * (0.42 + iLoudness * 0.32 + iBass * 0.45);

    float energy = 0.62 + iLoudness * 0.38 + iBass * 0.52;
    float smokeBody = playedMask * verticalFade * (0.28 + 1.08 * density) * energy;
    float totalAlpha = clamp((smokeBody * 0.72 + tipBurst * (0.35 + 0.65 * density) * 0.65 + rimGlow * 0.55) * (0.45 + 0.55 * baseContact), 0.0, 0.90);

    // Hyper-realistic backlit volumetric shading: deep shadow folds -> rich cover hue -> bright lit rim
    float3 shadowTint = iColor2 * 0.38;
    float3 midTint = mix(iColor2, iColor1, clamp(d * 1.25, 0.0, 1.0));
    float3 litTint = mix(midTint, iColor3, clamp(selfLight * 0.72 + (1.0 - yNorm) * 0.35, 0.0, 1.0));
    float3 volumetricRgb = mix(shadowTint, litTint, clamp(0.32 + selfLight * 0.68, 0.0, 1.0));

    float hotCore = clamp(rimGlow * 0.80 + tipBurst * 0.70, 0.0, 1.0);
    float3 finalRgb = mix(volumetricRgb, mix(iColor3, float3(1.0), 0.42), hotCore * 0.58);

    return half4(clamp(finalRgb, 0.0, 1.0) * totalAlpha, totalAlpha);
}
"""

@Composable
private fun MiniPlayerSmokeLayer(
    position: State<Long>,
    durationMs: Long,
    playing: Boolean,
    palette: CoverMiniSmokePalette,
    modifier: Modifier = Modifier,
) {
    val reduce = LocalReduceMotion.current
    val probe = rememberMiniAudioProbe(active = playing && !reduce)

    var smokeClock by remember { mutableFloatStateOf(0f) }
    var smoothBass by remember { mutableFloatStateOf(0f) }
    var smoothLoudness by remember { mutableFloatStateOf(0f) }

    val smokeShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(MINI_VOLUMETRIC_SMOKE_AGSL) }.getOrNull()
        } else {
            null
        }
    }

    LaunchedEffect(playing, reduce) {
        if (!playing || reduce) {
            // Gently relax bass & loudness energy down when paused
            var last = withFrameNanos { it }
            while (smoothBass > 0.004f || smoothLoudness > 0.004f) {
                val now = withFrameNanos { it }
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
                val decay = (1f - dt * 5.5f).coerceIn(0f, 1f)
                smoothBass *= decay
                smoothLoudness *= decay
            }
            smoothBass = 0f
            smoothLoudness = 0f
            return@LaunchedEffect
        }

        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
            last = now

            val hasLiveAudio = (now - probe.lastLiveNanos) < 600_000_000L
            val targetBass: Float
            val targetLoudness: Float

            if (hasLiveAudio) {
                targetBass = probe.liveBass
                targetLoudness = probe.liveLoudness
            } else {
                // Smooth fallback audio envelope synchronized to playback clock if Visualizer is restricted
                val sec = position.value / 1000f
                val kickWave = ((sin(sec * 2f * PI.toFloat() * 1.95f) + 1f) * 0.5f).pow(4.2f)
                val subWave = ((sin(sec * 2f * PI.toFloat() * 0.975f + 0.7f) + 1f) * 0.5f).pow(2.4f)
                val phrase = 0.42f + 0.38f * ((sin(sec * 0.52f) + 1f) * 0.5f) +
                    0.20f * ((sin(sec * 1.31f + 1.2f) + 1f) * 0.5f)
                targetBass = (kickWave * 0.72f + subWave * 0.28f).coerceIn(0f, 1f)
                targetLoudness = (phrase * 0.72f + kickWave * 0.28f).coerceIn(0.18f, 1f)
            }

            // Fast attack on bass hits, silky organic release for natural smoke momentum
            val bassLerp = if (targetBass > smoothBass) (dt * 18f) else (dt * 5.8f)
            val loudLerp = if (targetLoudness > smoothLoudness) (dt * 9f) else (dt * 3.8f)
            smoothBass += (targetBass - smoothBass) * bassLerp.coerceIn(0f, 1f)
            smoothLoudness += (targetLoudness - smoothLoudness) * loudLerp.coerceIn(0f, 1f)

            smokeClock += dt * (0.85f + smoothLoudness * 0.55f + smoothBass * 0.75f)
        }
    }

    Canvas(modifier) {
        if (size.width <= 1f || size.height <= 1f) return@Canvas
        val fraction = if (durationMs > 0L) (position.value.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        if (fraction <= 0.002f) return@Canvas

        val insetPx = 22.dp.toPx()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && smokeShader != null) {
            smokeShader.setFloatUniform("iResolution", size.width, size.height)
            smokeShader.setFloatUniform("iTime", smokeClock)
            smokeShader.setFloatUniform("iProgress", fraction)
            smokeShader.setFloatUniform("iBass", smoothBass)
            smokeShader.setFloatUniform("iLoudness", smoothLoudness)
            smokeShader.setFloatUniform("iInsetX", insetPx)
            smokeShader.setFloatUniform("iColor1", palette.primary.red, palette.primary.green, palette.primary.blue)
            smokeShader.setFloatUniform("iColor2", palette.secondary.red, palette.secondary.green, palette.secondary.blue)
            smokeShader.setFloatUniform("iColor3", palette.highlight.red, palette.highlight.green, palette.highlight.blue)
            drawRect(brush = ShaderBrush(smokeShader), size = size)
        } else {
            // Compact multi-puff fallback for Android 12 and below
            val span = (size.width - insetPx * 2f).coerceAtLeast(1f)
            val playedX = insetPx + span * fraction
            val puffCount = 5
            for (i in 0 until puffCount) {
                val anchor = (i + 0.5f) / puffCount
                if (anchor > fraction + 0.08f) continue
                val fade = ((fraction - anchor + 0.12f) / 0.16f).coerceIn(0f, 1f)
                val phase = i * 1.47f
                val swayX = sin(smokeClock * 1.15f + phase) * 8.dp.toPx()
                val lift = (10f + smoothLoudness * 14f + smoothBass * 12f).dp.toPx()
                val cx = insetPx + span * anchor + swayX
                val cy = size.height - lift * (0.45f + 0.35f * ((sin(smokeClock * 0.9f + phase) + 1f) * 0.5f))
                val r = (18f + smoothBass * 10f + smoothLoudness * 8f).dp.toPx()
                val peak = (0.28f + smoothLoudness * 0.16f + smoothBass * 0.22f) * fade
                scale(scaleX = 1.65f, scaleY = 0.78f, pivot = Offset(cx, cy)) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                palette.highlight.copy(alpha = (peak * 0.75f).coerceIn(0f, 0.55f)),
                                palette.primary.copy(alpha = peak.coerceIn(0f, 0.48f)),
                                Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = r.coerceAtLeast(1f),
                        ),
                        radius = r.coerceAtLeast(1f),
                        center = Offset(cx, cy),
                    )
                }
            }
            val tipR = (16f + smoothBass * 12f).dp.toPx().coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.highlight.copy(alpha = (0.42f + smoothBass * 0.36f).coerceIn(0f, 0.80f)),
                        palette.primary.copy(alpha = (0.24f + smoothBass * 0.20f).coerceIn(0f, 0.50f)),
                        Color.Transparent,
                    ),
                    center = Offset(playedX, size.height - 2.dp.toPx()),
                    radius = tipR,
                ),
                radius = tipR,
                center = Offset(playedX, size.height - 2.dp.toPx()),
            )
        }
    }
}

// ---------- Cover-Art Palette Extraction for MiniPlayer ----------

private data class CoverMiniSmokePalette(
    val primary: Color,
    val secondary: Color,
    val highlight: Color,
)

private val DefaultMiniSmokePalette = CoverMiniSmokePalette(
    primary = Color(0xFFB8C4D8),
    secondary = Color(0xFF7B8AA3),
    highlight = Color(0xFFE6EDF7),
)

@Composable
private fun rememberMiniSmokePalette(track: Track): CoverMiniSmokePalette {
    val picture = app.aether.core.designsystem.art.rememberPicture(
        track.artwork.url(160),
        160,
    )
    var target by remember { mutableStateOf(DefaultMiniSmokePalette) }

    LaunchedEffect(track.id, picture) {
        val img = picture ?: return@LaunchedEffect
        val extracted = withContext(Dispatchers.Default) {
            runCatching { extractMiniSmokePalette(img.asAndroidBitmap()) }.getOrNull()
        }
        if (extracted != null) target = extracted
    }

    val c1 by animateColorAsState(target.primary, tween(850), label = "miniSmokePrimary")
    val c2 by animateColorAsState(target.secondary, tween(850), label = "miniSmokeSecondary")
    val c3 by animateColorAsState(target.highlight, tween(850), label = "miniSmokeHighlight")
    return CoverMiniSmokePalette(c1, c2, c3)
}

private fun extractMiniSmokePalette(source: Bitmap): CoverMiniSmokePalette {
    val needsCopy = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && source.config == Bitmap.Config.HARDWARE
    val soft = if (needsCopy) {
        source.copy(Bitmap.Config.ARGB_8888, false) ?: return DefaultMiniSmokePalette
    } else {
        source
    }

    try {
        val w = soft.width
        val h = soft.height
        if (w <= 0 || h <= 0) return DefaultMiniSmokePalette

        val bucketCount = 24
        val weights = FloatArray(bucketCount)
        val sumR = FloatArray(bucketCount)
        val sumG = FloatArray(bucketCount)
        val sumB = FloatArray(bucketCount)

        val stepX = (w / 16).coerceAtLeast(1)
        val stepY = (h / 16).coerceAtLeast(1)
        var maxSat = 0f

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val argb = soft.getPixel(x, y)
                val r = ((argb shr 16) and 0xFF) / 255f
                val g = ((argb shr 8) and 0xFF) / 255f
                val b = (argb and 0xFF) / 255f
                val (hue, sat, value) = miniRgbToHsv(r, g, b)
                if (sat > maxSat) maxSat = sat

                if (value > 0.12f && (sat > 0.14f || value < 0.92f)) {
                    val bin = ((hue / 360f) * bucketCount).toInt().coerceIn(0, bucketCount - 1)
                    val satWeight = 0.25f + sat * sat * 3.4f
                    val valWeight = 1f - abs(value - 0.58f) * 0.7f
                    val weight = satWeight * valWeight.coerceAtLeast(0.15f)
                    weights[bin] += weight
                    sumR[bin] += r * weight
                    sumG[bin] += g * weight
                    sumB[bin] += b * weight
                }
                x += stepX
            }
            y += stepY
        }

        if (maxSat < 0.15f) return DefaultMiniSmokePalette

        val primaryBin = weights.indices.maxByOrNull { weights[it] } ?: return DefaultMiniSmokePalette
        if (weights[primaryBin] <= 0.001f) return DefaultMiniSmokePalette

        val pR = sumR[primaryBin] / weights[primaryBin]
        val pG = sumG[primaryBin] / weights[primaryBin]
        val pB = sumB[primaryBin] / weights[primaryBin]
        val primary = miniLiftColor(pR, pG, pB, minVal = 0.72f, maxVal = 0.96f, satBoost = 1.24f)

        var secondaryBin = -1
        var bestSecondaryWeight = 0f
        for (i in 0 until bucketCount) {
            val dist = min(abs(i - primaryBin), bucketCount - abs(i - primaryBin))
            if (dist >= 3 && weights[i] > bestSecondaryWeight) {
                bestSecondaryWeight = weights[i]
                secondaryBin = i
            }
        }

        val secondary = if (secondaryBin >= 0 && bestSecondaryWeight > weights[primaryBin] * 0.14f) {
            val sR = sumR[secondaryBin] / weights[secondaryBin]
            val sG = sumG[secondaryBin] / weights[secondaryBin]
            val sB = sumB[secondaryBin] / weights[secondaryBin]
            miniLiftColor(sR, sG, sB, minVal = 0.56f, maxVal = 0.86f, satBoost = 1.12f)
        } else {
            val (h0, s0, v0) = miniRgbToHsv(primary.red, primary.green, primary.blue)
            miniHsvToColor((h0 + 26f) % 360f, (s0 * 0.88f).coerceIn(0.28f, 0.90f), (v0 * 0.80f).coerceIn(0.46f, 0.84f))
        }

        val (hP, sP, _) = miniRgbToHsv(primary.red, primary.green, primary.blue)
        val highlight = miniHsvToColor(
            h = hP,
            s = (sP * 0.48f).coerceIn(0.14f, 0.55f),
            v = 0.98f,
        )

        return CoverMiniSmokePalette(primary = primary, secondary = secondary, highlight = highlight)
    } finally {
        if (needsCopy && soft !== source) soft.recycle()
    }
}

private fun miniLiftColor(
    r: Float,
    g: Float,
    b: Float,
    minVal: Float,
    maxVal: Float,
    satBoost: Float,
): Color {
    val (h, s, v) = miniRgbToHsv(r, g, b)
    val boostedSat = (s * satBoost).coerceIn(0.26f, 0.92f)
    val boostedVal = v.coerceIn(minVal, maxVal)
    return miniHsvToColor(h, boostedSat, boostedVal)
}

private fun miniRgbToHsv(r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val delta = maxC - minC
    val h = when {
        delta < 0.0001f -> 0f
        maxC == r -> 60f * (((g - b) / delta) % 6f)
        maxC == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }.let { if (it < 0f) it + 360f else it }
    val s = if (maxC < 0.0001f) 0f else delta / maxC
    return Triple(h, s, maxC)
}

private fun miniHsvToColor(h: Float, s: Float, v: Float): Color {
    val c = v * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = v - c
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(
        red = (r1 + m).coerceIn(0f, 1f),
        green = (g1 + m).coerceIn(0f, 1f),
        blue = (b1 + m).coerceIn(0f, 1f),
        alpha = 1f,
    )
}
