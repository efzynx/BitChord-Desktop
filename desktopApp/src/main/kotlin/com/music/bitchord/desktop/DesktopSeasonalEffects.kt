package com.music.bitchord.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Park
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposeShader
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.LocalUiAnimationsActive
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Shared animation phase lambda (seconds) for seasonal effects. Reading it only inside
 * [DrawScope] invalidates draw passes without triggering Compose recomposition.
 */
internal val LocalDesktopSeasonalClock = staticCompositionLocalOf<() -> Float> { { 0.8f } }

/**
 * Drives a single root animation clock for seasonal visuals ([LocalDesktopSeasonalClock]) so
 * freezing glass rime, fairy lights, and frost crystals animate without per-widget timers.
 */
@Composable
internal fun ProvideDesktopSeasonalClock(
    theme: ResolvedSeasonalTheme,
    visualEffects: Boolean,
    content: @Composable () -> Unit,
) {
    val animationsActive = LocalUiAnimationsActive.current
    var clockSec by remember { mutableFloatStateOf(0.8f) }
    LaunchedEffect(animationsActive, theme, visualEffects) {
        if (!animationsActive || !visualEffects || theme == ResolvedSeasonalTheme.NONE) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { nowNs ->
                if (lastNs != 0L) {
                    val deltaSec = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    clockSec = (clockSec + deltaSec) % 3_600f
                }
                lastNs = nowNs
            }
        }
    }
    CompositionLocalProvider(LocalDesktopSeasonalClock provides { clockSec }) {
        content()
    }
}

private object DesktopSeasonalShaders {
    private const val NOISE_HELPERS_SKSL = """
        float hash21(float2 p) {
            float3 p3 = fract(float3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        float noise2(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);
            float2 u = f * f * (3.0 - 2.0 * f);
            float a = hash21(i);
            float b = hash21(i + float2(1.0, 0.0));
            float c = hash21(i + float2(0.0, 1.0));
            float d = hash21(i + float2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float frostFbm(float2 p) {
            float v = 0.0;
            float amp = 0.52;
            for (int i = 0; i < 4; i++) {
                v += amp * noise2(p);
                p = float2(p.x * 1.62 - p.y * 1.24, p.x * 1.24 + p.y * 1.62);
                amp *= 0.5;
            }
            return v;
        }
    """

    private const val WINTER_FROST_GLASS_SKSL = """
        uniform float2 size;
        uniform float4 cornerRadii;
        uniform float frostIntensity;
        uniform float frostSpread;
        uniform float seedBias;
        uniform float isDark;

        float radiusAt(float2 coord, float4 radii) {
            if (coord.x >= 0.0) {
                if (coord.y <= 0.0) return radii.y;
                else return radii.z;
            } else {
                if (coord.y <= 0.0) return radii.x;
                else return radii.w;
            }
        }

        float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
            float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
            float outside = length(max(cornerCoord, 0.0)) - radius;
            float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
            return outside + inside;
        }

        $NOISE_HELPERS_SKSL

        half4 main(float2 coord) {
            float2 halfSize = max(size * 0.5, float2(1.0));
            float2 centered = coord - halfSize;
            float radius = radiusAt(centered, cornerRadii);
            float sd = sdRoundedRect(centered, halfSize, radius);
            float insetDist = max(-sd, 0.0);

            float2 norm = centered / halfSize;
            float tlBias = clamp(-norm.x, 0.0, 1.0) * clamp(-norm.y, 0.0, 1.0);
            float trBias = clamp(norm.x, 0.0, 1.0) * clamp(-norm.y, 0.0, 1.0);
            float blBias = clamp(-norm.x, 0.0, 1.0) * clamp(norm.y, 0.0, 1.0);
            float brBias = clamp(norm.x, 0.0, 1.0) * clamp(norm.y, 0.0, 1.0);
            float cornerAsym = tlBias * 0.92 + trBias * 1.32 + blBias * 1.18 + brBias * 0.76;

            float2 warp = float2(
                frostFbm(coord * 0.024 + float2(seedBias, 11.7)),
                frostFbm(coord * 0.024 + float2(29.3, seedBias * 0.7))
            );
            float spread = clamp(frostSpread, 0.35, 2.25);
            float reach = mix(9.0, 22.0, clamp(spread * 0.55, 0.0, 1.2)) * spread;
            float warpedDist = max(insetDist - (warp.x - 0.42) * 10.0 * spread, 0.0);
            float borderBand = 1.0 - smoothstep(0.0, reach, warpedDist);

            float crystalN = frostFbm((coord + warp * 18.0) * 0.058 + seedBias);
            float featherN = 1.0 - abs(2.0 * noise2((coord + warp * 11.0) * 0.145) - 1.0);
            float fineGrain = noise2(coord * 0.34 + warp * 6.0);

            float frostPlume = smoothstep(
                0.44 - clamp(frostIntensity, 0.25, 2.0) * 0.06,
                0.90,
                crystalN * 0.72 + featherN * 0.30 + borderBand * 0.36 + cornerAsym * 0.24
            );
            float rimCrust = 1.0 - smoothstep(0.0, 4.0 + spread * 2.5, insetDist + (warp.y - 0.45) * 2.5);

            float intensityScale = clamp(frostIntensity, 0.20, 2.10);
            float baseMax = (isDark > 0.5 ? 0.18 : 0.28) * clamp(intensityScale, 0.25, 1.85);
            float iceAlpha = clamp(
                (rimCrust * (isDark > 0.5 ? 0.14 : 0.22) +
                    frostPlume * (borderBand * 0.11 + cornerAsym * 0.08 * clamp(spread, 0.4, 1.8)) +
                    borderBand * 0.05 * (0.55 + 0.45 * fineGrain)) * intensityScale,
                0.0,
                baseMax
            );
            half3 glacierTint = mix(
                half3(0.88, 0.96, 1.0),
                half3(0.985, 0.996, 1.0),
                clamp(rimCrust * 0.65 + fineGrain * 0.35, 0.0, 1.0)
            );
            return half4(glacierTint * half(iceAlpha), half(iceAlpha));
        }
    """

    private const val WINDOW_FROST_OVERLAY_SKSL = """
        uniform float2 size;
        uniform float intensity;
        uniform float frostSpread;
        uniform float isDark;

        $NOISE_HELPERS_SKSL

        half4 main(float2 coord) {
            float2 norm = coord / max(size, float2(1.0));
            float2 warp = float2(
                frostFbm(coord * 0.0085 + float2(5.1, 17.3)),
                frostFbm(coord * 0.0085 + float2(41.9, 9.2))
            );

            float dLeft = norm.x;
            float dRight = 1.0 - norm.x;
            float dTop = norm.y;
            float dBot = 1.0 - norm.y;

            float spread = clamp(frostSpread, 0.35, 2.15);
            // Asymmetric corner & perimeter frost controlled smoothly by frostSpread.
            float cTL = 1.0 - smoothstep(0.0, (0.095 + intensity * 0.045) * spread + (warp.x - 0.5) * 0.04 * spread, length(float2(dLeft * 0.94, dTop * 1.12)));
            float cTR = 1.0 - smoothstep(0.0, (0.120 + intensity * 0.055) * spread + (warp.y - 0.5) * 0.045 * spread, length(float2(dRight * 0.88, dTop * 0.98)));
            float cBL = 1.0 - smoothstep(0.0, (0.110 + intensity * 0.052) * spread + (warp.x - 0.4) * 0.04 * spread, length(float2(dLeft * 0.92, dBot * 0.96)));
            float cBR = 1.0 - smoothstep(0.0, (0.085 + intensity * 0.040) * spread + (warp.y - 0.45) * 0.035 * spread, length(float2(dRight * 1.05, dBot * 1.08)));

            float edgeDepth = (0.013 + intensity * 0.012) * spread;
            float eTop = 1.0 - smoothstep(0.0, edgeDepth + (warp.x - 0.48) * 0.016 * spread, dTop);
            float eBot = 1.0 - smoothstep(0.0, edgeDepth * 0.88 + (warp.y - 0.48) * 0.014 * spread, dBot);
            float eLeft = 1.0 - smoothstep(0.0, edgeDepth * 0.65 + (warp.y - 0.5) * 0.012 * spread, dLeft);
            float eRight = 1.0 - smoothstep(0.0, edgeDepth * 0.70 + (warp.x - 0.5) * 0.012 * spread, dRight);

            float frostMask = clamp(max(max(cTL, cTR), max(cBL, cBR)) * 0.88 + max(max(eTop, eBot), max(eLeft, eRight)) * 0.48, 0.0, 1.0);
            if (frostMask <= 0.004) {
                return half4(0.0);
            }

            float2 crystalCoord = coord + warp * 32.0;
            float fbmCrystal = frostFbm(crystalCoord * 0.042);
            float ridge = 1.0 - abs(2.0 * noise2(crystalCoord * 0.13) - 1.0);
            float micro = noise2(coord * 0.30 + warp * 10.0);

            float veins = smoothstep(0.46, 0.90, fbmCrystal * 0.64 + ridge * 0.42 + frostMask * 0.22);
            float haze = pow(smoothstep(0.10, 0.98, frostMask), 1.65);

            float maxAlpha = (isDark > 0.5 ? 0.095 : 0.135) * clamp(intensity, 0.20, 2.25);
            float alpha = clamp((haze * 0.38 + veins * 0.54 * haze + micro * 0.10 * haze) * maxAlpha, 0.0, maxAlpha);

            half3 iceWhite = mix(half3(0.88, 0.96, 1.0), half3(0.99, 0.998, 1.0), clamp(veins * 0.72 + micro * 0.28, 0.0, 1.0));
            return half4(iceWhite * half(alpha), half(alpha));
        }
    """

    val winterFrostEffect: RuntimeEffect? by lazy {
        runCatching { RuntimeEffect.makeForShader(WINTER_FROST_GLASS_SKSL) }.getOrNull()
    }

    val windowFrostOverlayEffect: RuntimeEffect? by lazy {
        runCatching { RuntimeEffect.makeForShader(WINDOW_FROST_OVERLAY_SKSL) }.getOrNull()
    }
}

private fun seasonalCornerRadii(
    shape: Shape,
    size: Size,
    density: Density,
    layoutDirection: LayoutDirection,
): FloatArray {
    val maxRadius = size.minDimension / 2f
    val cornerShape = shape as? CornerBasedShape ?: return FloatArray(4) { maxRadius.coerceAtMost(12f) }
    val isLtr = layoutDirection == LayoutDirection.Ltr
    val tl = if (isLtr) cornerShape.topStart.toPx(size, density) else cornerShape.topEnd.toPx(size, density)
    val tr = if (isLtr) cornerShape.topEnd.toPx(size, density) else cornerShape.topStart.toPx(size, density)
    val br = if (isLtr) cornerShape.bottomEnd.toPx(size, density) else cornerShape.bottomStart.toPx(size, density)
    val bl = if (isLtr) cornerShape.bottomStart.toPx(size, density) else cornerShape.bottomEnd.toPx(size, density)
    return floatArrayOf(
        tl.coerceAtMost(maxRadius),
        tr.coerceAtMost(maxRadius),
        br.coerceAtMost(maxRadius),
        bl.coerceAtMost(maxRadius),
    )
}

/**
 * Adds a stationary milky-white hoarfrost glaze and organic asymmetric ice crystallization on glass
 * panes in Winter mode, or a subtle gold/crimson festive bevel in Christmas mode.
 * Draws the frost mist behind foreground text/controls so typography stays sharp.
 */
internal fun Modifier.desktopSeasonalGlassFrost(
    shape: Shape,
    frostStrength: Float = 1.0f,
    seedBias: Float = 13.5f,
): Modifier = composed {
    val theme = LocalDesktopSeasonalTheme.current
    val visualEffects by DesktopAppearanceSettings.seasonalVisualEffects.collectAsState()
    val frostIntensitySetting by DesktopAppearanceSettings.seasonalFrostIntensity.collectAsState()
    val frostSpreadSetting by DesktopAppearanceSettings.seasonalFrostSpread.collectAsState()
    val christmasGlowSetting by DesktopAppearanceSettings.seasonalChristmasGlow.collectAsState()
    val isDark = DesktopIsDark
    val clock = LocalDesktopSeasonalClock.current
    if (theme == ResolvedSeasonalTheme.NONE || !visualEffects) return@composed this

    val effectiveFrostIntensity = frostStrength * frostIntensitySetting
    val effectiveFrostSpread = frostSpreadSetting

    this.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val clipPath = Path().also { path ->
            when (outline) {
                is Outline.Rounded -> path.addRoundRect(outline.roundRect)
                is Outline.Generic -> path.addPath(outline.path)
                is Outline.Rectangle -> Unit
            }
        }
        val radii = seasonalCornerRadii(shape, size, this, layoutDirection)
        val winterShaderBrush = if (theme == ResolvedSeasonalTheme.WINTER && size.width >= 2f && size.height >= 2f) {
            DesktopSeasonalShaders.winterFrostEffect?.let { effect ->
                runCatching {
                    val builder = RuntimeShaderBuilder(effect).apply {
                        uniform("size", size.width, size.height)
                        uniform("cornerRadii", radii[0], radii[1], radii[2], radii[3])
                        uniform("frostIntensity", effectiveFrostIntensity)
                        uniform("frostSpread", effectiveFrostSpread)
                        uniform("seedBias", seedBias)
                        uniform("isDark", if (isDark) 1f else 0f)
                    }
                    ShaderBrush(builder.makeShader().asComposeShader())
                }.getOrNull()
            }
        } else {
            null
        }

        onDrawWithContent {
            if (size.width >= 2f && size.height >= 2f) {
                val canvas = drawContext.canvas
                canvas.save()
                when (outline) {
                    is Outline.Rectangle -> canvas.clipRect(outline.rect)
                    is Outline.Rounded, is Outline.Generic -> canvas.clipPath(clipPath)
                }
                when (theme) {
                    ResolvedSeasonalTheme.WINTER -> {
                        if (winterShaderBrush != null) {
                            drawOutline(outline = outline, brush = winterShaderBrush)
                        } else {
                            drawWinterAsymmetricFrostFallback(outline, effectiveFrostIntensity, effectiveFrostSpread, isDark)
                        }
                    }
                    ResolvedSeasonalTheme.CHRISTMAS -> {
                        val glow = christmasGlowSetting.coerceIn(0.25f, 2.0f)
                        val goldGlow = Color(0xFFFDE68A).copy(alpha = ((if (isDark) 0.08f else 0.12f) * glow).coerceAtMost(0.26f))
                        val pineGlow = Color(0xFF15803D).copy(alpha = ((if (isDark) 0.11f else 0.07f) * glow).coerceAtMost(0.26f))
                        drawOutline(
                            outline = outline,
                            brush = Brush.linearGradient(
                                colors = listOf(pineGlow, Color.Transparent, goldGlow),
                                start = Offset.Zero,
                                end = Offset(size.width, size.height),
                            ),
                        )
                    }
                    ResolvedSeasonalTheme.NONE -> Unit
                }
                canvas.restore()
            }

            drawContent()

            if (size.width >= 2f && size.height >= 2f) {
                val canvas = drawContext.canvas
                canvas.save()
                when (outline) {
                    is Outline.Rectangle -> canvas.clipRect(outline.rect)
                    is Outline.Rounded, is Outline.Generic -> canvas.clipPath(clipPath)
                }
                when (theme) {
                    ResolvedSeasonalTheme.WINTER -> {
                        val whiteFrost = if (isDark) Color(0xFFF2FAFF) else Color(0xFFFFFFFF)
                        val iceCyan = if (isDark) Color(0xFFBAE6FD) else Color(0xFF7DD3FC)
                        val rimMult = effectiveFrostIntensity.coerceIn(0.25f, 1.85f)
                        drawOutline(
                            outline = outline,
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    whiteFrost.copy(alpha = (0.26f * rimMult).coerceAtMost(0.55f)),
                                    iceCyan.copy(alpha = (0.14f * rimMult).coerceAtMost(0.30f)),
                                    whiteFrost.copy(alpha = (0.21f * rimMult).coerceAtMost(0.45f)),
                                ),
                                start = Offset.Zero,
                                end = Offset(size.width, size.height),
                            ),
                            style = Stroke(width = 1.1.dp.toPx()),
                        )
                    }
                    ResolvedSeasonalTheme.CHRISTMAS -> {
                        val t = clock()
                        val glow = christmasGlowSetting.coerceIn(0.25f, 2.0f)
                        val shimmer = (0.72f + 0.28f * sin(t * 1.3f)) * glow
                        drawOutline(
                            outline = outline,
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFFFACC15).copy(alpha = (0.34f * shimmer).coerceAtMost(0.68f)),
                                    Color(0xFFEF4444).copy(alpha = (0.22f * glow).coerceAtMost(0.45f)),
                                    Color(0xFF22C55E).copy(alpha = (0.26f * shimmer).coerceAtMost(0.55f)),
                                ),
                                start = Offset.Zero,
                                end = Offset(size.width, size.height),
                            ),
                            style = Stroke(width = 1.35.dp.toPx()),
                        )
                    }
                    ResolvedSeasonalTheme.NONE -> Unit
                }
                canvas.restore()
            }
        }
    }
}

private fun DrawScope.drawWinterAsymmetricFrostFallback(
    outline: Outline,
    frostIntensity: Float,
    frostSpread: Float,
    isDark: Boolean,
) {
    val whiteMist = if (isDark) Color(0xFFF0F9FF) else Color.White
    val baseRadius = (size.minDimension * 0.36f * frostSpread.coerceIn(0.4f, 1.8f)).coerceAtLeast(20.dp.toPx())
    val mistAlpha = (if (isDark) 0.10f else 0.18f) * frostIntensity.coerceIn(0.25f, 1.8f)
    listOf(
        Triple(Offset(size.width * 0.04f, 0f), baseRadius * 0.88f, 0.85f),
        Triple(Offset(size.width, size.height * 0.06f), baseRadius * 1.22f, 1.0f),
        Triple(Offset(0f, size.height * 0.94f), baseRadius * 1.10f, 0.92f),
        Triple(Offset(size.width * 0.96f, size.height), baseRadius * 0.74f, 0.68f),
    ).forEach { (center, radius, weight) ->
        drawOutline(
            outline = outline,
            brush = Brush.radialGradient(
                colors = listOf(whiteMist.copy(alpha = (mistAlpha * weight).coerceAtMost(0.45f)), Color.Transparent),
                center = center,
                radius = radius,
            ),
        )
    }
}

@Immutable
internal data class SnowflakeSpec(
    val xFraction: Float,
    val yPhase: Float,
    val depth: Float,
    val radiusDp: Float,
    val fallSpeed: Float,
    val swayAmplitudeDp: Float,
    val swayFreq: Float,
    val swayPhase: Float,
    val alphaFactor: Float,
    val crystalline: Boolean,
    val warmGoldTint: Boolean,
)

internal object DesktopSeasonalParticles {

    private const val MAX_PARTICLES = 104

    val pool: List<SnowflakeSpec> by lazy {
        val rng = Random(2026_12_25)
        List(MAX_PARTICLES) { index ->
            val depth = (0.35f + rng.nextFloat() * 0.65f)
            SnowflakeSpec(
                xFraction = rng.nextFloat(),
                yPhase = rng.nextFloat(),
                depth = depth,
                radiusDp = 1.3f + depth * 2.8f,
                fallSpeed = 0.022f + depth * 0.048f,
                swayAmplitudeDp = 6f + (1f - depth * 0.3f) * 15f,
                swayFreq = 0.45f + rng.nextFloat() * 0.85f,
                swayPhase = rng.nextFloat() * (2f * PI.toFloat()),
                alphaFactor = 0.42f + depth * 0.58f,
                crystalline = index % 5 == 0,
                warmGoldTint = index % 7 == 0,
            )
        }
    }

    fun particlesFor(intensity: DesktopSnowfallIntensity): List<SnowflakeSpec> {
        val count = intensity.flakeCount.coerceIn(0, pool.size)
        return if (count == 0) emptyList() else pool.subList(0, count)
    }
}

/**
 * Soft seasonal atmospheric glow drawn behind page content when Winter or Christmas visuals are on.
 */
@Composable
internal fun DesktopSeasonalAmbientLayer(
    theme: ResolvedSeasonalTheme,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    if (theme == ResolvedSeasonalTheme.NONE) return
    val christmasGlow by DesktopAppearanceSettings.seasonalChristmasGlow.collectAsState()
    val frostIntensity by DesktopAppearanceSettings.seasonalFrostIntensity.collectAsState()
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas
        when (theme) {
            ResolvedSeasonalTheme.WINTER -> {
                val g = frostIntensity.coerceIn(0.4f, 1.6f)
                val aurora = if (isDark) Color(0xFF38BDF8).copy(alpha = (0.14f * g).coerceAtMost(0.28f)) else Color(0xFF0284C7).copy(alpha = (0.09f * g).coerceAtMost(0.18f))
                val glacier = if (isDark) Color(0xFFE0F2FE).copy(alpha = (0.09f * g).coerceAtMost(0.20f)) else Color(0xFF7DD3FC).copy(alpha = (0.12f * g).coerceAtMost(0.24f))
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(aurora, Color.Transparent),
                        center = Offset(w * 0.22f, h * 0.04f),
                        radius = w.coerceAtLeast(h) * 0.65f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glacier, Color.Transparent),
                        center = Offset(w * 0.82f, h * 0.14f),
                        radius = w.coerceAtLeast(h) * 0.54f,
                    ),
                )
            }
            ResolvedSeasonalTheme.CHRISTMAS -> {
                val g = christmasGlow.coerceIn(0.25f, 2.0f)
                val pineGlow = if (isDark) Color(0xFF15803D).copy(alpha = (0.18f * g).coerceAtMost(0.36f)) else Color(0xFF16A34A).copy(alpha = (0.08f * g).coerceAtMost(0.18f))
                val crimsonGlow = if (isDark) Color(0xFFDC2626).copy(alpha = (0.14f * g).coerceAtMost(0.28f)) else Color(0xFFEF4444).copy(alpha = (0.08f * g).coerceAtMost(0.16f))
                val candleGold = if (isDark) Color(0xFFF59E0B).copy(alpha = (0.12f * g).coerceAtMost(0.26f)) else Color(0xFFD97706).copy(alpha = (0.07f * g).coerceAtMost(0.15f))
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(pineGlow, Color.Transparent),
                        center = Offset(w * 0.16f, h * 0.08f),
                        radius = w.coerceAtLeast(h) * 0.60f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(crimsonGlow, Color.Transparent),
                        center = Offset(w * 0.85f, h * 0.10f),
                        radius = w.coerceAtLeast(h) * 0.55f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(candleGold, Color.Transparent),
                        center = Offset(w * 0.84f, h * 0.88f),
                        radius = w.coerceAtLeast(h) * 0.48f,
                    ),
                )
            }
            ResolvedSeasonalTheme.NONE -> Unit
        }
    }
}

/**
 * Stationary, asymmetric window-pane hoarfrost creeping organically from the screen borders and
 * corners in Winter mode without uniform corner stamps or floating oscillation.
 */
@Composable
internal fun DesktopWinterFrostVignette(
    intense: Boolean,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val frostIntensity by DesktopAppearanceSettings.seasonalFrostIntensity.collectAsState()
    val frostSpread by DesktopAppearanceSettings.seasonalFrostSpread.collectAsState()
    val effectiveIntensity = (if (intense) 1.0f else 0.68f) * frostIntensity
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 8f || h <= 8f) return@Canvas

        val shaderBrush = DesktopSeasonalShaders.windowFrostOverlayEffect?.let { effect ->
            runCatching {
                val builder = RuntimeShaderBuilder(effect).apply {
                    uniform("size", w, h)
                    uniform("intensity", effectiveIntensity)
                    uniform("frostSpread", frostSpread)
                    uniform("isDark", if (isDark) 1f else 0f)
                }
                ShaderBrush(builder.makeShader().asComposeShader())
            }.getOrNull()
        }
        if (shaderBrush != null) {
            drawRect(brush = shaderBrush)
        } else {
            val frostWhite = if (isDark) Color(0xFFF0F9FF) else Color.White
            val glacierCyan = if (isDark) Color(0xFF93E2FF) else Color(0xFF38BDF8)
            val baseReach = minOf(w, h) * (if (intense) 0.22f else 0.14f) * frostSpread.coerceIn(0.4f, 2.0f)
            val mistAlpha = (if (intense) 0.11f else 0.06f) * (if (isDark) 1.0f else 1.25f) * frostIntensity.coerceIn(0.25f, 2.0f)
            listOf(
                Triple(Offset(w * 0.04f, 0f), baseReach * 0.90f, 0.85f),
                Triple(Offset(w * 0.98f, h * 0.04f), baseReach * 1.28f, 1.05f),
                Triple(Offset(w * 0.02f, h * 0.95f), baseReach * 1.18f, 0.96f),
                Triple(Offset(w * 0.96f, h * 0.98f), baseReach * 0.78f, 0.72f),
            ).forEach { (center, radius, weight) ->
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to frostWhite.copy(alpha = (mistAlpha * weight).coerceAtMost(0.45f)),
                            0.46f to glacierCyan.copy(alpha = (mistAlpha * 0.36f * weight).coerceAtMost(0.22f)),
                            1.0f to Color.Transparent,
                        ),
                        center = center,
                        radius = radius,
                    ),
                )
            }
        }
    }
}

/**
 * Delicate translucent Winter ice-crystal stars & hanging icicle drops distributed gracefully along
 * top chrome and corners according to [DesktopAppearanceSettings.seasonalWinterOrnaments].
 */
@Composable
internal fun DesktopWinterOrnamentsOverlay(
    isDark: Boolean,
    startClearDp: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val ornamentDensity by DesktopAppearanceSettings.seasonalWinterOrnaments.collectAsState()
    if (ornamentDensity <= 0.01f) return
    val clock = LocalDesktopSeasonalClock.current

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val startX = startClearDp.toPx().coerceIn(0f, w * 0.40f)
        if (w - startX <= 80f || h <= 60f) return@Canvas
        val t = clock()

        val iceWhite = if (isDark) Color(0xFFF0F9FF) else Color(0xFF0284C7)
        val iceGlint = if (isDark) Color(0xFFBAE6FD) else Color(0xFF38BDF8)

        fun drawCrystalStar(center: Offset, radius: Float, alpha: Float) {
            val strokeW = (radius * 0.14f).coerceAtLeast(1.dp.toPx())
            val color = iceWhite.copy(alpha = alpha)
            for (arm in 0 until 3) {
                val angle = arm * (PI.toFloat() / 3f) + 0.18f
                val dx = cos(angle) * radius
                val dy = sin(angle) * radius
                drawLine(
                    color = color,
                    start = Offset(center.x - dx, center.y - dy),
                    end = Offset(center.x + dx, center.y + dy),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
                val branchPos = 0.56f
                val branchLen = radius * 0.34f
                for (dir in listOf(-1f, 1f)) {
                    val root = Offset(center.x + dir * dx * branchPos, center.y + dir * dy * branchPos)
                    for (side in listOf(-1f, 1f)) {
                        val bAngle = angle + (if (dir < 0f) PI.toFloat() else 0f) + side * (PI.toFloat() / 3.1f)
                        drawLine(
                            color = color.copy(alpha = alpha * 0.78f),
                            start = root,
                            end = Offset(root.x + cos(bAngle) * branchLen, root.y + sin(bAngle) * branchLen),
                            strokeWidth = strokeW * 0.78f,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
            drawCircle(
                color = iceGlint.copy(alpha = alpha * 0.5f),
                radius = radius * 0.20f,
                center = center,
            )
        }

        // Top hanging crystal drops + filigree snow stars spaced nicely across the header edge
        val totalSlots = (ornamentDensity * 6f).roundToInt().coerceIn(1, 14)
        val spanW = w - startX - 24.dp.toPx()
        for (i in 0 until totalSlots) {
            val frac = (i + 0.5f) / totalSlots.toFloat()
            val x = startX + 12.dp.toPx() + frac * spanW
            val cordLen = (14.dp.toPx() + ((i * 23 + 7) % 18).dp.toPx())
            val starRadius = (5.5f + ((i * 11 + 3) % 4) * 1.4f).dp.toPx()
            val twinkle = 0.74f + 0.26f * sin(t * 1.3f + i * 1.7f)
            val ornamentAlpha = (if (isDark) 0.44f else 0.38f) * twinkle

            drawLine(
                color = iceGlint.copy(alpha = ornamentAlpha * 0.45f),
                start = Offset(x, 0f),
                end = Offset(x, cordLen - starRadius),
                strokeWidth = 0.85.dp.toPx(),
            )
            drawCrystalStar(Offset(x, cordLen), starRadius, ornamentAlpha)
        }

        // Extra subtle corner filigree crystal clusters when ornament density > 0.75f
        if (ornamentDensity >= 0.75f) {
            val cornerClusters = listOf(
                Triple(Offset(w - 34.dp.toPx(), 48.dp.toPx()), 11.dp.toPx(), 0.38f),
                Triple(Offset(w - 64.dp.toPx(), 26.dp.toPx()), 7.5.dp.toPx(), 0.30f),
                Triple(Offset(w - 28.dp.toPx(), h - 38.dp.toPx()), 10.dp.toPx(), 0.32f),
            )
            val clusterCount = if (ornamentDensity >= 1.45f) cornerClusters.size else 2
            for (idx in 0 until clusterCount) {
                val (pos, rad, baseAlpha) = cornerClusters[idx]
                drawCrystalStar(pos, rad, baseAlpha * (if (isDark) 1f else 0.85f))
            }
        }
    }
}

/**
 * Static crystalline frost drift & uneven frosted snow rim tucked along the top border of a pane
 * or Main Player, avoiding [startClearDp] so top-left controls stay clear.
 */
@Composable
internal fun DesktopWinterTopFrostDrift(
    isDark: Boolean,
    startClearDp: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val frostIntensity by DesktopAppearanceSettings.seasonalFrostIntensity.collectAsState()
    Canvas(modifier = modifier.fillMaxWidth().height(14.dp)) {
        val w = size.width
        val h = size.height
        val startX = startClearDp.toPx().coerceIn(0f, w * 0.35f)
        val spanW = w - startX
        if (spanW <= 48f || h <= 4f) return@Canvas

        val frostWhite = if (isDark) Color(0xFFF0F9FF) else Color.White
        val iceTint = if (isDark) Color(0xFFBAE6FD) else Color(0xFF7DD3FC)
        val alphaMult = frostIntensity.coerceIn(0.25f, 1.8f)

        val driftPath = Path().apply {
            moveTo(startX, 0f)
            val segments = (spanW / 44.dp.toPx()).toInt().coerceIn(6, 26)
            val segW = spanW / segments
            for (i in 0 until segments) {
                val x0 = startX + i * segW
                val xMid = x0 + segW * 0.5f
                val x1 = x0 + segW
                val depth = 3.dp.toPx() + ((i * 37 + 13) % 8) * 0.55.dp.toPx()
                val peak = 1.5.dp.toPx() + ((i * 23 + 7) % 5) * 0.4.dp.toPx()
                quadraticTo(xMid, depth, x1, peak)
            }
            lineTo(w, 0f)
            close()
        }
        drawPath(
            path = driftPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    frostWhite.copy(alpha = ((if (isDark) 0.20f else 0.38f) * alphaMult).coerceAtMost(0.55f)),
                    iceTint.copy(alpha = ((if (isDark) 0.08f else 0.16f) * alphaMult).coerceAtMost(0.30f)),
                    Color.Transparent,
                ),
                startY = 0f,
                endY = h,
            ),
        )
    }
}

/**
 * Vector Skia Christmas tree illustration with layered snow-dusted evergreen boughs, draped golden
 * garlands, wrapped presents, glossy baubles, twinkling fairy lights, and a glowing golden top star.
 * All geometry and radial glows fit cleanly inside canvas padding so no bounding-box edge appears.
 */
@Composable
internal fun DesktopChristmasTreeArtwork(
    modifier: Modifier = Modifier,
    alpha: Float = 0.94f,
) {
    val clock = LocalDesktopSeasonalClock.current
    val ornamentDensity by DesktopAppearanceSettings.seasonalChristmasOrnaments.collectAsState()
    val glowScale by DesktopAppearanceSettings.seasonalChristmasGlow.collectAsState()
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 16f || h <= 16f) return@Canvas
        val t = clock()
        val glowMult = glowScale.coerceIn(0.25f, 2.0f)
        val cx = w * 0.5f

        // Soft floor shadow strictly inside padded width [0.22w .. 0.78w]
        drawOval(
            color = Color.Black.copy(alpha = 0.24f * alpha),
            topLeft = Offset(cx - w * 0.28f, h * 0.865f),
            size = Size(w * 0.56f, h * 0.065f),
        )

        // Wooden trunk
        val trunkW = w * 0.085f
        val trunkH = h * 0.095f
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFF4A2511).copy(alpha = alpha),
                    Color(0xFF783F1D).copy(alpha = alpha),
                    Color(0xFF3E1F0D).copy(alpha = alpha),
                ),
            ),
            topLeft = Offset(cx - trunkW * 0.5f, h * 0.80f),
            size = Size(trunkW, trunkH),
            cornerRadius = CornerRadius(trunkW * 0.18f),
        )

        // 5 overlapping scalloped evergreen pine tiers inset cleanly inside [0.16w .. 0.84w]
        data class Tier(val topY: Float, val botY: Float, val halfW: Float, val lightHex: Long, val darkHex: Long)
        val tiers = listOf(
            Tier(0.58f, 0.825f, 0.34f, 0xFF166534, 0xFF06341D),
            Tier(0.46f, 0.68f, 0.285f, 0xFF15803D, 0xFF094123),
            Tier(0.355f, 0.545f, 0.23f, 0xFF16A34A, 0xFF0D4D29),
            Tier(0.265f, 0.43f, 0.175f, 0xFF1E9E52, 0xFF115931),
            Tier(0.19f, 0.32f, 0.115f, 0xFF22A85A, 0xFF146537),
        )
        tiers.forEach { tier ->
            val top = h * tier.topY
            val bot = h * tier.botY
            val hw = w * tier.halfW
            val tierPath = Path().apply {
                moveTo(cx, top)
                lineTo(cx + hw, bot - (bot - top) * 0.12f)
                quadraticTo(cx + hw * 0.52f, bot + (bot - top) * 0.08f, cx, bot - (bot - top) * 0.03f)
                quadraticTo(cx - hw * 0.52f, bot + (bot - top) * 0.08f, cx - hw, bot - (bot - top) * 0.12f)
                close()
            }
            drawPath(
                path = tierPath,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(tier.lightHex).copy(alpha = alpha), Color(tier.darkHex).copy(alpha = alpha)),
                    startY = top,
                    endY = bot,
                ),
            )
            // Soft snow frosting along outer bough tips
            val snowPath = Path().apply {
                moveTo(cx - hw * 0.90f, bot - (bot - top) * 0.14f)
                quadraticTo(cx - hw * 0.48f, bot + (bot - top) * 0.05f, cx, bot - (bot - top) * 0.04f)
                quadraticTo(cx + hw * 0.48f, bot + (bot - top) * 0.05f, cx + hw * 0.90f, bot - (bot - top) * 0.14f)
            }
            drawPath(
                path = snowPath,
                color = Color(0xFFEFF8FF).copy(alpha = 0.42f * alpha),
                style = Stroke(width = (w * 0.015f).coerceAtLeast(1.3f), cap = StrokeCap.Round),
            )
        }

        // Golden draped tinsel garlands across tiers
        listOf(
            Triple(0.34f, 0.385f, 0.135f),
            Triple(0.455f, 0.51f, 0.205f),
            Triple(0.575f, 0.64f, 0.26f),
            Triple(0.705f, 0.775f, 0.31f),
        ).forEach { (yLeftFrac, yRightFrac, spanFrac) ->
            val sx = cx - w * spanFrac
            val ex = cx + w * spanFrac
            val sy = h * yLeftFrac
            val ey = h * yRightFrac
            val ctrlY = maxOf(sy, ey) + h * 0.04f
            val garland = Path().apply {
                moveTo(sx, sy)
                quadraticTo(cx, ctrlY, ex, ey)
            }
            drawPath(
                path = garland,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFFF59E0B).copy(alpha = 0.72f * alpha),
                        Color(0xFFFEF08A).copy(alpha = 0.92f * alpha),
                        Color(0xFFF59E0B).copy(alpha = 0.72f * alpha),
                    ),
                ),
                style = Stroke(width = (w * 0.013f).coerceAtLeast(1.4f), cap = StrokeCap.Round),
            )
        }

        // Wrapped Christmas gift boxes neatly arranged under the tree
        fun drawGiftBox(xFrac: Float, yFrac: Float, bwFrac: Float, bhFrac: Float, boxColor: Color, ribbonColor: Color) {
            val bw = w * bwFrac
            val bh = h * bhFrac
            val gx = cx + w * xFrac - bw * 0.5f
            val gy = h * yFrac
            drawRoundRect(
                color = boxColor.copy(alpha = alpha),
                topLeft = Offset(gx, gy),
                size = Size(bw, bh),
                cornerRadius = CornerRadius(bw * 0.14f),
            )
            drawRect(
                color = ribbonColor.copy(alpha = alpha),
                topLeft = Offset(gx + bw * 0.42f, gy),
                size = Size(bw * 0.16f, bh),
            )
            drawRect(
                color = ribbonColor.copy(alpha = alpha),
                topLeft = Offset(gx, gy + bh * 0.36f),
                size = Size(bw, bh * 0.16f),
            )
            drawCircle(
                color = ribbonColor.copy(alpha = alpha),
                radius = bw * 0.11f,
                center = Offset(gx + bw * 0.41f, gy - bw * 0.05f),
                style = Stroke(width = (bw * 0.08f).coerceAtLeast(1f)),
            )
            drawCircle(
                color = ribbonColor.copy(alpha = alpha),
                radius = bw * 0.11f,
                center = Offset(gx + bw * 0.59f, gy - bw * 0.05f),
                style = Stroke(width = (bw * 0.08f).coerceAtLeast(1f)),
            )
        }
        drawGiftBox(-0.16f, 0.82f, 0.135f, 0.085f, Color(0xFFDC2626), Color(0xFFFACC15))
        drawGiftBox(0.15f, 0.83f, 0.125f, 0.078f, Color(0xFF15803D), Color(0xFFFEF3C7))
        drawGiftBox(0.04f, 0.848f, 0.105f, 0.066f, Color(0xFFD97706), Color(0xFFFEF2F2))

        // Glossy ornaments & animated twinkling fairy lights (glow radius strictly clamped inside canvas)
        data class LightDot(val xFrac: Float, val yFrac: Float, val radiusFrac: Float, val color: Color, val phase: Float, val isLight: Boolean)
        val decorations = listOf(
            LightDot(0.00f, 0.27f, 0.018f, Color(0xFFFACC15), 0.2f, true),
            LightDot(-0.055f, 0.32f, 0.022f, Color(0xFFEF4444), 1.1f, false),
            LightDot(0.065f, 0.34f, 0.018f, Color(0xFFFEF08A), 2.0f, true),
            LightDot(-0.105f, 0.405f, 0.019f, Color(0xFFE0F2FE), 2.9f, true),
            LightDot(0.01f, 0.42f, 0.023f, Color(0xFFEF4444), 0.7f, false),
            LightDot(0.115f, 0.425f, 0.020f, Color(0xFFFACC15), 3.6f, true),
            LightDot(-0.15f, 0.505f, 0.024f, Color(0xFFFACC15), 1.8f, false),
            LightDot(-0.045f, 0.515f, 0.018f, Color(0xFFFFE4E6), 4.1f, true),
            LightDot(0.075f, 0.525f, 0.023f, Color(0xFF22C55E), 0.4f, false),
            LightDot(0.17f, 0.515f, 0.019f, Color(0xFFFEF08A), 2.5f, true),
            LightDot(-0.195f, 0.62f, 0.020f, Color(0xFFEF4444), 3.3f, true),
            LightDot(-0.08f, 0.635f, 0.025f, Color(0xFFE0F2FE), 1.4f, false),
            LightDot(0.05f, 0.62f, 0.020f, Color(0xFFFEF08A), 4.9f, true),
            LightDot(0.18f, 0.635f, 0.025f, Color(0xFFEF4444), 2.2f, false),
            LightDot(-0.245f, 0.74f, 0.021f, Color(0xFFFEF08A), 0.9f, true),
            LightDot(-0.125f, 0.755f, 0.025f, Color(0xFFEF4444), 3.8f, false),
            LightDot(-0.01f, 0.745f, 0.020f, Color(0xFF4ADE80), 5.2f, true),
            LightDot(0.12f, 0.76f, 0.025f, Color(0xFFFACC15), 1.6f, false),
            LightDot(0.24f, 0.745f, 0.021f, Color(0xFFE0F2FE), 4.4f, true),
            // Additional high-density ornaments when user raises Christmas ornaments above 100%
            LightDot(-0.02f, 0.35f, 0.018f, Color(0xFFEF4444), 3.1f, true),
            LightDot(-0.13f, 0.48f, 0.017f, Color(0xFFFEF08A), 0.6f, true),
            LightDot(0.12f, 0.56f, 0.022f, Color(0xFFE0F2FE), 2.4f, false),
            LightDot(-0.14f, 0.65f, 0.018f, Color(0xFFFACC15), 1.7f, true),
            LightDot(0.00f, 0.68f, 0.023f, Color(0xFFDC2626), 4.2f, false),
            LightDot(-0.21f, 0.70f, 0.022f, Color(0xFF22C55E), 2.8f, false),
            LightDot(0.20f, 0.71f, 0.018f, Color(0xFFFFE4E6), 5.5f, true),
            LightDot(-0.07f, 0.78f, 0.019f, Color(0xFFFEF08A), 1.2f, true),
            LightDot(0.06f, 0.79f, 0.023f, Color(0xFFE0F2FE), 3.9f, false),
        )
        val shownDecorations = when {
            ornamentDensity <= 0.01f -> 0
            ornamentDensity <= 1.0f -> (19f * ornamentDensity).roundToInt().coerceIn(1, 19)
            else -> (19f + 9f * (ornamentDensity - 1.0f)).roundToInt().coerceIn(19, decorations.size)
        }
        for (idx in 0 until shownDecorations) {
            val d = decorations[idx]
            val pos = Offset(cx + w * d.xFrac, h * d.yFrac)
            val rad = (w * d.radiusFrac).coerceAtLeast(1.8.dp.toPx())
            val maxSafeGlow = minOf(pos.x, w - pos.x, pos.y, h - pos.y).coerceAtLeast(rad)
            val glowR = (rad * (2.6f + 0.7f * glowMult)).coerceAtMost(maxSafeGlow)
            if (d.isLight) {
                val pulse = 0.45f + 0.55f * (0.5f + 0.5f * sin(t * 2.4f + d.phase))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(d.color.copy(alpha = (0.60f * pulse * glowMult * alpha).coerceAtMost(0.92f)), Color.Transparent),
                        center = pos,
                        radius = glowR,
                    ),
                    radius = glowR,
                    center = pos,
                )
                drawCircle(
                    color = d.color.copy(alpha = (0.65f + 0.35f * pulse) * alpha),
                    radius = rad * (0.85f + 0.25f * pulse),
                    center = pos,
                )
            } else {
                drawCircle(color = d.color.copy(alpha = alpha), radius = rad, center = pos)
                drawCircle(
                    color = Color.White.copy(alpha = 0.58f * alpha),
                    radius = rad * 0.34f,
                    center = Offset(pos.x - rad * 0.28f, pos.y - rad * 0.28f),
                )
            }
        }

        // Glowing golden Christmas star topper positioned well inside top padding
        val starCenter = Offset(cx, h * 0.175f)
        val starPulse = 0.80f + 0.20f * sin(t * 1.9f)
        val outerR = (w * 0.072f).coerceAtLeast(6.dp.toPx())
        val innerR = outerR * 0.42f
        val starMaxSafeGlow = minOf(starCenter.x, w - starCenter.x, starCenter.y, h - starCenter.y)
        val starGlowR = (outerR * (2.4f + 0.6f * glowMult)).coerceAtMost(starMaxSafeGlow)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFEF08A).copy(alpha = (0.64f * starPulse * glowMult * alpha).coerceAtMost(0.92f)),
                    Color(0xFFF59E0B).copy(alpha = (0.20f * starPulse * glowMult * alpha).coerceAtMost(0.45f)),
                    Color.Transparent,
                ),
                center = starCenter,
                radius = starGlowR,
            ),
            radius = starGlowR,
            center = starCenter,
        )
        val starPath = Path().apply {
            for (pt in 0 until 10) {
                val r = if (pt % 2 == 0) outerR else innerR
                val a = (-PI / 2.0 + pt * (PI / 5.0)).toFloat()
                val px = starCenter.x + cos(a) * r
                val py = starCenter.y + sin(a) * r
                if (pt == 0) moveTo(px, py) else lineTo(px, py)
            }
            close()
        }
        drawPath(
            path = starPath,
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFFBEB).copy(alpha = alpha), Color(0xFFFACC15).copy(alpha = alpha)),
                center = starCenter,
                radius = outerR,
            ),
        )
    }
}

/**
 * Seasonal ornament overlay crafted specifically for the left sidebar:
 * - In Winter mode: static upper snow/ice rime shelf and icy sparkle accents.
 * - In Christmas mode: pine sprig with holly berries, two hanging golden/crimson ornaments at the
 *   sidebar's top-right edge, and a miniature festive pine divider accent.
 */
@Composable
internal fun DesktopSidebarSeasonalDecor(
    theme: ResolvedSeasonalTheme,
    visualEffects: Boolean,
    isDark: Boolean,
    minimized: Boolean,
    modifier: Modifier = Modifier,
) {
    if (theme == ResolvedSeasonalTheme.NONE || !visualEffects) return
    val clock = LocalDesktopSeasonalClock.current
    val frostIntensity by DesktopAppearanceSettings.seasonalFrostIntensity.collectAsState()
    val winterOrnaments by DesktopAppearanceSettings.seasonalWinterOrnaments.collectAsState()
    val christmasOrnaments by DesktopAppearanceSettings.seasonalChristmasOrnaments.collectAsState()
    val christmasGlow by DesktopAppearanceSettings.seasonalChristmasGlow.collectAsState()
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 24f || h <= 48f) return@Canvas

        when (theme) {
            ResolvedSeasonalTheme.WINTER -> {
                val frostWhite = if (isDark) Color(0xFFF0F9FF) else Color.White
                val iceBlue = if (isDark) Color(0xFFBAE6FD) else Color(0xFF7DD3FC)
                val alphaMult = frostIntensity.coerceIn(0.25f, 1.8f)
                // Soft static snowy crust tucked gently along the top sidebar edge
                val segments = if (minimized) 4 else 8
                val segW = w / segments
                val rimPath = Path().apply {
                    moveTo(0f, 0f)
                    for (i in 0 until segments) {
                        val xMid = i * segW + segW * 0.5f
                        val x1 = (i + 1) * segW
                        val depth = 5.dp.toPx() + ((i * 29 + 5) % 7) * 1.1.dp.toPx()
                        val crest = 2.dp.toPx() + ((i * 17 + 3) % 4) * 0.8.dp.toPx()
                        quadraticTo(xMid, depth, x1, crest)
                    }
                    lineTo(w, 0f)
                    close()
                }
                drawPath(
                    path = rimPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            frostWhite.copy(alpha = ((if (isDark) 0.22f else 0.42f) * alphaMult).coerceAtMost(0.55f)),
                            iceBlue.copy(alpha = ((if (isDark) 0.08f else 0.16f) * alphaMult).coerceAtMost(0.30f)),
                            Color.Transparent,
                        ),
                        startY = 0f,
                        endY = 10.dp.toPx(),
                    ),
                )
                if (winterOrnaments > 0.01f && !minimized) {
                    val crystalColor = (if (isDark) Color(0xFFE0F7FF) else Color(0xFF0284C7))
                        .copy(alpha = if (isDark) 0.42f else 0.34f)
                    val dropSpecs = listOf(
                        Triple(w - 18.dp.toPx(), 18.dp.toPx(), 5.2.dp.toPx()),
                        Triple(w - 38.dp.toPx(), 13.dp.toPx(), 3.8.dp.toPx()),
                        Triple(24.dp.toPx(), h - 18.dp.toPx(), 4.5.dp.toPx()),
                    )
                    val count = when {
                        winterOrnaments < 0.65f -> 1
                        winterOrnaments < 1.35f -> 2
                        else -> dropSpecs.size
                    }
                    for (idx in 0 until count) {
                        val (cx, cy, r) = dropSpecs[idx]
                        for (arm in 0 until 3) {
                            val angle = arm * (PI.toFloat() / 3f) + 0.15f
                            val dx = cos(angle) * r
                            val dy = sin(angle) * r
                            drawLine(
                                color = crystalColor,
                                start = Offset(cx - dx, cy - dy),
                                end = Offset(cx + dx, cy + dy),
                                strokeWidth = 1.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
            }
            ResolvedSeasonalTheme.CHRISTMAS -> {
                if (christmasOrnaments <= 0.01f) return@Canvas
                val t = clock()
                val glowMult = christmasGlow.coerceIn(0.25f, 2.0f)
                if (!minimized) {
                    // Pine & holly ornament sprig tucked neatly in the top-right edge of the sidebar
                    val anchorX = w - 16.dp.toPx()
                    val anchorY = 10.dp.toPx()

                    // Pine needle fan
                    val pineColor = Color(0xFF15803D).copy(alpha = 0.88f)
                    val pineLight = Color(0xFF22C55E).copy(alpha = 0.72f)
                    listOf(-0.65f, -0.25f, 0.15f, 0.55f, 0.95f).forEachIndexed { idx, a ->
                        val len = (15 + (idx % 2) * 4).dp.toPx()
                        val angle = (PI.toFloat() * 0.75f) + a * 0.48f
                        drawLine(
                            color = if (idx % 2 == 0) pineColor else pineLight,
                            start = Offset(anchorX, anchorY),
                            end = Offset(anchorX + cos(angle) * len, anchorY + sin(angle) * len),
                            strokeWidth = 2.2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }

                    // Hanging golden & crimson miniature baubles on fine gold threads
                    val pulse = 0.65f + 0.35f * sin(t * 2.1f)
                    val bauble1 = Offset(w - 14.dp.toPx(), 31.dp.toPx())
                    val bauble2 = Offset(w - 27.dp.toPx(), 23.dp.toPx())
                    drawLine(
                        color = Color(0xFFFDE68A).copy(alpha = 0.70f),
                        start = Offset(bauble1.x, 4.dp.toPx()),
                        end = Offset(bauble1.x, bauble1.y - 4.5.dp.toPx()),
                        strokeWidth = 0.9.dp.toPx(),
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFFACC15).copy(alpha = (0.42f * pulse * glowMult).coerceAtMost(0.85f)), Color.Transparent),
                            center = bauble1,
                            radius = 10.dp.toPx(),
                        ),
                        radius = 10.dp.toPx(),
                        center = bauble1,
                    )
                    drawCircle(color = Color(0xFFDC2626), radius = 4.6.dp.toPx(), center = bauble1)
                    drawCircle(
                        color = Color.White.copy(alpha = 0.60f),
                        radius = 1.5.dp.toPx(),
                        center = Offset(bauble1.x - 1.4.dp.toPx(), bauble1.y - 1.4.dp.toPx()),
                    )

                    if (christmasOrnaments >= 0.60f) {
                        drawLine(
                            color = Color(0xFFFDE68A).copy(alpha = 0.65f),
                            start = Offset(bauble2.x, 4.dp.toPx()),
                            end = Offset(bauble2.x, bauble2.y - 3.6.dp.toPx()),
                            strokeWidth = 0.85.dp.toPx(),
                        )
                        drawCircle(color = Color(0xFFFACC15), radius = 3.6.dp.toPx(), center = bauble2)
                        drawCircle(
                            color = Color.White.copy(alpha = 0.62f),
                            radius = 1.1.dp.toPx(),
                            center = Offset(bauble2.x - 1.0.dp.toPx(), bauble2.y - 1.0.dp.toPx()),
                        )
                    }

                    if (christmasOrnaments >= 1.45f) {
                        val bauble3 = Offset(w - 40.dp.toPx(), 19.dp.toPx())
                        drawLine(
                            color = Color(0xFFFDE68A).copy(alpha = 0.60f),
                            start = Offset(bauble3.x, 4.dp.toPx()),
                            end = Offset(bauble3.x, bauble3.y - 3.2.dp.toPx()),
                            strokeWidth = 0.8.dp.toPx(),
                        )
                        drawCircle(color = Color(0xFF22C55E), radius = 3.2.dp.toPx(), center = bauble3)
                    }

                    // Three holly berries at sprig base
                    listOf(
                        Offset(anchorX - 3.dp.toPx(), anchorY + 2.dp.toPx()),
                        Offset(anchorX + 1.dp.toPx(), anchorY + 4.dp.toPx()),
                        Offset(anchorX - 5.dp.toPx(), anchorY + 5.dp.toPx()),
                    ).forEach { berry ->
                        drawCircle(color = Color(0xFFEF4444), radius = 2.0.dp.toPx(), center = berry)
                    }
                } else {
                    // Compact ornament lights strip at the top of minimized sidebar rail
                    val bulbColors = listOf(Color(0xFFEF4444), Color(0xFFFACC15), Color(0xFF22C55E))
                    for (i in 0..2) {
                        val bx = w * (0.28f + i * 0.22f)
                        val by = 6.dp.toPx()
                        val pulse = 0.55f + 0.45f * sin(t * 2.2f + i * 1.4f)
                        drawCircle(
                            color = bulbColors[i].copy(alpha = ((0.65f + 0.35f * pulse) * glowMult).coerceAtMost(1f)),
                            radius = 2.2.dp.toPx(),
                            center = Offset(bx, by),
                        )
                    }
                }
            }
            ResolvedSeasonalTheme.NONE -> Unit
        }
    }
}

/**
 * Draped pine-needle garland with twinkling fairy lights and corner hanging baubles along the top
 * chrome boundary in Christmas mode. Keeps [startClearDp] open if a close button sits top-left.
 */
@Composable
internal fun DesktopChristmasGarlandBar(
    startClearDp: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val clock = LocalDesktopSeasonalClock.current
    val ornamentDensity by DesktopAppearanceSettings.seasonalChristmasOrnaments.collectAsState()
    val glowScale by DesktopAppearanceSettings.seasonalChristmasGlow.collectAsState()
    Canvas(modifier = modifier.fillMaxWidth().height(54.dp)) {
        val w = size.width
        val h = size.height
        val startX = startClearDp.toPx().coerceIn(0f, w * 0.35f)
        val spanW = w - startX
        if (spanW <= 60f || h <= 10f) return@Canvas
        val t = clock()
        val glowMult = glowScale.coerceIn(0.25f, 2.0f)

        val swags = (spanW / 120.dp.toPx()).toInt().coerceIn(3, 12)
        val swagW = spanW / swags
        val cordColor = Color(0xFF14532D).copy(alpha = 0.78f)
        val pineHighlight = Color(0xFF16A34A).copy(alpha = 0.62f)
        val bulbColors = listOf(
            Color(0xFFFDE047),
            Color(0xFFEF4444),
            Color(0xFF22C55E),
            Color(0xFFFFFBEB),
        )
        val bulbsPerSwag = if (ornamentDensity <= 0.01f) 0 else (4f * ornamentDensity).roundToInt().coerceIn(1, 7)

        for (i in 0 until swags) {
            val sx = startX + i * swagW
            val ex = sx + swagW
            val midX = (sx + ex) * 0.5f
            val sagY = 17.dp.toPx()

            val swagPath = Path().apply {
                moveTo(sx, 2.dp.toPx())
                quadraticTo(midX, sagY, ex, 2.dp.toPx())
            }
            drawPath(
                path = swagPath,
                color = cordColor,
                style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawPath(
                path = swagPath,
                color = pineHighlight,
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
            )

            // Fairy lights spaced cleanly along the swag curve
            for (b in 0 until bulbsPerSwag) {
                val u = 0.14f + (b.toFloat() / bulbsPerSwag.coerceAtLeast(1)) * 0.72f
                val oneMinus = 1f - u
                val bx = oneMinus * oneMinus * sx + 2f * oneMinus * u * midX + u * u * ex
                val by = oneMinus * oneMinus * 2.dp.toPx() + 2f * oneMinus * u * sagY + u * u * 2.dp.toPx() + 2.5.dp.toPx()
                val bulbColor = bulbColors[(i * 4 + b) % bulbColors.size]
                val pulse = 0.50f + 0.50f * sin(t * 2.6f + i * 0.9f + b * 1.4f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(bulbColor.copy(alpha = (0.58f * pulse * glowMult).coerceAtMost(0.92f)), Color.Transparent),
                        center = Offset(bx, by),
                        radius = 12.dp.toPx(),
                    ),
                    radius = 12.dp.toPx(),
                    center = Offset(bx, by),
                )
                drawCircle(
                    color = bulbColor.copy(alpha = 0.68f + 0.32f * pulse),
                    radius = 2.7.dp.toPx(),
                    center = Offset(bx, by),
                )
            }
        }

        // Silk-threaded corner hanging baubles scaled by ornamentDensity
        if (w >= 420.dp.toPx() && ornamentDensity > 0.01f) {
            val baublePool = listOf(
                Triple(w - 38.dp.toPx(), 38.dp.toPx(), Color(0xFFDC2626)),
                Triple(w - 64.dp.toPx(), 29.dp.toPx(), Color(0xFFFACC15)),
                Triple(w - 92.dp.toPx(), 34.dp.toPx(), Color(0xFF16A34A)),
                Triple(w - 118.dp.toPx(), 26.dp.toPx(), Color(0xFFEF4444)),
            )
            val baubleCount = when {
                ornamentDensity < 0.6f -> 1
                ornamentDensity < 1.35f -> 2
                ornamentDensity < 1.75f -> 3
                else -> 4
            }
            for (idx in 0 until baubleCount) {
                val (bx, dropY, baubleColor) = baublePool[idx]
                val radius = 6.2.dp.toPx()
                drawLine(
                    color = Color(0xFFFDE68A).copy(alpha = 0.65f),
                    start = Offset(bx, 2.dp.toPx()),
                    end = Offset(bx, dropY - radius),
                    strokeWidth = 1.dp.toPx(),
                )
                drawCircle(
                    color = baubleColor.copy(alpha = 0.90f),
                    radius = radius,
                    center = Offset(bx, dropY),
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.55f),
                    radius = radius * 0.34f,
                    center = Offset(bx - radius * 0.28f, dropY - radius * 0.28f),
                )
            }
        }
    }
}

/**
 * Non-interactive snowfall particle layer rendered in Skiko. Automatically halts its frame loop
 * when [LocalUiAnimationsActive] is false (reduced animation or hidden window).
 */
@Composable
internal fun DesktopSnowfallOverlay(
    theme: ResolvedSeasonalTheme,
    intensity: DesktopSnowfallIntensity,
    modifier: Modifier = Modifier,
) {
    if (theme == ResolvedSeasonalTheme.NONE || intensity == DesktopSnowfallIntensity.OFF) return

    val particles = remember(intensity) { DesktopSeasonalParticles.particlesFor(intensity) }
    if (particles.isEmpty()) return

    val animationsActive = LocalUiAnimationsActive.current
    val isDark = DesktopIsDark
    var elapsedSec by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(animationsActive, intensity, theme) {
        if (!animationsActive) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { nowNs ->
                if (lastNs != 0L) {
                    val deltaSec = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    elapsedSec += deltaSec * intensity.speedMultiplier
                }
                lastNs = nowNs
            }
        }
    }

    val primaryFlakeColor = when {
        theme == ResolvedSeasonalTheme.WINTER && !isDark -> Color(0xFF0369A1)
        theme == ResolvedSeasonalTheme.CHRISTMAS && !isDark -> Color(0xFFB45309)
        theme == ResolvedSeasonalTheme.WINTER -> Color(0xFFEBF8FF)
        else -> Color(0xFFFFFAF0)
    }
    val secondaryGoldColor = if (isDark) Color(0xFFFDE68A) else Color(0xFFDC2626)

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        val t = elapsedSec
        val densityScale = density
        particles.forEach { p ->
            val rawY = (p.yPhase + t * p.fallSpeed) % 1f
            val y = -24f + rawY * (h + 48f)
            val swayPx = sin(t * p.swayFreq + p.swayPhase) * (p.swayAmplitudeDp * densityScale)
            val x = ((p.xFraction * w + swayPx) % w + w) % w
            val radiusPx = p.radiusDp * densityScale
            val alpha = (intensity.maxAlpha * p.alphaFactor).coerceIn(0.06f, 0.88f)
            val baseColor = if (theme == ResolvedSeasonalTheme.CHRISTMAS && p.warmGoldTint) {
                secondaryGoldColor
            } else {
                primaryFlakeColor
            }

            if (p.crystalline && intensity != DesktopSnowfallIntensity.LIGHT) {
                val spoke = radiusPx * 1.65f
                val stroke = (0.95f * densityScale).coerceAtLeast(1f)
                val lineColor = baseColor.copy(alpha = alpha * 0.90f)
                for (arm in 0 until 3) {
                    val angle = arm * (PI.toFloat() / 3f)
                    val dx = cos(angle) * spoke
                    val dy = sin(angle) * spoke
                    drawLine(
                        color = lineColor,
                        start = Offset(x - dx, y - dy),
                        end = Offset(x + dx, y + dy),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                    // Small symmetric crystal tips
                    val tipScale = 0.62f
                    val barbLen = spoke * 0.30f
                    for (dir in listOf(-1f, 1f)) {
                        val root = Offset(x + dir * dx * tipScale, y + dir * dy * tipScale)
                        for (side in listOf(-1f, 1f)) {
                            val bAngle = angle + (if (dir < 0f) PI.toFloat() else 0f) + side * (PI.toFloat() / 3f)
                            drawLine(
                                color = lineColor.copy(alpha = lineColor.alpha * 0.72f),
                                start = root,
                                end = Offset(root.x + cos(bAngle) * barbLen, root.y + sin(bAngle) * barbLen),
                                strokeWidth = stroke * 0.75f,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
            } else {
                drawCircle(
                    color = baseColor.copy(alpha = alpha * 0.25f),
                    radius = radiusPx * 2.0f,
                    center = Offset(x, y),
                )
                drawCircle(
                    color = baseColor.copy(alpha = alpha),
                    radius = radiusPx,
                    center = Offset(x, y),
                )
            }
        }
    }
}

/**
 * Full-window seasonal overlay for Main Player ([DesktopPlayerSheet]) covering both Default mode
 * and Turntable mode so atmospheric frost, top fairy-light garlands, Christmas tree, and snowfall
 * remain visible over the player's own artwork backdrop without obstructing controls.
 */
@Composable
internal fun DesktopPlayerSeasonalOverlay(
    theme: ResolvedSeasonalTheme,
    intensity: DesktopSnowfallIntensity,
    visualEffects: Boolean,
    mainPlayerStyle: DesktopMainPlayerStyle,
    windowWidth: Dp,
    windowHeight: Dp,
    modifier: Modifier = Modifier,
) {
    if (theme == ResolvedSeasonalTheme.NONE) return
    val isDark = DesktopIsDark

    Box(modifier = modifier.fillMaxSize()) {
        if (visualEffects) {
            when (theme) {
                ResolvedSeasonalTheme.WINTER -> {
                    DesktopSeasonalAmbientLayer(
                        theme = theme,
                        isDark = isDark,
                    )
                    DesktopWinterFrostVignette(intense = true, isDark = isDark)
                    DesktopWinterTopFrostDrift(
                        isDark = isDark,
                        startClearDp = if (mainPlayerStyle == DesktopMainPlayerStyle.DEFAULT) 70.dp else 12.dp,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                    DesktopWinterOrnamentsOverlay(
                        isDark = isDark,
                        startClearDp = if (mainPlayerStyle == DesktopMainPlayerStyle.DEFAULT) 74.dp else 16.dp,
                    )
                    DesktopSeasonalAccentLine(
                        theme = theme,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }
                ResolvedSeasonalTheme.CHRISTMAS -> {
                    DesktopSeasonalAmbientLayer(
                        theme = theme,
                        isDark = isDark,
                    )
                    DesktopChristmasGarlandBar(
                        startClearDp = if (mainPlayerStyle == DesktopMainPlayerStyle.DEFAULT) 74.dp else 16.dp,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                    if (windowWidth >= 560.dp && windowHeight >= 400.dp) {
                        val treeW = when {
                            windowWidth >= 1080.dp -> 196.dp
                            windowWidth >= 820.dp -> 166.dp
                            else -> 136.dp
                        }
                        val treeH = treeW * 1.38f
                        val bottomPad = if (mainPlayerStyle == DesktopMainPlayerStyle.TURNTABLE) 60.dp else 12.dp
                        DesktopChristmasTreeArtwork(
                            alpha = 0.90f,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 10.dp, bottom = bottomPad)
                                .size(treeW, treeH),
                        )
                    }
                }
                ResolvedSeasonalTheme.NONE -> Unit
            }
        }
        DesktopSnowfallOverlay(
            theme = theme,
            intensity = intensity,
        )
    }
}

/**
 * Non-interactive seasonal scene overlay for the main browse window (`!overlays.nowPlaying`).
 */
@Composable
internal fun DesktopWindowSeasonalDecor(
    theme: ResolvedSeasonalTheme,
    intensity: DesktopSnowfallIntensity,
    visualEffects: Boolean,
    modifier: Modifier = Modifier,
) {
    if (theme == ResolvedSeasonalTheme.NONE) return
    val isDark = DesktopIsDark

    Box(modifier = modifier.fillMaxSize()) {
        if (visualEffects) {
            when (theme) {
                ResolvedSeasonalTheme.WINTER -> {
                    DesktopWinterFrostVignette(intense = false, isDark = isDark)
                    DesktopWinterOrnamentsOverlay(
                        isDark = isDark,
                        startClearDp = 260.dp,
                    )
                }
                ResolvedSeasonalTheme.CHRISTMAS -> {
                    DesktopChristmasGarlandBar(
                        startClearDp = 260.dp,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                    DesktopChristmasTreeArtwork(
                        alpha = 0.88f,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 8.dp, bottom = 6.dp)
                            .size(width = 104.dp, height = 144.dp),
                    )
                }
                ResolvedSeasonalTheme.NONE -> Unit
            }
        }
        DesktopSnowfallOverlay(
            theme = theme,
            intensity = intensity,
        )
    }
}

/** Subtle seasonal frost or holiday shimmer hairline placed along top chrome boundaries. */
@Composable
internal fun DesktopSeasonalAccentLine(
    theme: ResolvedSeasonalTheme,
    modifier: Modifier = Modifier,
) {
    if (theme == ResolvedSeasonalTheme.NONE) return
    val colors = when (theme) {
        ResolvedSeasonalTheme.WINTER -> listOf(
            Color.Transparent,
            Color(0xFF7DD3FC).copy(alpha = 0.65f),
            Color(0xFFF0F9FF).copy(alpha = 0.88f),
            Color(0xFF7DD3FC).copy(alpha = 0.65f),
            Color.Transparent,
        )
        ResolvedSeasonalTheme.CHRISTMAS -> listOf(
            Color.Transparent,
            Color(0xFF22C55E).copy(alpha = 0.62f),
            Color(0xFFFACC15).copy(alpha = 0.78f),
            Color(0xFFEF4444).copy(alpha = 0.64f),
            Color.Transparent,
        )
        ResolvedSeasonalTheme.NONE -> return
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(2.dp)
            .background(Brush.horizontalGradient(colors)),
    )
}

/** Small seasonal edition badge shown in the welcome dialog or sidebar when visuals are enabled. */
@Composable
internal fun DesktopSeasonalBadge(
    theme: ResolvedSeasonalTheme,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (theme == ResolvedSeasonalTheme.NONE) return
    val isDark = DesktopIsDark
    val tint = when (theme) {
        ResolvedSeasonalTheme.WINTER -> if (isDark) Color(0xFF8EE2FF) else Color(0xFF0277BD)
        ResolvedSeasonalTheme.CHRISTMAS -> if (isDark) Color(0xFFFBBF24) else Color(0xFFC62828)
        ResolvedSeasonalTheme.NONE -> return
    }
    val icon = when (theme) {
        ResolvedSeasonalTheme.WINTER -> Icons.Rounded.AcUnit
        ResolvedSeasonalTheme.CHRISTMAS -> Icons.Rounded.Park
        ResolvedSeasonalTheme.NONE -> return
    }
    val label = when (theme) {
        ResolvedSeasonalTheme.WINTER -> DesktopStrings["d_seasonal_badge_winter", "Winter"]
        ResolvedSeasonalTheme.CHRISTMAS -> DesktopStrings["d_seasonal_badge_christmas", "Christmas"]
        ResolvedSeasonalTheme.NONE -> return
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(tint.copy(alpha = if (isDark) 0.16f else 0.12f))
            .border(0.75.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = if (compact) 6.dp else 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(12.dp),
        )
        if (!compact) {
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = tint,
            )
        }
    }
}
