package com.originhooks.app.ui

import android.annotation.SuppressLint
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.BuildConfig
import com.originhooks.app.data.UpdateChecker
import com.originhooks.app.model.AppLanguage
import com.originhooks.app.model.AppUiStyle
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.model.ThemeMode
import com.originhooks.app.ui.theme.LocalIsDarkTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch

private const val WELCOME_PAGE_COUNT = 5
private const val TELEGRAM_URL = "https://t.me/The_Doctor_N"

private data class WelcomePalette(
    val isDark: Boolean,
    val canvasBg: Color,
    val cardBg: Color,
    val cardElevated: Color,
    val borderColor: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val cardRadius: Dp,
)

private data class WelcomeHighlightItem(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val tint: Color,
    val onClick: () -> Unit,
)

@Composable
fun WelcomeOnboardingScreen(
    state: OriginHooksUiState,
    actions: OriginHooksActions,
    isReplay: Boolean,
    onFinish: () -> Unit,
    onOpenThemeStudio: () -> Unit,
    onOpenFeature: (String) -> Unit,
) {
    val strings = LocalAppStrings.current
    val isDark = LocalIsDarkTheme.current
    val pureBlack = state.settings.pureBlack
    val isMaterial = state.settings.uiStyle == AppUiStyle.MATERIAL
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { WELCOME_PAGE_COUNT })

    val rawAccent = scheme.primary
    val accent by animateColorAsState(
        targetValue = rawAccent,
        animationSpec = tween(360),
        label = "welcome_accent",
    )
    val tertiary by animateColorAsState(
        targetValue = scheme.tertiary,
        animationSpec = tween(420),
        label = "welcome_tertiary",
    )
    val canvasBg by animateColorAsState(
        targetValue = when {
            isDark && pureBlack -> Color.Black
            isDark -> lerp(Color(0xFF090B12), scheme.surfaceContainerLowest, 0.25f)
            else -> lerp(Color(0xFFF3F6FC), scheme.surfaceContainerLowest, 0.35f)
        },
        animationSpec = tween(320),
        label = "welcome_canvas_bg",
    )
    val cardBg by animateColorAsState(
        targetValue = when {
            isDark && pureBlack -> Color(0xFF0F1117)
            isDark -> lerp(Color(0xFF131724), scheme.surfaceContainer, 0.35f)
            else -> Color.White
        },
        animationSpec = tween(320),
        label = "welcome_card_bg",
    )
    val cardElevated by animateColorAsState(
        targetValue = when {
            isDark && pureBlack -> Color(0xFF181B24)
            isDark -> Color(0xFF1B2030)
            else -> Color(0xFFEEF2FA)
        },
        animationSpec = tween(320),
        label = "welcome_card_elevated",
    )
    val cardRadius by animateDpAsState(
        targetValue = if (isMaterial) 26.dp else 20.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "welcome_card_radius",
    )

    val palette = WelcomePalette(
        isDark = isDark,
        canvasBg = canvasBg,
        cardBg = cardBg,
        cardElevated = cardElevated,
        borderColor = if (isDark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.07f),
        textPrimary = if (isDark) Color(0xFFF3F6FC) else Color(0xFF0E1320),
        textSecondary = if (isDark) Color(0xFF98A3BA) else Color(0xFF535E74),
        accent = accent,
        onAccent = scheme.onPrimary,
        accentSoft = accent.copy(alpha = if (isDark) 0.18f else 0.12f),
        cardRadius = cardRadius,
    )

    val auraShiftX by animateFloatAsState(
        targetValue = when (pagerState.currentPage) {
            0 -> 0.50f
            1 -> 0.24f
            2 -> 0.78f
            3 -> 0.32f
            else -> 0.68f
        },
        animationSpec = tween(550, easing = FastOutSlowInEasing),
        label = "aura_x",
    )
    val auraShiftY by animateFloatAsState(
        targetValue = when (pagerState.currentPage) {
            0 -> 0.22f
            1 -> 0.18f
            2 -> 0.26f
            3 -> 0.20f
            else -> 0.17f
        },
        animationSpec = tween(550, easing = FastOutSlowInEasing),
        label = "aura_y",
    )
    val heroAccentOverride by animateColorAsState(
        targetValue = if (pagerState.currentPage == 3) {
            if (state.isLsposedActive) Color(0xFF22C55E) else Color(0xFFF59E0B)
        } else {
            accent
        },
        animationSpec = tween(380),
        label = "hero_accent",
    )

    var logoReplayTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage == 0) kotlinx.coroutines.delay(280L)
        com.originhooks.app.ui.home.CompanionEventBus.emitOnboardingPage(pagerState.currentPage)
    }

    BackHandler(enabled = pagerState.currentPage > 0 || isReplay) {
        if (pagerState.currentPage > 0) {
            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
        } else if (isReplay) {
            onFinish()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvasBg),
    ) {
        // Ambient kinetic aura backdrop (drifts smoothly across pages)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val mainAlpha = when {
                isDark && pureBlack -> 0.13f
                isDark -> 0.20f
                else -> 0.14f
            }
            val subAlpha = when {
                isDark && pureBlack -> 0.08f
                isDark -> 0.12f
                else -> 0.09f
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(heroAccentOverride.copy(alpha = mainAlpha), Color.Transparent),
                    center = Offset(w * auraShiftX, h * auraShiftY),
                    radius = maxOf(w, h) * 0.56f,
                ),
                radius = maxOf(w, h) * 0.56f,
                center = Offset(w * auraShiftX, h * auraShiftY),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(tertiary.copy(alpha = subAlpha), Color.Transparent),
                    center = Offset(w * (1f - auraShiftX * 0.7f), h * 0.86f),
                    radius = maxOf(w, h) * 0.48f,
                ),
                radius = maxOf(w, h) * 0.48f,
                center = Offset(w * (1f - auraShiftX * 0.7f), h * 0.86f),
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            val compactHeight = maxHeight < 650.dp
            val heroSize = if (compactHeight) 132.dp else 180.dp

            Column(modifier = Modifier.fillMaxSize()) {
                // Top brand chrome + Skip button
                WelcomeTopBar(
                    palette = palette,
                    showSkip = pagerState.currentPage < WELCOME_PAGE_COUNT - 1,
                    skipLabel = strings.welcomeSkip,
                    onSkip = onFinish,
                )

                // Signature Kinetic Orbital Hook Hero Stage
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(heroSize)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (pagerState.currentPage == 0) {
                                logoReplayTick++
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    KineticOriginHeroStage(
                        page = pagerState.currentPage,
                        palette = palette,
                        heroAccent = heroAccentOverride,
                        settings = state.settings,
                        isLsposedActive = state.isLsposedActive,
                        grantedScopeCount = state.grantedScopes.size,
                        replayTick = logoReplayTick,
                        stageSize = heroSize,
                    )
                }

                // Swipeable 5-step content pager
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    beyondViewportPageCount = 1,
                ) { page ->
                    when (page) {
                        0 -> WelcomeHeroPage(
                            featureCount = state.features.size,
                            palette = palette,
                            compact = compactHeight,
                        )
                        1 -> WelcomeLanguagePage(
                            selectedLanguage = state.settings.language,
                            onSelectLanguage = actions.onChangeLanguage,
                            palette = palette,
                        )
                        2 -> WelcomeStylePage(
                            state = state,
                            actions = actions,
                            palette = palette,
                        )
                        3 -> WelcomeStatusCommunityPage(
                            state = state,
                            actions = actions,
                            palette = palette,
                        )
                        else -> WelcomeHighlightsPage(
                            palette = palette,
                            onOpenThemeStudio = onOpenThemeStudio,
                            onOpenFeature = onOpenFeature,
                        )
                    }
                }

                // Morphing capsule step indicators + Back / Next / Finish CTA
                WelcomeBottomBar(
                    currentPage = pagerState.currentPage,
                    pageCount = WELCOME_PAGE_COUNT,
                    palette = palette,
                    nextLabel = strings.welcomeNext,
                    finishLabel = strings.welcomeFinish,
                    onSelectPage = { target ->
                        scope.launch { pagerState.animateScrollToPage(target) }
                    },
                    onBack = {
                        if (pagerState.currentPage > 0) {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                        }
                    },
                    onNextOrFinish = {
                        if (pagerState.currentPage < WELCOME_PAGE_COUNT - 1) {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        } else {
                            onFinish()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun WelcomeTopBar(
    palette: WelcomePalette,
    showSkip: Boolean,
    skipLabel: String,
    onSkip: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Canvas(modifier = Modifier.size(18.dp)) {
                val stroke = size.minDimension * 0.16f
                val r = (size.minDimension - stroke) * 0.42f
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                drawArc(
                    color = palette.accent,
                    startAngle = 0f,
                    sweepAngle = 315f,
                    useCenter = false,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                drawLine(
                    color = palette.accent,
                    start = Offset(cx + r, cy),
                    end = Offset(cx + r * 0.42f, cy),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = palette.textPrimary.copy(alpha = 0.85f),
                    radius = r * 0.22f,
                    center = Offset(cx, cy),
                )
            }
            Text(
                text = "ORIGINHOOKS",
                color = palette.textPrimary.copy(alpha = 0.88f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp,
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(palette.accentSoft)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    color = palette.accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        AnimatedVisibility(
            visible = showSkip,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(180)),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(palette.cardBg.copy(alpha = 0.85f))
                    .border(1.dp, palette.borderColor, RoundedCornerShape(99.dp))
                    .clickable(onClick = onSkip)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    text = skipLabel,
                    color = palette.textSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun KineticOriginHeroStage(
    page: Int,
    palette: WelcomePalette,
    heroAccent: Color,
    settings: com.originhooks.app.model.AppUiSettings,
    isLsposedActive: Boolean,
    grantedScopeCount: Int,
    replayTick: Int,
    stageSize: Dp,
) {
    val infinite = rememberInfiniteTransition(label = "welcome_kinetic")
    val outerOrbitDeg by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(26000, easing = LinearEasing)),
        label = "outer_orbit",
    )
    val innerOrbitDeg by infinite.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(18000, easing = LinearEasing)),
        label = "inner_orbit",
    )
    val breathe by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(2400, easing = FastOutSlowInEasing),
            RepeatMode.Reverse,
        ),
        label = "breathe",
    )
    val radarWave by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing)),
        label = "radar_wave",
    )
    val globePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(6400, easing = LinearEasing)),
        label = "globe_phase",
    )
    val floatPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(3600, easing = LinearEasing)),
        label = "float_phase",
    )

    val logoReveal = remember { Animatable(0f) }
    LaunchedEffect(page, replayTick) {
        if (page == 0) {
            logoReveal.snapTo(0f)
            logoReveal.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessVeryLow,
                ),
            )
        }
    }

    val styleBias by animateFloatAsState(
        targetValue = if (settings.uiStyle == AppUiStyle.MATERIAL) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "style_bias",
    )

    Box(
        modifier = Modifier.size(stageSize),
        contentAlignment = Alignment.Center,
    ) {
        // Persistent orbital telemetry bezel (shared across all 5 steps)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val maxR = size.minDimension * 0.46f

            // Soft core halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        heroAccent.copy(alpha = (if (palette.isDark) 0.24f else 0.16f) + breathe * 0.06f),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = maxR * 1.05f,
                ),
                radius = maxR * 1.05f,
                center = Offset(cx, cy),
            )

            // Outer chronograph ticks
            val tickR1 = maxR * 0.94f
            val tickR2 = maxR * 1.0f
            for (i in 0 until 24) {
                val angleRad = Math.toRadians(i * 15.0 + outerOrbitDeg * 0.25)
                val major = i % 6 == 0
                val rStart = if (major) tickR1 - maxR * 0.04f else tickR1
                val alpha = if (major) 0.34f else 0.14f
                drawLine(
                    color = heroAccent.copy(alpha = alpha),
                    start = Offset(cx + cos(angleRad).toFloat() * rStart, cy + sin(angleRad).toFloat() * rStart),
                    end = Offset(cx + cos(angleRad).toFloat() * tickR2, cy + sin(angleRad).toFloat() * tickR2),
                    strokeWidth = if (major) 2.2f else 1.2f,
                    cap = StrokeCap.Round,
                )
            }

            // Rotating outer segmented orbital arcs
            val outerR = maxR * 0.86f
            rotate(outerOrbitDeg, pivot = Offset(cx, cy)) {
                val arcRectTopLeft = Offset(cx - outerR, cy - outerR)
                val arcSize = Size(outerR * 2f, outerR * 2f)
                drawArc(
                    color = heroAccent.copy(alpha = 0.42f),
                    startAngle = 12f,
                    sweepAngle = 72f,
                    useCenter = false,
                    topLeft = arcRectTopLeft,
                    size = arcSize,
                    style = Stroke(width = 2.6f, cap = StrokeCap.Round),
                )
                drawArc(
                    color = heroAccent.copy(alpha = 0.22f),
                    startAngle = 148f,
                    sweepAngle = 104f,
                    useCenter = false,
                    topLeft = arcRectTopLeft,
                    size = arcSize,
                    style = Stroke(width = 1.8f, cap = StrokeCap.Round),
                )
                drawCircle(
                    color = heroAccent,
                    radius = 4.2f,
                    center = Offset(
                        cx + cos(Math.toRadians(12.0)).toFloat() * outerR,
                        cy + sin(Math.toRadians(12.0)).toFloat() * outerR,
                    ),
                )
            }

            // Counter-rotating inner dashed orbit
            val innerR = maxR * 0.72f
            rotate(innerOrbitDeg, pivot = Offset(cx, cy)) {
                drawCircle(
                    color = palette.textSecondary.copy(alpha = if (palette.isDark) 0.22f else 0.16f),
                    radius = innerR,
                    center = Offset(cx, cy),
                    style = Stroke(
                        width = 1.4f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 12f), 0f),
                    ),
                )
                drawCircle(
                    color = palette.textPrimary.copy(alpha = 0.70f),
                    radius = 2.8f,
                    center = Offset(cx + innerR, cy),
                )
            }
        }

        // Morphing centerpiece per step
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                (fadeIn(tween(320)) + scaleIn(tween(360, easing = FastOutSlowInEasing), initialScale = 0.84f))
                    .togetherWith(fadeOut(tween(200)) + scaleOut(tween(220), targetScale = 0.90f))
            },
            label = "hero_centerpiece",
        ) { targetPage ->
            Canvas(modifier = Modifier.size(stageSize * 0.68f)) {
                when (targetPage) {
                    0 -> drawOriginLogoCenterpiece(
                        reveal = logoReveal.value.coerceIn(0f, 1.15f),
                        breathe = breathe,
                        palette = palette,
                        accent = heroAccent,
                    )
                    1 -> drawKineticGlobeCenterpiece(
                        phase = globePhase,
                        palette = palette,
                        accent = heroAccent,
                    )
                    2 -> drawDualShellPrismCenterpiece(
                        styleBias = styleBias,
                        themeMode = settings.themeMode,
                        useMonet = settings.useMonet,
                        breathe = breathe,
                        palette = palette,
                        accent = heroAccent,
                    )
                    3 -> drawHookRadarCenterpiece(
                        radarWave = radarWave,
                        isActive = isLsposedActive,
                        scopeCount = grantedScopeCount,
                        palette = palette,
                        statusColor = heroAccent,
                    )
                    else -> drawBentoConstellationCenterpiece(
                        floatPhase = floatPhase,
                        palette = palette,
                        accent = heroAccent,
                    )
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawOriginLogoCenterpiece(
    reveal: Float,
    breathe: Float,
    palette: WelcomePalette,
    accent: Color,
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val medallionR = size.minDimension * 0.44f
    val clampedReveal = reveal.coerceIn(0f, 1f)

    // Obsidian / frosted titanium medallion
    drawCircle(
        brush = Brush.linearGradient(
            colors = if (palette.isDark) {
                listOf(Color(0xFF0A0D14), Color(0xFF161C29), Color(0xFF232C3F))
            } else {
                listOf(Color(0xFF141925), Color(0xFF1F2738), Color(0xFF2B354C))
            },
            start = Offset(cx - medallionR, cy - medallionR),
            end = Offset(cx + medallionR, cy + medallionR),
        ),
        radius = medallionR,
        center = Offset(cx, cy),
    )
    drawCircle(
        brush = Brush.linearGradient(
            colors = listOf(Color.White.copy(alpha = 0.28f), accent.copy(alpha = 0.50f), Color.Transparent),
            start = Offset(cx - medallionR, cy - medallionR),
            end = Offset(cx + medallionR, cy + medallionR),
        ),
        radius = medallionR,
        center = Offset(cx, cy),
        style = Stroke(width = 2.4f),
    )

    // Exact OriginHooks Open Ring + Inward Hook Tip geometry
    val ringR = medallionR * 0.54f
    val strokeW = medallionR * 0.20f
    val sweep = 318f * clampedReveal
    drawArc(
        brush = Brush.linearGradient(
            colors = listOf(Color.White, Color(0xFFD6E0EE)),
            start = Offset(cx - ringR, cy - ringR),
            end = Offset(cx + ringR, cy + ringR),
        ),
        startAngle = 0f,
        sweepAngle = sweep,
        useCenter = false,
        topLeft = Offset(cx - ringR, cy - ringR),
        size = Size(ringR * 2f, ringR * 2f),
        style = Stroke(width = strokeW, cap = StrokeCap.Round),
    )

    // Inward Hook Arm (extends after ring draws halfway)
    val hookProgress = ((clampedReveal - 0.35f) / 0.65f).coerceIn(0f, 1f)
    if (hookProgress > 0.01f) {
        val hookStart = Offset(cx + ringR, cy)
        val hookEnd = Offset(cx + ringR - ringR * 0.54f * hookProgress, cy)
        drawLine(
            color = Color.White,
            start = hookStart,
            end = hookEnd,
            strokeWidth = strokeW,
            cap = StrokeCap.Round,
        )
    }

    // Center platinum-accent core node
    val coreScale = ((clampedReveal - 0.2f) / 0.8f).coerceIn(0f, 1f) * (1f + breathe * 0.08f)
    drawCircle(
        color = accent.copy(alpha = 0.85f),
        radius = medallionR * 0.16f * coreScale,
        center = Offset(cx, cy),
    )
    drawCircle(
        color = Color(0xFFEAF0FA),
        radius = medallionR * 0.09f * coreScale,
        center = Offset(cx, cy),
    )

    // Upper-right precision spark dot
    val sparkProgress = ((clampedReveal - 0.55f) / 0.45f).coerceIn(0f, 1f)
    if (sparkProgress > 0.01f) {
        val sparkCenter = Offset(cx + ringR * 0.84f, cy - ringR * 0.92f)
        drawCircle(
            color = accent.copy(alpha = 0.35f * sparkProgress),
            radius = medallionR * (0.14f + breathe * 0.05f),
            center = sparkCenter,
        )
        drawCircle(
            color = Color(0xFFE2E8F0).copy(alpha = sparkProgress),
            radius = medallionR * 0.085f * sparkProgress,
            center = sparkCenter,
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawKineticGlobeCenterpiece(
    phase: Float,
    palette: WelcomePalette,
    accent: Color,
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val r = size.minDimension * 0.38f

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(accent.copy(alpha = 0.20f), palette.cardBg.copy(alpha = 0.72f)),
            center = Offset(cx - r * 0.25f, cy - r * 0.25f),
            radius = r * 1.4f,
        ),
        radius = r,
        center = Offset(cx, cy),
    )
    drawCircle(
        color = accent.copy(alpha = 0.85f),
        radius = r,
        center = Offset(cx, cy),
        style = Stroke(width = 3.2f),
    )

    // Latitude lines
    for (lat in floatArrayOf(-0.46f, 0f, 0.46f)) {
        val y = cy + r * lat
        val halfW = r * kotlin.math.sqrt((1f - lat * lat).coerceAtLeast(0f))
        drawLine(
            color = accent.copy(alpha = if (lat == 0f) 0.55f else 0.32f),
            start = Offset(cx - halfW, y),
            end = Offset(cx + halfW, y),
            strokeWidth = if (lat == 0f) 2.2f else 1.5f,
        )
    }

    // Animated rotating meridians
    for (i in 0 until 3) {
        val angle = ((phase + i / 3f) % 1f) * PI.toFloat()
        val rx = abs(cos(angle)) * r
        if (rx > 2f) {
            drawOval(
                color = accent.copy(alpha = 0.28f + 0.52f * sin(angle)),
                topLeft = Offset(cx - rx, cy - r),
                size = Size(rx * 2f, r * 2f),
                style = Stroke(width = 2.0f),
            )
        }
    }

    // 3 orbiting language pearls
    for (i in 0 until 3) {
        val a = phase * 2f * PI.toFloat() + i * (2f * PI.toFloat() / 3f)
        val px = cx + cos(a) * (r * 1.18f)
        val py = cy + sin(a) * (r * 0.52f)
        drawCircle(color = accent, radius = 5f, center = Offset(px, py))
        drawCircle(color = Color.White, radius = 2.2f, center = Offset(px, py))
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDualShellPrismCenterpiece(
    styleBias: Float,
    themeMode: ThemeMode,
    useMonet: Boolean,
    breathe: Float,
    palette: WelcomePalette,
    accent: Color,
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val cardW = size.minDimension * 0.52f
    val cardH = size.minDimension * 0.62f

    // Back shell card & Front shell card swap positions smoothly on MIUIX <-> Material 3
    val offsetSpan = size.minDimension * 0.14f
    val backDx = lerpFloat(-offsetSpan, offsetSpan, styleBias)
    val frontDx = -backDx

    fun drawMiniShellCard(
        centerX: Float,
        centerY: Float,
        isFront: Boolean,
        isMaterialCard: Boolean,
    ) {
        val corner = if (isMaterialCard) cardW * 0.30f else cardW * 0.20f
        val tl = Offset(centerX - cardW * 0.5f, centerY - cardH * 0.5f)
        val fill = if (isFront) {
            if (palette.isDark) Color(0xFF1A2030) else Color.White
        } else {
            if (palette.isDark) Color(0xFF111520) else Color(0xFFE6ECF7)
        }
        drawRoundRect(
            color = fill.copy(alpha = if (isFront) 0.96f else 0.72f),
            topLeft = tl,
            size = Size(cardW, cardH),
            cornerRadius = CornerRadius(corner, corner),
        )
        drawRoundRect(
            color = if (isFront) accent.copy(alpha = 0.85f) else palette.borderColor,
            topLeft = tl,
            size = Size(cardW, cardH),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = if (isFront) 2.6f else 1.5f),
        )
        // Mini header pill + 2 UI rows inside the front card
        if (isFront) {
            drawRoundRect(
                color = accent.copy(alpha = 0.26f),
                topLeft = Offset(tl.x + cardW * 0.16f, tl.y + cardH * 0.18f),
                size = Size(cardW * 0.68f, cardH * 0.18f),
                cornerRadius = CornerRadius(10f, 10f),
            )
            drawRoundRect(
                color = accent,
                topLeft = Offset(tl.x + cardW * 0.22f, tl.y + cardH * 0.24f),
                size = Size(cardW * 0.28f, cardH * 0.06f),
                cornerRadius = CornerRadius(6f, 6f),
            )
            for (row in 0..1) {
                val ry = tl.y + cardH * (0.46f + row * 0.20f)
                drawRoundRect(
                    color = palette.textSecondary.copy(alpha = 0.24f),
                    topLeft = Offset(tl.x + cardW * 0.16f, ry),
                    size = Size(cardW * 0.44f, cardH * 0.08f),
                    cornerRadius = CornerRadius(6f, 6f),
                )
                drawCircle(
                    color = if (row == 0 && useMonet) accent else palette.textSecondary.copy(alpha = 0.45f),
                    radius = cardW * 0.075f,
                    center = Offset(tl.x + cardW * 0.76f, ry + cardH * 0.04f),
                )
            }
        }
    }

    // Draw inactive card behind, active card in front
    if (styleBias < 0.5f) {
        drawMiniShellCard(cx + backDx, cy - 4f, isFront = false, isMaterialCard = true)
        drawMiniShellCard(cx + frontDx, cy + 5f, isFront = true, isMaterialCard = false)
    } else {
        drawMiniShellCard(cx + backDx, cy - 4f, isFront = false, isMaterialCard = false)
        drawMiniShellCard(cx + frontDx, cy + 5f, isFront = true, isMaterialCard = true)
    }

    // Celestial badge (Light sun / Dark crescent / System split) at top-right
    val badgeCenter = Offset(cx + size.minDimension * 0.30f, cy - size.minDimension * 0.28f)
    val badgeR = size.minDimension * 0.11f * (1f + breathe * 0.05f)
    drawCircle(color = accent, radius = badgeR, center = badgeCenter)
    when (themeMode) {
        ThemeMode.LIGHT -> {
            drawCircle(color = Color.White, radius = badgeR * 0.52f, center = badgeCenter)
        }
        ThemeMode.DARK -> {
            drawCircle(color = Color(0xFF0E121C), radius = badgeR * 0.55f, center = Offset(badgeCenter.x + badgeR * 0.25f, badgeCenter.y - badgeR * 0.15f))
        }
        ThemeMode.SYSTEM -> {
            drawArc(
                color = Color.White,
                startAngle = -90f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(badgeCenter.x - badgeR * 0.65f, badgeCenter.y - badgeR * 0.65f),
                size = Size(badgeR * 1.3f, badgeR * 1.3f),
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHookRadarCenterpiece(
    radarWave: Float,
    isActive: Boolean,
    scopeCount: Int,
    palette: WelcomePalette,
    statusColor: Color,
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val maxR = size.minDimension * 0.45f

    // Two staggered expanding radar sonar waves
    for (i in 0 until 2) {
        val p = (radarWave + i * 0.5f) % 1f
        drawCircle(
            color = statusColor.copy(alpha = (1f - p) * 0.45f),
            radius = maxR * (0.35f + p * 0.65f),
            center = Offset(cx, cy),
            style = Stroke(width = 2.4f),
        )
    }

    // Precision hex/shield emblem
    val shieldR = maxR * 0.62f
    val path = Path().apply {
        moveTo(cx, cy - shieldR)
        lineTo(cx + shieldR * 0.86f, cy - shieldR * 0.48f)
        lineTo(cx + shieldR * 0.86f, cy + shieldR * 0.22f)
        cubicTo(
            cx + shieldR * 0.86f,
            cy + shieldR * 0.72f,
            cx + shieldR * 0.34f,
            cy + shieldR * 0.94f,
            cx,
            cy + shieldR * 1.04f,
        )
        cubicTo(
            cx - shieldR * 0.34f,
            cy + shieldR * 0.94f,
            cx - shieldR * 0.86f,
            cy + shieldR * 0.72f,
            cx - shieldR * 0.86f,
            cy + shieldR * 0.22f,
        )
        lineTo(cx - shieldR * 0.86f, cy - shieldR * 0.48f)
        close()
    }
    drawPath(
        path = path,
        brush = Brush.verticalGradient(
            colors = listOf(statusColor.copy(alpha = 0.26f), statusColor.copy(alpha = 0.08f)),
            startY = cy - shieldR,
            endY = cy + shieldR,
        ),
    )
    drawPath(
        path = path,
        color = statusColor,
        style = Stroke(width = 3.2f, join = StrokeJoin.Round),
    )

    // Checkmark (active) or pulse exclamation (inactive)
    if (isActive) {
        val checkPath = Path().apply {
            moveTo(cx - shieldR * 0.34f, cy + shieldR * 0.02f)
            lineTo(cx - shieldR * 0.08f, cy + shieldR * 0.28f)
            lineTo(cx + shieldR * 0.38f, cy - shieldR * 0.24f)
        }
        drawPath(
            path = checkPath,
            color = statusColor,
            style = Stroke(width = 4.8f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    } else {
        drawLine(
            color = statusColor,
            start = Offset(cx, cy - shieldR * 0.32f),
            end = Offset(cx, cy + shieldR * 0.14f),
            strokeWidth = 4.8f,
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = statusColor,
            radius = 3.8f,
            center = Offset(cx, cy + shieldR * 0.34f),
        )
    }

    // Scope satellite nodes along perimeter
    val nodeCount = scopeCount.coerceIn(if (isActive) 3 else 0, 8)
    for (i in 0 until nodeCount) {
        val angle = radarWave * 2f * PI.toFloat() * 0.5f + i * (2f * PI.toFloat() / nodeCount)
        drawCircle(
            color = statusColor.copy(alpha = 0.85f),
            radius = 3.4f,
            center = Offset(cx + cos(angle) * maxR * 0.92f, cy + sin(angle) * maxR * 0.92f),
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBentoConstellationCenterpiece(
    floatPhase: Float,
    palette: WelcomePalette,
    accent: Color,
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val s = size.minDimension

    // Floating Island pill at top
    val islandBob = sin(floatPhase) * 3.5f
    val islandW = s * 0.56f
    val islandH = s * 0.15f
    val islandTl = Offset(cx - islandW * 0.5f, cy - s * 0.32f + islandBob)
    drawRoundRect(
        color = Color(0xFF0E1118),
        topLeft = islandTl,
        size = Size(islandW, islandH),
        cornerRadius = CornerRadius(islandH * 0.5f, islandH * 0.5f),
    )
    drawRoundRect(
        color = accent.copy(alpha = 0.82f),
        topLeft = islandTl,
        size = Size(islandW, islandH),
        cornerRadius = CornerRadius(islandH * 0.5f, islandH * 0.5f),
        style = Stroke(width = 2.2f),
    )
    drawCircle(
        color = accent,
        radius = islandH * 0.24f,
        center = Offset(islandTl.x + islandH * 0.55f, islandTl.y + islandH * 0.5f),
    )
    drawRoundRect(
        color = Color.White.copy(alpha = 0.72f),
        topLeft = Offset(islandTl.x + islandH * 1.0f, islandTl.y + islandH * 0.38f),
        size = Size(islandW * 0.48f, islandH * 0.24f),
        cornerRadius = CornerRadius(6f, 6f),
    )

    // 3 floating modular bento cards below
    val tileColors = listOf(Color(0xFFEC4899), accent, Color(0xFF06B6D4))
    val tileW = s * 0.26f
    val tileH = s * 0.30f
    val spacing = s * 0.30f
    for (i in 0 until 3) {
        val bob = sin(floatPhase + i * 1.15f) * 5f
        val tx = cx + (i - 1) * spacing - tileW * 0.5f
        val ty = cy - s * 0.04f + (if (i == 1) -s * 0.04f else s * 0.03f) + bob
        val tint = tileColors[i]
        drawRoundRect(
            color = if (palette.isDark) Color(0xFF171C2A) else Color.White,
            topLeft = Offset(tx, ty),
            size = Size(tileW, tileH),
            cornerRadius = CornerRadius(14f, 14f),
        )
        drawRoundRect(
            color = tint.copy(alpha = 0.75f),
            topLeft = Offset(tx, ty),
            size = Size(tileW, tileH),
            cornerRadius = CornerRadius(14f, 14f),
            style = Stroke(width = 2.0f),
        )
        drawCircle(
            color = tint.copy(alpha = 0.24f),
            radius = tileW * 0.24f,
            center = Offset(tx + tileW * 0.5f, ty + tileH * 0.42f),
        )
        drawCircle(
            color = tint,
            radius = tileW * 0.11f,
            center = Offset(tx + tileW * 0.5f, ty + tileH * 0.42f),
        )
        drawRoundRect(
            color = palette.textSecondary.copy(alpha = 0.35f),
            topLeft = Offset(tx + tileW * 0.24f, ty + tileH * 0.72f),
            size = Size(tileW * 0.52f, 4f),
            cornerRadius = CornerRadius(3f, 3f),
        )
    }
}

private fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

@Composable
private fun WelcomeHeroPage(
    featureCount: Int,
    palette: WelcomePalette,
    compact: Boolean,
) {
    val strings = LocalAppStrings.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (compact) Arrangement.Top else Arrangement.Center,
    ) {
        Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
        Text(
            text = strings.appName,
            color = palette.textPrimary,
            fontSize = 32.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.5).sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = strings.welcomeHeroTagline,
            color = palette.textSecondary,
            fontSize = 15.5.sp,
            lineHeight = 22.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))

        // Capability badge pill
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(99.dp))
                .background(palette.accentSoft)
                .border(1.dp, palette.accent.copy(alpha = 0.32f), RoundedCornerShape(99.dp))
                .padding(horizontal = 16.dp, vertical = 7.dp),
        ) {
            Text(
                text = strings.welcomeHeroBadgeFmt.format(featureCount),
                color = palette.accent,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Spacer(Modifier.height(22.dp))

        // 3-column signature telemetry strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(palette.cardRadius))
                .background(palette.cardBg)
                .border(1.dp, palette.borderColor, RoundedCornerShape(palette.cardRadius))
                .padding(vertical = 14.dp, horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WelcomeStatCell(
                value = "$featureCount+",
                label = strings.tabFeatures,
                palette = palette,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(28.dp)
                    .background(palette.borderColor),
            )
            WelcomeStatCell(
                value = "OS 5–7",
                label = "OriginOS",
                palette = palette,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(28.dp)
                    .background(palette.borderColor),
            )
            WelcomeStatCell(
                value = "2 UI",
                label = "MIUIX · M3",
                palette = palette,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = strings.welcomeHeroFootNote,
            color = palette.textSecondary.copy(alpha = 0.78f),
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun WelcomeStatCell(
    value: String,
    label: String,
    palette: WelcomePalette,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            color = palette.textPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = palette.textSecondary,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun WelcomeLanguagePage(
    selectedLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    palette: WelcomePalette,
) {
    val strings = LocalAppStrings.current
    val explicitLanguages = remember {
        listOf(
            Triple(AppLanguage.VI, "Tiếng Việt", "VI"),
            Triple(AppLanguage.EN, "English", "EN"),
            Triple(AppLanguage.ZH, "简体中文", "ZH"),
            Triple(AppLanguage.ZH_TW, "繁體中文", "TW"),
            Triple(AppLanguage.RU, "Русский", "RU"),
            Triple(AppLanguage.UK, "Українська", "UK"),
            Triple(AppLanguage.ID, "Indonesia", "ID"),
            Triple(AppLanguage.TH, "ภาษาไทย", "TH"),
            Triple(AppLanguage.ES, "Español", "ES"),
            Triple(AppLanguage.PT, "Português", "PT"),
            Triple(AppLanguage.JA, "日本語", "JA"),
            Triple(AppLanguage.KO, "한국어", "KO"),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WelcomePageHeader(
            title = strings.welcomeLangTitle,
            subtitle = strings.welcomeLangSubtitle,
            palette = palette,
        )
        Spacer(Modifier.height(14.dp))

        // Full-width Auto/System option
        val systemSelected = selectedLanguage == AppLanguage.SYSTEM
        WelcomeLanguageTile(
            label = strings.languageSystem,
            code = "AUTO",
            selected = systemSelected,
            palette = palette,
            onClick = { onSelectLanguage(AppLanguage.SYSTEM) },
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(8.dp))

        // 2-column grid for all 12 explicit languages
        explicitLanguages.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pair.forEach { (lang, nativeName, code) ->
                    WelcomeLanguageTile(
                        label = nativeName,
                        code = code,
                        selected = selectedLanguage == lang,
                        palette = palette,
                        onClick = { onSelectLanguage(lang) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun WelcomeLanguageTile(
    label: String,
    code: String,
    selected: Boolean,
    palette: WelcomePalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) palette.accentSoft else palette.cardBg,
        animationSpec = tween(180),
        label = "lang_bg",
    )
    val border by animateColorAsState(
        targetValue = if (selected) palette.accent else palette.borderColor,
        animationSpec = tween(180),
        label = "lang_border",
    )
    val shape = RoundedCornerShape(15.dp)

    Row(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(if (selected) 1.5.dp else 1.dp, border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            color = if (selected) palette.accent else palette.textPrimary,
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        if (selected) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(palette.accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = AppIcons.Check,
                    contentDescription = null,
                    tint = palette.onAccent,
                    modifier = Modifier.size(12.dp),
                )
            }
        } else {
            Text(
                text = code,
                color = palette.textSecondary.copy(alpha = 0.65f),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun WelcomeStylePage(
    state: OriginHooksUiState,
    actions: OriginHooksActions,
    palette: WelcomePalette,
) {
    val strings = LocalAppStrings.current
    val settings = state.settings
    val cardShape = RoundedCornerShape(palette.cardRadius)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WelcomePageHeader(
            title = strings.welcomeStyleTitle,
            subtitle = strings.welcomeStyleSubtitle,
            palette = palette,
        )
        Spacer(Modifier.height(14.dp))

        // Card 1: UI Style (MIUIX vs Material 3) + Theme Mode (System / Light / Dark)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(palette.cardBg)
                .border(1.dp, palette.borderColor, cardShape)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = strings.uiStyleTitle,
                    color = palette.textPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                WelcomeSegmentedStrip(
                    options = listOf(strings.uiStyleMiuix, strings.uiStyleMaterial),
                    selectedIndex = if (settings.uiStyle == AppUiStyle.MATERIAL) 1 else 0,
                    palette = palette,
                    onSelect = { idx ->
                        val next = if (idx == 1) AppUiStyle.MATERIAL else AppUiStyle.MIUIX
                        actions.onUpdateUiSettings(settings.copy(uiStyle = next))
                    },
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = strings.themeModeTitle,
                    color = palette.textPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                WelcomeSegmentedStrip(
                    options = listOf(strings.themeSystem, strings.themeLight, strings.themeDark),
                    selectedIndex = when (settings.themeMode) {
                        ThemeMode.SYSTEM -> 0
                        ThemeMode.LIGHT -> 1
                        ThemeMode.DARK -> 2
                    },
                    palette = palette,
                    onSelect = { idx ->
                        val mode = when (idx) {
                            1 -> ThemeMode.LIGHT
                            2 -> ThemeMode.DARK
                            else -> ThemeMode.SYSTEM
                        }
                        actions.onChangeThemeMode(mode)
                    },
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Card 2: Monet Dynamic Colors & AMOLED Pure Black
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(palette.cardBg)
                .border(1.dp, palette.borderColor, cardShape)
                .padding(horizontal = 14.dp, vertical = 6.dp),
        ) {
            WelcomeSwitchRow(
                title = strings.monetTitle,
                subtitle = strings.monetDesc,
                checked = settings.useMonet,
                palette = palette,
                onCheckedChange = actions.onChangeUseMonet,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.borderColor),
            )
            WelcomeSwitchRow(
                title = strings.welcomePureBlackTitle,
                subtitle = strings.welcomePureBlackDesc,
                checked = settings.pureBlack,
                palette = palette,
                onCheckedChange = { checked ->
                    actions.onUpdateUiSettings(settings.copy(pureBlack = checked))
                },
            )
        }

        Spacer(Modifier.height(10.dp))

        // Subtle Theme Studio hint chip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.accentSoft)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = AppIcons.Palette,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = strings.welcomeThemeStudioHint,
                color = palette.textPrimary.copy(alpha = 0.86f),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun WelcomeSegmentedStrip(
    options: List<String>,
    selectedIndex: Int,
    palette: WelcomePalette,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(palette.cardElevated)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val bg by animateColorAsState(
                targetValue = if (selected) palette.accent else Color.Transparent,
                animationSpec = tween(200),
                label = "seg_bg_$idx",
            )
            val fg by animateColorAsState(
                targetValue = if (selected) palette.onAccent else palette.textSecondary,
                animationSpec = tween(200),
                label = "seg_fg_$idx",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bg)
                    .clickable { onSelect(idx) }
                    .padding(vertical = 9.dp, horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = fg,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun WelcomeSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    palette: WelcomePalette,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = palette.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = palette.textSecondary,
                fontSize = 11.5.sp,
                lineHeight = 15.5.sp,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = palette.textSecondary,
                uncheckedTrackColor = palette.cardElevated,
                uncheckedBorderColor = palette.borderColor,
            ),
        )
    }
}

@Composable
private fun WelcomeStatusCommunityPage(
    state: OriginHooksUiState,
    actions: OriginHooksActions,
    palette: WelcomePalette,
) {
    val strings = LocalAppStrings.current
    val cardShape = RoundedCornerShape(palette.cardRadius)
    val statusColor = if (state.isLsposedActive) Color(0xFF22C55E) else Color(0xFFF59E0B)
    val originOsName = remember { readOriginOsDisplayId() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WelcomePageHeader(
            title = strings.welcomeStatusTitle,
            subtitle = strings.welcomeStatusSubtitle,
            palette = palette,
        )
        Spacer(Modifier.height(14.dp))

        // Live LSPosed & OS telemetry card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(statusColor.copy(alpha = if (palette.isDark) 0.13f else 0.10f))
                .border(1.dp, statusColor.copy(alpha = 0.34f), cardShape)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(statusColor.copy(alpha = 0.20f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (state.isLsposedActive) AppIcons.CheckCircle else AppIcons.Warning,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (state.isLsposedActive) {
                            strings.welcomeStatusActive
                        } else {
                            strings.welcomeStatusInactive
                        },
                        color = palette.textPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (state.isLsposedActive) {
                            strings.welcomeStatusActiveDescFmt.format(
                                state.frameworkBanner.ifBlank { "LSPosed" },
                                state.grantedScopes.size,
                            )
                        } else {
                            strings.welcomeStatusInactiveDesc
                        },
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.5.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(palette.cardBg.copy(alpha = 0.72f))
                        .clickable(onClick = actions.onRefresh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AppIcons.Refresh,
                        contentDescription = null,
                        tint = palette.textSecondary,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WelcomeMetaChip(text = originOsName, palette = palette)
                WelcomeMetaChip(
                    text = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                    palette = palette,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Open-source & Telegram cards
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(palette.cardBg)
                .border(1.dp, palette.borderColor, cardShape),
        ) {
            WelcomeActionRow(
                icon = AppIcons.Sparkles,
                iconTint = Color(0xFFF59E0B),
                title = strings.welcomeGithubTitle,
                subtitle = strings.welcomeGithubDesc,
                palette = palette,
                onClick = { actions.onOpenUrl(UpdateChecker.REPO_URL) },
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(1.dp)
                    .background(palette.borderColor),
            )
            WelcomeActionRow(
                icon = AppIcons.Globe,
                iconTint = Color(0xFF38BDF8),
                title = strings.welcomeTelegramTitle,
                subtitle = strings.welcomeTelegramDesc,
                palette = palette,
                onClick = { actions.onOpenUrl(TELEGRAM_URL) },
            )
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun WelcomeMetaChip(
    text: String,
    palette: WelcomePalette,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(palette.cardBg.copy(alpha = 0.78f))
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            color = palette.textPrimary.copy(alpha = 0.85f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun WelcomeHighlightsPage(
    palette: WelcomePalette,
    onOpenThemeStudio: () -> Unit,
    onOpenFeature: (String) -> Unit,
) {
    val strings = LocalAppStrings.current
    val cardShape = RoundedCornerShape(palette.cardRadius)

    val items = listOf(
        WelcomeHighlightItem(
            title = strings.themeStudioTitle,
            description = strings.welcomeExploreThemeStudioDesc,
            icon = AppIcons.Palette,
            tint = Color(0xFFEC4899),
            onClick = onOpenThemeStudio,
        ),
        WelcomeHighlightItem(
            title = strings.featIslandAllAppsTitle,
            description = strings.welcomeExploreIslandDesc,
            icon = AppIcons.OriginRing,
            tint = Color(0xFF3B82F6),
            onClick = { onOpenFeature(FeatureRegistry.FEATURE_ISLAND_ALL_APPS) },
        ),
        WelcomeHighlightItem(
            title = strings.featFreestyleCcTitle,
            description = strings.welcomeExploreFreestyleDesc,
            icon = AppIcons.Layers,
            tint = Color(0xFF8B5CF6),
            onClick = { onOpenFeature(FeatureRegistry.FEATURE_FREESTYLE_CONTROL_CENTER) },
        ),
        WelcomeHighlightItem(
            title = strings.featRogHudTitle,
            description = strings.welcomeExploreRogHudDesc,
            icon = AppIcons.Gamepad,
            tint = Color(0xFFF59E0B),
            onClick = { onOpenFeature(FeatureRegistry.FEATURE_ROG_REALTIME_HUD) },
        ),
        WelcomeHighlightItem(
            title = strings.featLockscreenLiquidTitle,
            description = strings.welcomeExploreLiquidDesc,
            icon = AppIcons.Sparkles,
            tint = Color(0xFF06B6D4),
            onClick = { onOpenFeature(FeatureRegistry.FEATURE_LOCKSCREEN_LIQUID_THEME) },
        ),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WelcomePageHeader(
            title = strings.welcomeExploreTitle,
            subtitle = strings.welcomeExploreSubtitle,
            palette = palette,
        )
        Spacer(Modifier.height(12.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(palette.cardBg)
                .border(1.dp, palette.borderColor, cardShape),
        ) {
            items.forEachIndexed { idx, item ->
                if (idx > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .height(1.dp)
                            .background(palette.borderColor),
                    )
                }
                WelcomeActionRow(
                    icon = item.icon,
                    iconTint = item.tint,
                    title = item.title,
                    subtitle = item.description,
                    palette = palette,
                    onClick = item.onClick,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun WelcomeActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    palette: WelcomePalette,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(iconTint.copy(alpha = if (palette.isDark) 0.18f else 0.13f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = palette.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = palette.textSecondary,
                fontSize = 11.5.sp,
                lineHeight = 15.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = AppIcons.ChevronRight,
            contentDescription = null,
            tint = palette.textSecondary.copy(alpha = 0.65f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun WelcomePageHeader(
    title: String,
    subtitle: String,
    palette: WelcomePalette,
) {
    Text(
        text = title,
        color = palette.textPrimary,
        fontSize = 23.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(5.dp))
    Text(
        text = subtitle,
        color = palette.textSecondary,
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 8.dp),
    )
}

@Composable
private fun WelcomeBottomBar(
    currentPage: Int,
    pageCount: Int,
    palette: WelcomePalette,
    nextLabel: String,
    finishLabel: String,
    onSelectPage: (Int) -> Unit,
    onBack: () -> Unit,
    onNextOrFinish: () -> Unit,
) {
    val isLast = currentPage >= pageCount - 1

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Morphing capsule step indicator
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (idx in 0 until pageCount) {
                val active = idx == currentPage
                val completed = idx < currentPage
                val dotWidth by animateDpAsState(
                    targetValue = if (active) 24.dp else 7.dp,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                    label = "step_dot_w_$idx",
                )
                val dotColor by animateColorAsState(
                    targetValue = when {
                        active -> palette.accent
                        completed -> palette.accent.copy(alpha = 0.45f)
                        else -> palette.textSecondary.copy(alpha = 0.28f)
                    },
                    animationSpec = tween(220),
                    label = "step_dot_c_$idx",
                )
                Box(
                    modifier = Modifier
                        .height(7.dp)
                        .width(dotWidth)
                        .clip(RoundedCornerShape(99.dp))
                        .background(dotColor)
                        .clickable { onSelectPage(idx) },
                )
            }
        }

        // Back circle + Pill CTA button
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AnimatedVisibility(
                visible = currentPage > 0,
                enter = fadeIn(tween(200)) + scaleIn(tween(220), initialScale = 0.8f),
                exit = fadeOut(tween(160)) + scaleOut(tween(180), targetScale = 0.8f),
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(palette.cardBg)
                        .border(1.dp, palette.borderColor, CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AppIcons.Back,
                        contentDescription = null,
                        tint = palette.textPrimary,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .height(46.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(palette.accent)
                    .clickable(onClick = onNextOrFinish)
                    .padding(horizontal = if (isLast) 22.dp else 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = isLast,
                    transitionSpec = { fadeIn(tween(180)).togetherWith(fadeOut(tween(140))) },
                    label = "cta_label",
                ) { last ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = if (last) finishLabel else nextLabel,
                            color = palette.onAccent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        if (!last) {
                            Icon(
                                imageVector = AppIcons.ChevronRight,
                                contentDescription = null,
                                tint = palette.onAccent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("PrivateApi")
private fun readOriginOsDisplayId(): String {
    fun getProp(key: String): String = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val method = cls.getMethod("get", String::class.java, String::class.java)
        (method.invoke(null, key, "") as? String)?.trim().orEmpty()
    }.getOrDefault("")

    return getProp("ro.vivo.os.build.display.id")
        .ifBlank {
            listOf(getProp("ro.vivo.os.name"), getProp("ro.vivo.os.version"))
                .filter { it.isNotBlank() }
                .joinToString(" ")
        }
        .ifBlank { "OriginOS" }
}
