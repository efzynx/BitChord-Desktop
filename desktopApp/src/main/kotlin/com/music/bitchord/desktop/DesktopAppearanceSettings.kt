package com.music.bitchord.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate
import java.time.Month

/**
 * Optical fidelity tier for Apple/iPhone-style Liquid Glass on desktop:
 * - [LOW]: Lightweight frosted blur without lens refraction.
 * - [MEDIUM]: Balanced curved refraction and subtle prismatic edge dispersion.
 * - [HIGH]: Standard Apple-style deep lens refraction, vibrancy, and crisp specular bevel.
 * - [IMPRESSIVE]: High-res crystal refraction, strong 7-band chromatic dispersion, Fresnel gloss,
 *   and dual-lobe specular catchlight rims.
 */
internal enum class DesktopLiquidGlassLevel(
    val resolutionScale: Float,
    val blurDp: Float,
    val saturation: Float,
    val useRefraction: Boolean,
    val lensHeightDp: Float,
    val lensAmountDp: Float,
    val depthEffect: Float,
    val chromaticAberration: Float,
    val fresnelIntensity: Float,
    val rimBoost: Float,
    val secondaryRimAlpha: Float,
    val surfaceAlphaScale: Float,
) {
    LOW(
        resolutionScale = 0.30f,
        blurDp = 18f,
        saturation = 1.18f,
        useRefraction = false,
        lensHeightDp = 0f,
        lensAmountDp = 0f,
        depthEffect = 0f,
        chromaticAberration = 0f,
        fresnelIntensity = 0f,
        rimBoost = 0.68f,
        secondaryRimAlpha = 0f,
        surfaceAlphaScale = 1.15f,
    ),
    MEDIUM(
        resolutionScale = 0.44f,
        blurDp = 10.5f,
        saturation = 1.38f,
        useRefraction = true,
        lensHeightDp = 24f,
        lensAmountDp = 24f,
        depthEffect = 1.0f,
        chromaticAberration = 0.38f,
        fresnelIntensity = 0.14f,
        rimBoost = 0.85f,
        secondaryRimAlpha = 0.10f,
        surfaceAlphaScale = 1.02f,
    ),
    HIGH(
        resolutionScale = 0.58f,
        blurDp = 9.0f,
        saturation = 1.56f,
        useRefraction = true,
        lensHeightDp = 30f,
        lensAmountDp = 32f,
        depthEffect = 1.35f,
        chromaticAberration = 0.72f,
        fresnelIntensity = 0.20f,
        rimBoost = 1.0f,
        secondaryRimAlpha = 0.16f,
        surfaceAlphaScale = 0.94f,
    ),
    IMPRESSIVE(
        resolutionScale = 0.78f,
        blurDp = 7.5f,
        saturation = 1.80f,
        useRefraction = true,
        lensHeightDp = 38f,
        lensAmountDp = 42f,
        depthEffect = 1.75f,
        chromaticAberration = 1.25f,
        fresnelIntensity = 0.28f,
        rimBoost = 1.15f,
        secondaryRimAlpha = 0.22f,
        surfaceAlphaScale = 0.86f,
    );

    companion object {
        fun stored(raw: String): DesktopLiquidGlassLevel =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HIGH
    }
}

/**
 * Window color appearance mode on desktop (mirrors mobile `ThemeMode`).
 * - [SYSTEM]: Follows the operating system light/dark appearance.
 * - [LIGHT]: Bright Apple Music light theme.
 * - [DARK]: Classic dark theme.
 */
internal enum class DesktopThemeMode {
    SYSTEM,
    LIGHT,
    DARK;

    companion object {
        fun stored(raw: String): DesktopThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DARK
    }
}

/**
 * Backdrop rendering mode when [DesktopAppearanceSettings.ambientBackdrop] is active:
 * - [MESH]: Diffused multi-cell artwork color mesh.
 * - [FLAT_DOMINANT]: Single flat solid color extracted from the cover's dominant tone.
 */
internal enum class DesktopAmbientBackdropStyle {
    MESH,
    FLAT_DOMINANT;

    companion object {
        fun stored(raw: String): DesktopAmbientBackdropStyle =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MESH
    }
}

/**
 * Floating Mini Compact Player layout style:
 * - [DEFAULT]: Classic compact frosted card with left square cover and inline controls.
 * - [STYLE_1]: Asymmetric capsule card with circular cover art and slide-out quick actions.
 */
internal enum class DesktopMiniPlayerStyle {
    DEFAULT,
    STYLE_1;

    companion object {
        fun stored(raw: String): DesktopMiniPlayerStyle =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: STYLE_1
    }
}

/**
 * Full-screen Main Player layout style:
 * - [DEFAULT]: Apple Music-inspired layout with cover art, scrubber, and expandable panels.
 * - [TURNTABLE]: Split desktop stage with left spinning vinyl turntable, tonearm, arc scrubber, and right queue/lyrics deck.
 */
internal enum class DesktopMainPlayerStyle {
    DEFAULT,
    TURNTABLE;

    companion object {
        fun stored(raw: String): DesktopMainPlayerStyle =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DEFAULT
    }
}

/**
 * Seasonal holiday theme mode on desktop:
 * - [AUTO]: Activates Winter Frost automatically during winter (December through February) and disables itself outside winter dates.
 * - [WINTER]: Always uses the cool Winter Frost edition theme.
 * - [CHRISTMAS]: Always uses the festive Christmas Warmth edition theme.
 * - [OFF]: Disables all seasonal colors, snowfall, and holiday effects.
 */
internal enum class DesktopSeasonalThemeMode {
    AUTO,
    WINTER,
    CHRISTMAS,
    OFF;

    companion object {
        fun stored(raw: String): DesktopSeasonalThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: AUTO
    }
}

/** Concrete seasonal edition currently active in the UI. */
internal enum class ResolvedSeasonalTheme {
    NONE,
    WINTER,
    CHRISTMAS,
}

/** Snowfall overlay particle density preset. */
internal enum class DesktopSnowfallIntensity(
    val flakeCount: Int,
    val speedMultiplier: Float,
    val maxAlpha: Float,
) {
    OFF(flakeCount = 0, speedMultiplier = 0f, maxAlpha = 0f),
    LIGHT(flakeCount = 28, speedMultiplier = 0.72f, maxAlpha = 0.44f),
    MEDIUM(flakeCount = 58, speedMultiplier = 1.0f, maxAlpha = 0.60f),
    HEAVY(flakeCount = 104, speedMultiplier = 1.32f, maxAlpha = 0.76f);

    companion object {
        fun stored(raw: String): DesktopSnowfallIntensity =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LIGHT
    }
}

/**
 * The toggles read far from the Settings sheet that sets them.
 *
 * Mirrors Android's `AppSettings` for these few: a composable deep in the player or the lyrics
 * pane can collect one without it being threaded down through every caller.
 */
internal object DesktopAppearanceSettings {

    internal const val MIN_LIQUID_GLASS_SCALE = 1
    internal const val MAX_LIQUID_GLASS_SCALE = 10
    internal const val DEFAULT_LIQUID_GLASS_RAINBOW_SCALE = 6
    internal const val DEFAULT_LIQUID_GLASS_OUTLINE_REFLECTION_SCALE = 6

    internal const val MIN_GLOW_INTENSITY = 0.0f
    internal const val MAX_GLOW_INTENSITY = 1.0f
    internal const val DEFAULT_AMBIENT_WINDOW_GLOW_INTENSITY = 0.70f
    internal const val DEFAULT_MAIN_PLAYER_GLOW_INTENSITY = 1.0f

    internal const val MIN_TURNTABLE_DISC_SCALE = 0.75f
    internal const val MAX_TURNTABLE_DISC_SCALE = 1.30f
    internal const val DEFAULT_TURNTABLE_DISC_SCALE = 1.0f

    internal const val MIN_TURNTABLE_ARTIST_SCALE = 0.80f
    internal const val MAX_TURNTABLE_ARTIST_SCALE = 1.60f
    internal const val DEFAULT_TURNTABLE_ARTIST_SCALE = 1.25f

    internal const val MIN_TURNTABLE_DECK_SCALE = 0.85f
    internal const val MAX_TURNTABLE_DECK_SCALE = 1.25f
    internal const val DEFAULT_TURNTABLE_DECK_SCALE = 1.0f

    internal const val MIN_SEASONAL_FROST_INTENSITY = 0.25f
    internal const val MAX_SEASONAL_FROST_INTENSITY = 2.0f
    internal const val DEFAULT_SEASONAL_FROST_INTENSITY = 1.0f

    internal const val MIN_SEASONAL_FROST_SPREAD = 0.40f
    internal const val MAX_SEASONAL_FROST_SPREAD = 2.0f
    internal const val DEFAULT_SEASONAL_FROST_SPREAD = 1.0f

    internal const val MIN_SEASONAL_ORNAMENTS = 0.0f
    internal const val MAX_SEASONAL_ORNAMENTS = 2.0f
    internal const val DEFAULT_SEASONAL_ORNAMENTS = 1.0f

    internal const val MIN_SEASONAL_CHRISTMAS_GLOW = 0.25f
    internal const val MAX_SEASONAL_CHRISTMAS_GLOW = 2.0f
    internal const val DEFAULT_SEASONAL_CHRISTMAS_GLOW = 1.0f

    private fun flag(key: String, default: Boolean) =
        MutableStateFlow(DesktopPersistence().boolean(key, default))

    private val _themeMode = MutableStateFlow(
        DesktopThemeMode.stored(DesktopPersistence().string(KEY_THEME_MODE, DesktopThemeMode.DARK.name)),
    )
    private val _reduceAnimation = flag(KEY_REDUCE_ANIMATION, false)
    private val _reduceDynamicBlur = flag(KEY_REDUCE_DYNAMIC_BLUR, false)
    private val _disableBlendEffects = flag(KEY_DISABLE_BLEND_EFFECTS, false)
    private val _liquidGlass = flag(KEY_LIQUID_GLASS, false)
    private val _liquidGlassLevel = MutableStateFlow(
        DesktopLiquidGlassLevel.stored(DesktopPersistence().string(KEY_LIQUID_GLASS_LEVEL, DesktopLiquidGlassLevel.HIGH.name)),
    )
    private val _liquidGlassRainbowScale = MutableStateFlow(
        DesktopPersistence().int(KEY_LIQUID_GLASS_RAINBOW, DEFAULT_LIQUID_GLASS_RAINBOW_SCALE)
            .coerceIn(MIN_LIQUID_GLASS_SCALE, MAX_LIQUID_GLASS_SCALE),
    )
    private val _liquidGlassOutlineReflectionScale = MutableStateFlow(
        DesktopPersistence().int(KEY_LIQUID_GLASS_OUTLINE_REFLECTION, DEFAULT_LIQUID_GLASS_OUTLINE_REFLECTION_SCALE)
            .coerceIn(MIN_LIQUID_GLASS_SCALE, MAX_LIQUID_GLASS_SCALE),
    )
    private val _glassPerformance = flag(KEY_GLASS_PERFORMANCE, false)
    private val _highPerformanceMode = flag(KEY_HIGH_PERFORMANCE_MODE, false)
    private val _performanceRefreshRate = MutableStateFlow(
        DesktopDisplayPerformance.resolveRefreshRate(
            DesktopPersistence().int(
                KEY_PERFORMANCE_REFRESH_RATE,
                DesktopDisplayPerformance.defaultPreferredRefreshRate(),
            ),
        ),
    )
    private val _hideVolumeBar = flag(KEY_HIDE_VOLUME_BAR, false)
    private val _hideLyricsPreview = flag(KEY_HIDE_LYRICS_PREVIEW, false)
    private val _autoHideLyricsInVideo = flag(KEY_AUTO_HIDE_LYRICS_IN_VIDEO, true)
    private val _revealedVideoLyricsId = MutableStateFlow<String?>(null)
    private val _swipeBackGesture = flag(KEY_SWIPE_BACK_GESTURE, true)
    private val _ambientBackdrop = flag(KEY_AMBIENT_BACKDROP, false)
    private val _ambientBackdropStyle = MutableStateFlow(
        DesktopAmbientBackdropStyle.stored(
            DesktopPersistence().string(KEY_AMBIENT_BACKDROP_STYLE, DesktopAmbientBackdropStyle.MESH.name),
        ),
    )
    private val _ambientWindowGlowIntensity = MutableStateFlow(
        storedScale(KEY_AMBIENT_WINDOW_GLOW_PCT, DEFAULT_AMBIENT_WINDOW_GLOW_INTENSITY, MIN_GLOW_INTENSITY, MAX_GLOW_INTENSITY),
    )
    private val _mainPlayerGlowIntensity = MutableStateFlow(
        storedScale(KEY_MAIN_PLAYER_GLOW_PCT, DEFAULT_MAIN_PLAYER_GLOW_INTENSITY, MIN_GLOW_INTENSITY, MAX_GLOW_INTENSITY),
    )
    private val _smoothTransitions = flag(KEY_SMOOTH_TRANSITIONS, true)
    private val _glassClickAnimations = flag(KEY_GLASS_CLICK_ANIMATIONS, true)
    private val _showWelcomeMessage = flag(KEY_SHOW_WELCOME_MESSAGE, true)
    private val _autoMusicVideo = flag(KEY_AUTO_MUSIC_VIDEO, false)
    private val _miniPlayerStyle = MutableStateFlow(
        DesktopMiniPlayerStyle.stored(
            DesktopPersistence().string(KEY_MINI_PLAYER_STYLE, DesktopMiniPlayerStyle.STYLE_1.name),
        ),
    )
    private val _mainPlayerStyle = MutableStateFlow(
        DesktopMainPlayerStyle.stored(
            DesktopPersistence().string(KEY_MAIN_PLAYER_STYLE, DesktopMainPlayerStyle.DEFAULT.name),
        ),
    )
    private val _turntableDiscScale = MutableStateFlow(
        storedScale(KEY_TURNTABLE_DISC_SCALE_PCT, DEFAULT_TURNTABLE_DISC_SCALE, MIN_TURNTABLE_DISC_SCALE, MAX_TURNTABLE_DISC_SCALE),
    )
    private val _turntableArtistScale = MutableStateFlow(
        storedScale(KEY_TURNTABLE_ARTIST_SCALE_PCT, DEFAULT_TURNTABLE_ARTIST_SCALE, MIN_TURNTABLE_ARTIST_SCALE, MAX_TURNTABLE_ARTIST_SCALE),
    )
    private val _turntableDeckScale = MutableStateFlow(
        storedScale(KEY_TURNTABLE_DECK_SCALE_PCT, DEFAULT_TURNTABLE_DECK_SCALE, MIN_TURNTABLE_DECK_SCALE, MAX_TURNTABLE_DECK_SCALE),
    )
    private val _seasonalThemeMode = MutableStateFlow(
        DesktopSeasonalThemeMode.stored(
            DesktopPersistence().string(KEY_SEASONAL_THEME_MODE, DesktopSeasonalThemeMode.AUTO.name),
        ),
    )
    private val _snowfallIntensity = MutableStateFlow(
        DesktopSnowfallIntensity.stored(
            DesktopPersistence().string(KEY_SNOWFALL_INTENSITY, DesktopSnowfallIntensity.LIGHT.name),
        ),
    )
    private val _seasonalVisualEffects = flag(KEY_SEASONAL_VISUAL_EFFECTS, true)
    private val _seasonalFrostIntensity = MutableStateFlow(
        storedScale(KEY_SEASONAL_FROST_INTENSITY_PCT, DEFAULT_SEASONAL_FROST_INTENSITY, MIN_SEASONAL_FROST_INTENSITY, MAX_SEASONAL_FROST_INTENSITY),
    )
    private val _seasonalFrostSpread = MutableStateFlow(
        storedScale(KEY_SEASONAL_FROST_SPREAD_PCT, DEFAULT_SEASONAL_FROST_SPREAD, MIN_SEASONAL_FROST_SPREAD, MAX_SEASONAL_FROST_SPREAD),
    )
    private val _seasonalWinterOrnaments = MutableStateFlow(
        storedScale(KEY_SEASONAL_WINTER_ORNAMENTS_PCT, DEFAULT_SEASONAL_ORNAMENTS, MIN_SEASONAL_ORNAMENTS, MAX_SEASONAL_ORNAMENTS),
    )
    private val _seasonalChristmasOrnaments = MutableStateFlow(
        storedScale(KEY_SEASONAL_CHRISTMAS_ORNAMENTS_PCT, DEFAULT_SEASONAL_ORNAMENTS, MIN_SEASONAL_ORNAMENTS, MAX_SEASONAL_ORNAMENTS),
    )
    private val _seasonalChristmasGlow = MutableStateFlow(
        storedScale(KEY_SEASONAL_CHRISTMAS_GLOW_PCT, DEFAULT_SEASONAL_CHRISTMAS_GLOW, MIN_SEASONAL_CHRISTMAS_GLOW, MAX_SEASONAL_CHRISTMAS_GLOW),
    )

    private fun storedScale(key: String, default: Float, min: Float, max: Float): Float {
        val defaultPct = kotlin.math.round(default * 100f).toInt()
        val pct = DesktopPersistence().int(key, defaultPct)
        return (pct / 100f).coerceIn(min, max)
    }

    /** App-wide appearance mode (`System`, `Light`, `Dark`). */
    val themeMode: StateFlow<DesktopThemeMode> = _themeMode

    /** Freezes the main player's gradient instead of drifting. */
    val reduceAnimation: StateFlow<Boolean> = _reduceAnimation

    /** Swaps frosted glass for solid fills across the app. */
    val reduceDynamicBlur: StateFlow<Boolean> = _reduceDynamicBlur

    /** Draws player icons, text, and dark menus in plain white without artwork colour blending. */
    val disableBlendEffects: StateFlow<Boolean> = _disableBlendEffects

    /** Apple-style refracting glass on floating bars and panels (Windows 10+ and Linux/macOS). */
    val liquidGlass: StateFlow<Boolean> = _liquidGlass

    /** Optical fidelity tier while [liquidGlass] is active. */
    val liquidGlassLevel: StateFlow<DesktopLiquidGlassLevel> = _liquidGlassLevel

    /** Custom 1..10 chromatic rainbow dispersion scale while refraction is active. */
    val liquidGlassRainbowScale: StateFlow<Int> = _liquidGlassRainbowScale

    /** Custom 1..10 outline specular catchlight & Fresnel bevel reflection scale. */
    val liquidGlassOutlineReflectionScale: StateFlow<Int> = _liquidGlassOutlineReflectionScale

    /** Uses frosted blur without edge lens refraction to reduce GPU load while [liquidGlass] is on. */
    val glassPerformance: StateFlow<Boolean> = _glassPerformance

    /** Enables full animations & blur and targets the display's higher refresh rate. */
    val highPerformanceMode: StateFlow<Boolean> = _highPerformanceMode

    /** Selected refresh rate target while [highPerformanceMode] is active. */
    val performanceRefreshRate: StateFlow<Int> = _performanceRefreshRate

    /** Removes the volume slider from the main player. */
    val hideVolumeBar: StateFlow<Boolean> = _hideVolumeBar

    /** Hides the live lyric preview strip on the main player screen. */
    val hideLyricsPreview: StateFlow<Boolean> = _hideLyricsPreview

    /** Automatically hides the live lyric strip while music video mode is active. */
    val autoHideLyricsInVideo: StateFlow<Boolean> = _autoHideLyricsInVideo

    /** Video ID whose lyric strip the user temporarily re-enabled during video playback. */
    val revealedVideoLyricsId: StateFlow<String?> = _revealedVideoLyricsId

    /** Enables navigating back with mouse Back button or left-to-right two-finger trackpad swipe. */
    val swipeBackGesture: StateFlow<Boolean> = _swipeBackGesture

    /** Diffuses current artwork colors under the window glass chrome like Apple Music. */
    val ambientBackdrop: StateFlow<Boolean> = _ambientBackdrop

    /** Active ambient glow rendering style (`MESH` or `FLAT_DOMINANT`). */
    val ambientBackdropStyle: StateFlow<DesktopAmbientBackdropStyle> = _ambientBackdropStyle

    /** Intensity (0f..1f) of the ambient artwork glow behind regular desktop pages. */
    val ambientWindowGlowIntensity: StateFlow<Float> = _ambientWindowGlowIntensity

    /** Intensity (0f..1f) of the ambient artwork mesh backdrop inside the full-screen Main Player. */
    val mainPlayerGlowIntensity: StateFlow<Float> = _mainPlayerGlowIntensity

    /** Smooth crossfade and directional slide transitions across desktop pages and segmented tabs. */
    val smoothTransitions: StateFlow<Boolean> = _smoothTransitions

    /** Tactile Liquid Glass squish and catchlight ripple animations when clicking controls. */
    val glassClickAnimations: StateFlow<Boolean> = _glassClickAnimations

    /** Shows a dismissible welcome dialog when opening BitChord Desktop. */
    val showWelcomeMessage: StateFlow<Boolean> = _showWelcomeMessage

    /** Automatically plays video streams for video-flagged tracks instead of requiring a manual switch. */
    val autoMusicVideo: StateFlow<Boolean> = _autoMusicVideo

    /** Selected layout style for the floating Mini Compact Player window. */
    val miniPlayerStyle: StateFlow<DesktopMiniPlayerStyle> = _miniPlayerStyle

    /** Selected layout style for the full-screen Main Player sheet. */
    val mainPlayerStyle: StateFlow<DesktopMainPlayerStyle> = _mainPlayerStyle

    /** Scale multiplier for the spinning vinyl disc & stage in Turntable mode. */
    val turntableDiscScale: StateFlow<Float> = _turntableDiscScale

    /** Scale multiplier for the hero artist headline in Turntable mode. */
    val turntableArtistScale: StateFlow<Float> = _turntableArtistScale

    /** Scale multiplier for metadata, tabs, and queue rows in Turntable mode. */
    val turntableDeckScale: StateFlow<Float> = _turntableDeckScale

    /** Seasonal theme mode (`Auto` winter dates, `Winter`, `Christmas`, or `Off`). */
    val seasonalThemeMode: StateFlow<DesktopSeasonalThemeMode> = _seasonalThemeMode

    /** Snowfall density preset (`Off`, `Light`, `Medium`, or `Heavy`). */
    val snowfallIntensity: StateFlow<DesktopSnowfallIntensity> = _snowfallIntensity

    /** Extra seasonal frost glow, chrome highlights, and ambient shimmer when a seasonal edition is active. */
    val seasonalVisualEffects: StateFlow<Boolean> = _seasonalVisualEffects

    /** Intensity multiplier for Winter ice frost opacity across glass and window edges. */
    val seasonalFrostIntensity: StateFlow<Float> = _seasonalFrostIntensity

    /** Spread / area width multiplier for how far Winter frost reaches inward from borders. */
    val seasonalFrostSpread: StateFlow<Float> = _seasonalFrostSpread

    /** Density multiplier for Winter crystalline ice & hanging frost ornaments. */
    val seasonalWinterOrnaments: StateFlow<Float> = _seasonalWinterOrnaments

    /** Density multiplier for Christmas garland lights, tree baubles, and sidebar ornaments. */
    val seasonalChristmasOrnaments: StateFlow<Float> = _seasonalChristmasOrnaments

    /** Warmth and glow intensity multiplier for Christmas lighting and ambient aura. */
    val seasonalChristmasGlow: StateFlow<Float> = _seasonalChristmasGlow

    internal fun isWinterPeriod(date: LocalDate = LocalDate.now()): Boolean =
        date.month == Month.DECEMBER || date.month == Month.JANUARY || date.month == Month.FEBRUARY

    internal fun resolveSeasonalTheme(
        mode: DesktopSeasonalThemeMode = _seasonalThemeMode.value,
        date: LocalDate = LocalDate.now(),
    ): ResolvedSeasonalTheme = when (mode) {
        DesktopSeasonalThemeMode.OFF -> ResolvedSeasonalTheme.NONE
        DesktopSeasonalThemeMode.WINTER -> ResolvedSeasonalTheme.WINTER
        DesktopSeasonalThemeMode.CHRISTMAS -> ResolvedSeasonalTheme.CHRISTMAS
        DesktopSeasonalThemeMode.AUTO ->
            if (isWinterPeriod(date)) ResolvedSeasonalTheme.WINTER else ResolvedSeasonalTheme.NONE
    }

    init {
        if (_highPerformanceMode.value) {
            if (_reduceAnimation.value) setReduceAnimation(false)
            if (_reduceDynamicBlur.value) setReduceDynamicBlur(false)
        }
    }

    fun setThemeMode(mode: DesktopThemeMode) {
        DesktopPersistence().saveString(KEY_THEME_MODE, mode.name)
        _themeMode.value = mode
    }

    fun setReduceAnimation(value: Boolean) {
        write(KEY_REDUCE_ANIMATION, value, _reduceAnimation)
        if (value && _highPerformanceMode.value) {
            write(KEY_HIGH_PERFORMANCE_MODE, false, _highPerformanceMode)
        }
    }

    fun setReduceDynamicBlur(value: Boolean) {
        write(KEY_REDUCE_DYNAMIC_BLUR, value, _reduceDynamicBlur)
        if (value && _highPerformanceMode.value) {
            write(KEY_HIGH_PERFORMANCE_MODE, false, _highPerformanceMode)
        }
    }

    fun setDisableBlendEffects(value: Boolean) =
        write(KEY_DISABLE_BLEND_EFFECTS, value, _disableBlendEffects)

    fun setLiquidGlass(value: Boolean) = write(KEY_LIQUID_GLASS, value, _liquidGlass)

    fun setLiquidGlassLevel(level: DesktopLiquidGlassLevel) {
        DesktopPersistence().saveString(KEY_LIQUID_GLASS_LEVEL, level.name)
        _liquidGlassLevel.value = level
    }

    fun setLiquidGlassRainbowScale(scale: Int) {
        val clamped = scale.coerceIn(MIN_LIQUID_GLASS_SCALE, MAX_LIQUID_GLASS_SCALE)
        DesktopPersistence().saveInt(KEY_LIQUID_GLASS_RAINBOW, clamped)
        _liquidGlassRainbowScale.value = clamped
    }

    fun setLiquidGlassOutlineReflectionScale(scale: Int) {
        val clamped = scale.coerceIn(MIN_LIQUID_GLASS_SCALE, MAX_LIQUID_GLASS_SCALE)
        DesktopPersistence().saveInt(KEY_LIQUID_GLASS_OUTLINE_REFLECTION, clamped)
        _liquidGlassOutlineReflectionScale.value = clamped
    }

    fun resetLiquidGlassAdvanced() {
        setLiquidGlassRainbowScale(DEFAULT_LIQUID_GLASS_RAINBOW_SCALE)
        setLiquidGlassOutlineReflectionScale(DEFAULT_LIQUID_GLASS_OUTLINE_REFLECTION_SCALE)
    }

    /**
     * Maps the user's 1..10 rainbow distortion scale and selected fidelity [level] into the SkSL
     * `chromaticAberration` uniform (7-band corner prism split).
     */
    internal fun effectiveChromaticAberration(
        level: DesktopLiquidGlassLevel,
        rainbowScale: Int,
    ): Float {
        if (!level.useRefraction) return 0f
        val clamped = rainbowScale.coerceIn(MIN_LIQUID_GLASS_SCALE, MAX_LIQUID_GLASS_SCALE)
        val norm = (clamped - 1) / 9f
        val curve = 0.08f + Math.pow(norm.toDouble(), 1.25).toFloat() * 1.92f
        val levelWeight = when (level) {
            DesktopLiquidGlassLevel.LOW -> 0f
            DesktopLiquidGlassLevel.MEDIUM -> 0.72f
            DesktopLiquidGlassLevel.HIGH -> 1.0f
            DesktopLiquidGlassLevel.IMPRESSIVE -> 1.32f
        }
        return curve * levelWeight
    }

    /**
     * Maps the user's 1..10 outline reflection scale into a catchlight/Fresnel multiplier.
     */
    internal fun effectiveOutlineReflectionFactor(scale: Int): Float {
        val clamped = scale.coerceIn(MIN_LIQUID_GLASS_SCALE, MAX_LIQUID_GLASS_SCALE)
        val norm = (clamped - 1) / 9f
        return 0.22f + norm * 1.98f
    }

    fun setGlassPerformance(value: Boolean) = write(KEY_GLASS_PERFORMANCE, value, _glassPerformance)

    fun setHighPerformanceMode(value: Boolean) {
        write(KEY_HIGH_PERFORMANCE_MODE, value, _highPerformanceMode)
        if (value) {
            if (_reduceAnimation.value) write(KEY_REDUCE_ANIMATION, false, _reduceAnimation)
            if (_reduceDynamicBlur.value) write(KEY_REDUCE_DYNAMIC_BLUR, false, _reduceDynamicBlur)
        }
    }

    fun setPerformanceRefreshRate(value: Int) {
        val normalized = DesktopDisplayPerformance.resolveRefreshRate(value)
        DesktopPersistence().saveInt(KEY_PERFORMANCE_REFRESH_RATE, normalized)
        _performanceRefreshRate.value = normalized
    }

    fun setHideVolumeBar(value: Boolean) = write(KEY_HIDE_VOLUME_BAR, value, _hideVolumeBar)

    fun setHideLyricsPreview(value: Boolean) = write(KEY_HIDE_LYRICS_PREVIEW, value, _hideLyricsPreview)

    fun setAutoHideLyricsInVideo(value: Boolean) = write(KEY_AUTO_HIDE_LYRICS_IN_VIDEO, value, _autoHideLyricsInVideo)

    fun setVideoLyricsRevealed(videoId: String, revealed: Boolean) {
        _revealedVideoLyricsId.value = if (revealed) videoId else if (_revealedVideoLyricsId.value == videoId) null else _revealedVideoLyricsId.value
    }

    fun setSwipeBackGesture(value: Boolean) = write(KEY_SWIPE_BACK_GESTURE, value, _swipeBackGesture)

    fun setAmbientBackdrop(value: Boolean) = write(KEY_AMBIENT_BACKDROP, value, _ambientBackdrop)

    fun setAmbientBackdropStyle(style: DesktopAmbientBackdropStyle) {
        DesktopPersistence().saveString(KEY_AMBIENT_BACKDROP_STYLE, style.name)
        _ambientBackdropStyle.value = style
    }

    fun setAmbientWindowGlowIntensity(intensity: Float) =
        writeScale(KEY_AMBIENT_WINDOW_GLOW_PCT, intensity, MIN_GLOW_INTENSITY, MAX_GLOW_INTENSITY, _ambientWindowGlowIntensity)

    fun setMainPlayerGlowIntensity(intensity: Float) =
        writeScale(KEY_MAIN_PLAYER_GLOW_PCT, intensity, MIN_GLOW_INTENSITY, MAX_GLOW_INTENSITY, _mainPlayerGlowIntensity)

    fun setSmoothTransitions(value: Boolean) = write(KEY_SMOOTH_TRANSITIONS, value, _smoothTransitions)

    fun setGlassClickAnimations(value: Boolean) = write(KEY_GLASS_CLICK_ANIMATIONS, value, _glassClickAnimations)

    fun setShowWelcomeMessage(value: Boolean) = write(KEY_SHOW_WELCOME_MESSAGE, value, _showWelcomeMessage)

    fun setAutoMusicVideo(value: Boolean) = write(KEY_AUTO_MUSIC_VIDEO, value, _autoMusicVideo)

    fun setMiniPlayerStyle(style: DesktopMiniPlayerStyle) {
        DesktopPersistence().saveString(KEY_MINI_PLAYER_STYLE, style.name)
        _miniPlayerStyle.value = style
    }

    fun setMainPlayerStyle(style: DesktopMainPlayerStyle) {
        DesktopPersistence().saveString(KEY_MAIN_PLAYER_STYLE, style.name)
        _mainPlayerStyle.value = style
    }

    fun setTurntableDiscScale(scale: Float) =
        writeScale(KEY_TURNTABLE_DISC_SCALE_PCT, scale, MIN_TURNTABLE_DISC_SCALE, MAX_TURNTABLE_DISC_SCALE, _turntableDiscScale)

    fun setTurntableArtistScale(scale: Float) =
        writeScale(KEY_TURNTABLE_ARTIST_SCALE_PCT, scale, MIN_TURNTABLE_ARTIST_SCALE, MAX_TURNTABLE_ARTIST_SCALE, _turntableArtistScale)

    fun setTurntableDeckScale(scale: Float) =
        writeScale(KEY_TURNTABLE_DECK_SCALE_PCT, scale, MIN_TURNTABLE_DECK_SCALE, MAX_TURNTABLE_DECK_SCALE, _turntableDeckScale)

    fun resetTurntableLayoutScales() {
        setTurntableDiscScale(DEFAULT_TURNTABLE_DISC_SCALE)
        setTurntableArtistScale(DEFAULT_TURNTABLE_ARTIST_SCALE)
        setTurntableDeckScale(DEFAULT_TURNTABLE_DECK_SCALE)
    }

    fun setSeasonalThemeMode(mode: DesktopSeasonalThemeMode) {
        DesktopPersistence().saveString(KEY_SEASONAL_THEME_MODE, mode.name)
        _seasonalThemeMode.value = mode
    }

    fun setSnowfallIntensity(intensity: DesktopSnowfallIntensity) {
        DesktopPersistence().saveString(KEY_SNOWFALL_INTENSITY, intensity.name)
        _snowfallIntensity.value = intensity
    }

    fun setSeasonalVisualEffects(value: Boolean) = write(KEY_SEASONAL_VISUAL_EFFECTS, value, _seasonalVisualEffects)

    fun setSeasonalFrostIntensity(scale: Float) =
        writeScale(KEY_SEASONAL_FROST_INTENSITY_PCT, scale, MIN_SEASONAL_FROST_INTENSITY, MAX_SEASONAL_FROST_INTENSITY, _seasonalFrostIntensity)

    fun setSeasonalFrostSpread(scale: Float) =
        writeScale(KEY_SEASONAL_FROST_SPREAD_PCT, scale, MIN_SEASONAL_FROST_SPREAD, MAX_SEASONAL_FROST_SPREAD, _seasonalFrostSpread)

    fun setSeasonalWinterOrnaments(scale: Float) =
        writeScale(KEY_SEASONAL_WINTER_ORNAMENTS_PCT, scale, MIN_SEASONAL_ORNAMENTS, MAX_SEASONAL_ORNAMENTS, _seasonalWinterOrnaments)

    fun setSeasonalChristmasOrnaments(scale: Float) =
        writeScale(KEY_SEASONAL_CHRISTMAS_ORNAMENTS_PCT, scale, MIN_SEASONAL_ORNAMENTS, MAX_SEASONAL_ORNAMENTS, _seasonalChristmasOrnaments)

    fun setSeasonalChristmasGlow(scale: Float) =
        writeScale(KEY_SEASONAL_CHRISTMAS_GLOW_PCT, scale, MIN_SEASONAL_CHRISTMAS_GLOW, MAX_SEASONAL_CHRISTMAS_GLOW, _seasonalChristmasGlow)

    fun resetSeasonalAdvanced() {
        setSeasonalFrostIntensity(DEFAULT_SEASONAL_FROST_INTENSITY)
        setSeasonalFrostSpread(DEFAULT_SEASONAL_FROST_SPREAD)
        setSeasonalWinterOrnaments(DEFAULT_SEASONAL_ORNAMENTS)
        setSeasonalChristmasOrnaments(DEFAULT_SEASONAL_ORNAMENTS)
        setSeasonalChristmasGlow(DEFAULT_SEASONAL_CHRISTMAS_GLOW)
    }

    private fun writeScale(
        key: String,
        value: Float,
        min: Float,
        max: Float,
        into: MutableStateFlow<Float>,
    ) {
        val clamped = value.coerceIn(min, max)
        val pct = kotlin.math.round(clamped * 100f).toInt()
        DesktopPersistence().saveInt(key, pct)
        into.value = pct / 100f
    }

    private fun write(key: String, value: Boolean, into: MutableStateFlow<Boolean>) {
        DesktopPersistence().saveBoolean(key, value)
        into.value = value
    }

    internal const val KEY_THEME_MODE = "theme_mode"
    internal const val KEY_REDUCE_ANIMATION = "reduce_animation"
    internal const val KEY_REDUCE_DYNAMIC_BLUR = "reduce_dynamic_blur"
    internal const val KEY_DISABLE_BLEND_EFFECTS = "disable_blend_effects"
    internal const val KEY_LIQUID_GLASS = "liquid_glass"
    internal const val KEY_LIQUID_GLASS_LEVEL = "liquid_glass_level"
    internal const val KEY_LIQUID_GLASS_RAINBOW = "liquid_glass_rainbow_scale"
    internal const val KEY_LIQUID_GLASS_OUTLINE_REFLECTION = "liquid_glass_outline_reflection_scale"
    internal const val KEY_GLASS_PERFORMANCE = "glass_performance"
    internal const val KEY_HIGH_PERFORMANCE_MODE = "high_performance_mode"
    internal const val KEY_PERFORMANCE_REFRESH_RATE = "performance_refresh_rate"
    internal const val KEY_HIDE_VOLUME_BAR = "hide_volume_bar"
    internal const val KEY_HIDE_LYRICS_PREVIEW = "hide_lyrics_preview"
    internal const val KEY_AUTO_HIDE_LYRICS_IN_VIDEO = "auto_hide_lyrics_in_video"
    internal const val KEY_SWIPE_BACK_GESTURE = "swipe_back_gesture"
    internal const val KEY_AMBIENT_BACKDROP = "ambient_backdrop"
    internal const val KEY_AMBIENT_BACKDROP_STYLE = "ambient_backdrop_style"
    internal const val KEY_AMBIENT_WINDOW_GLOW_PCT = "ambient_window_glow_pct"
    internal const val KEY_MAIN_PLAYER_GLOW_PCT = "main_player_glow_pct"
    internal const val KEY_SMOOTH_TRANSITIONS = "smooth_transitions"
    internal const val KEY_GLASS_CLICK_ANIMATIONS = "glass_click_animations"
    internal const val KEY_SHOW_WELCOME_MESSAGE = "show_welcome_message"
    internal const val KEY_AUTO_MUSIC_VIDEO = "auto_music_video"
    internal const val KEY_MINI_PLAYER_STYLE = "mini_player_style"
    internal const val KEY_MAIN_PLAYER_STYLE = "main_player_style"
    internal const val KEY_TURNTABLE_DISC_SCALE_PCT = "turntable_disc_scale_pct"
    internal const val KEY_TURNTABLE_ARTIST_SCALE_PCT = "turntable_artist_scale_pct"
    internal const val KEY_TURNTABLE_DECK_SCALE_PCT = "turntable_deck_scale_pct"
    internal const val KEY_SEASONAL_THEME_MODE = "seasonal_theme_mode"
    internal const val KEY_SNOWFALL_INTENSITY = "snowfall_intensity"
    internal const val KEY_SEASONAL_VISUAL_EFFECTS = "seasonal_visual_effects"
    internal const val KEY_SEASONAL_FROST_INTENSITY_PCT = "seasonal_frost_intensity_pct"
    internal const val KEY_SEASONAL_FROST_SPREAD_PCT = "seasonal_frost_spread_pct"
    internal const val KEY_SEASONAL_WINTER_ORNAMENTS_PCT = "seasonal_winter_ornaments_pct"
    internal const val KEY_SEASONAL_CHRISTMAS_ORNAMENTS_PCT = "seasonal_christmas_ornaments_pct"
    internal const val KEY_SEASONAL_CHRISTMAS_GLOW_PCT = "seasonal_christmas_glow_pct"
}
