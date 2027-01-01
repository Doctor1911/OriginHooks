package com.originhooks.app.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.RadialGradient
import android.graphics.RectF as AndroidRectF
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.originhooks.app.R
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.HeroMascotStyle
import com.originhooks.app.ui.AppStrings
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

const val COMPANION_HUNGER_THRESHOLD_MS = 90_000L
const val COMPANION_ALREADY_FULL_WINDOW_MS = 45_000L
private const val FIRST_RUN_HUNGER_DELAY_MS = 40_000L
private const val HUNGRY_REMINDER_INTERVAL_MS = 34_000L
private const val MINIGAME_MINOR_COOLDOWN_MS = 5_500L

private enum class EllenReaction {
    NONE,
    ANGRY_TAIL,
    EXCITED,
    HAPPY_HEADPAT,
    FED_BLISS,
}

private class EllenSpritePack(
    val idle: ImageBitmap?,
    val angry: ImageBitmap?,
    val excited: ImageBitmap?,
    val happy: ImageBitmap?,
    val sleepy: ImageBitmap?,
) {
    fun spriteFor(mood: CompanionMood, reaction: EllenReaction, isHungry: Boolean): ImageBitmap? = when (reaction) {
        EllenReaction.ANGRY_TAIL -> angry ?: idle
        EllenReaction.EXCITED -> excited ?: idle
        EllenReaction.HAPPY_HEADPAT,
        EllenReaction.FED_BLISS,
        -> happy ?: idle
        EllenReaction.NONE -> when {
            isHungry -> sleepy ?: idle
            mood == CompanionMood.OVERHEAT -> angry ?: idle
            mood == CompanionMood.LOW_BATTERY || mood == CompanionMood.INACTIVE -> sleepy ?: idle
            mood == CompanionMood.MUSIC || mood == CompanionMood.BYPASS -> happy ?: idle
            mood == CompanionMood.FAST_CHARGING -> excited ?: idle
            else -> idle
        }
    }
}

private fun decodeDrawableUnscaled(context: Context, resId: Int): Bitmap? = runCatching {
    val opts = BitmapFactory.Options().apply { inScaled = false }
    BitmapFactory.decodeResource(context.resources, resId, opts)
}.getOrNull()

fun loadEllenCompanionBitmap(context: Context): Bitmap? =
    decodeDrawableUnscaled(context, R.drawable.pet_ellen_chibi)

@Composable
private fun rememberEllenSpritePack(): EllenSpritePack {
    val context = LocalContext.current
    return remember(context) {
        EllenSpritePack(
            idle = decodeDrawableUnscaled(context, R.drawable.pet_ellen_chibi)?.asImageBitmap(),
            angry = decodeDrawableUnscaled(context, R.drawable.pet_ellen_angry)?.asImageBitmap(),
            excited = decodeDrawableUnscaled(context, R.drawable.pet_ellen_excited)?.asImageBitmap(),
            happy = decodeDrawableUnscaled(context, R.drawable.pet_ellen_happy)?.asImageBitmap(),
            sleepy = decodeDrawableUnscaled(context, R.drawable.pet_ellen_sleepy)?.asImageBitmap(),
        )
    }
}

private fun resolveMoodAccent(mood: CompanionMood): Color = when (mood) {
    CompanionMood.INACTIVE -> Color(0xFFF59E0B)
    CompanionMood.OVERHEAT -> Color(0xFFFF4D6D)
    CompanionMood.BYPASS -> Color(0xFF06D6A0)
    CompanionMood.FAST_CHARGING -> Color(0xFFFBBF24)
    CompanionMood.CHARGING -> Color(0xFF38BDF8)
    CompanionMood.MUSIC -> Color(0xFFA78BFA)
    CompanionMood.LOW_BATTERY -> Color(0xFFFB923C)
    CompanionMood.HAPPY -> Color(0xFFF46A8E)
}

/**
 * Preview Ellen Joe Companion mascot used inside Theme Studio's mini Hero Card.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun HeroCompanionMascot(
    style: HeroMascotStyle,
    mood: CompanionMood,
    isDark: Boolean,
    hasHeroMedia: Boolean,
    statusBubbleText: String = "",
    size: Dp = 84.dp,
    interactive: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val infinite = rememberInfiniteTransition(label = "ellen_preview")
    val bobDuration = if (mood == CompanionMood.MUSIC) 560 else 1900
    val bobPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(bobDuration, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "preview_bob",
    )
    val ellenSprites = rememberEllenSpritePack()
    val accent = resolveMoodAccent(mood)

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val bobY = (bobPhase - 0.5f) * 2f * (this.size.height * 0.032f)
            translate(top = bobY) {
                drawEllenCompanion(
                    sprite = ellenSprites.spriteFor(mood, EllenReaction.NONE, isHungry = false),
                    accent = accent,
                    mood = mood,
                    reaction = EllenReaction.NONE,
                    isHungry = false,
                    bobPhase = bobPhase,
                    rumblePhase = 0f,
                    angryShakeDeg = 0f,
                    heartProgress = 0f,
                )
            }
        }
    }
}

/**
 * Always-on full-screen floating overlay hosting the draggable, fling-bouncing Ellen Joe companion.
 * Appears across every screen (Welcome Onboarding, Main Shell, Settings, Theme Studio, Mini-Games).
 * Supports configurable size (`sizePct` 60..160%), configurable fling sensitivity (`50..200%`),
 * periodic hunger + custom hungry visuals & cryptic snack hints, secret feeding celebration,
 * shark-tail touch easter egg, headpat heart bursts, and live feature / mini-game commentary.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun FloatingCompanionPetOverlay(
    style: HeroMascotStyle,
    sizePct: Int = 100,
    flingSensitivityPct: Int = 100,
    isWelcomeOnboarding: Boolean = false,
    isLsposedActive: Boolean,
    isAutoBypassEnabled: Boolean,
    enabledCount: Int,
    isDark: Boolean,
    hasGlobalBg: Boolean,
    isVietnamese: Boolean,
    strings: AppStrings,
    initialPosX: Float,
    initialPosY: Float,
    onSavePosition: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val telemetry = rememberLiveDeviceTelemetry(isAutoBypassEnabled = isAutoBypassEnabled)
    val mood = remember(isLsposedActive, telemetry) {
        resolveCompanionMood(isLsposedActive, telemetry)
    }
    val accent = resolveMoodAccent(mood)
    val ellenSprites = rememberEllenSpritePack()

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val infinite = rememberInfiniteTransition(label = "floating_ellen")
    val bobDuration = if (mood == CompanionMood.MUSIC) 560 else 1900
    val bobPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(bobDuration, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "floating_bob",
    )
    val rumblePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1_150, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "hungry_rumble",
    )

    val bounceAnim = remember { Animatable(1f) }
    val angryShakeAnim = remember { Animatable(0f) }
    val heartProgressAnim = remember { Animatable(0f) }
    var ellenReaction by remember { mutableStateOf(EllenReaction.NONE) }
    var reactionToken by remember { mutableIntStateOf(0) }
    var reactionDurationMs by remember { mutableLongStateOf(3_200L) }

    // Persistent hunger state
    val sessionOpenedElapsedMs = remember { SystemClock.elapsedRealtime() }
    var lastFedWallMs by remember(context) {
        mutableLongStateOf(HookPreferences.getCompanionLastFedMs(context))
    }
    var isHungry by remember {
        mutableStateOf(
            lastFedWallMs > 0L && (System.currentTimeMillis() - lastFedWallMs) >= COMPANION_HUNGER_THRESHOLD_MS,
        )
    }
    var lastHungrySpeechMs by remember { mutableLongStateOf(0L) }
    var hungryPromptCount by remember { mutableIntStateOf(0) }

    var normX by remember { mutableFloatStateOf(initialPosX.coerceIn(0f, 1f)) }
    var normY by remember { mutableFloatStateOf(initialPosY.coerceIn(0f, 1f)) }
    var isDragging by remember { mutableStateOf(false) }
    var isFlinging by remember { mutableStateOf(false) }
    var flingJob by remember { mutableStateOf<Job?>(null) }
    var targetDragTilt by remember { mutableFloatStateOf(0f) }

    val dragTilt by animateFloatAsState(
        targetValue = targetDragTilt,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "floating_pet_tilt",
    )
    val dragScale by animateFloatAsState(
        targetValue = if (isDragging) 1.10f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "floating_pet_drag_scale",
    )

    var bubbleText by remember { mutableStateOf("") }
    var showBubble by remember { mutableStateOf(false) }
    var speechToken by remember { mutableIntStateOf(0) }
    var speechDurationMs by remember { mutableLongStateOf(3_600L) }
    var tapCount by remember { mutableIntStateOf(0) }
    var lastDropQuoteMs by remember { mutableLongStateOf(0L) }
    var lastMinorGameSpeechMs by remember { mutableLongStateOf(0L) }
    var stoppedAtMs by remember { mutableLongStateOf(0L) }

    val latestIsVi by rememberUpdatedState(isVietnamese)
    val latestIsWelcome by rememberUpdatedState(isWelcomeOnboarding)
    val latestIsLsposed by rememberUpdatedState(isLsposedActive)
    val latestMood by rememberUpdatedState(mood)
    val latestTelemetry by rememberUpdatedState(telemetry)
    val latestEnabledCount by rememberUpdatedState(enabledCount)
    val latestStrings by rememberUpdatedState(strings)
    val latestFlingSensitivityPct by rememberUpdatedState(flingSensitivityPct)
    val latestOnSavePosition by rememberUpdatedState(onSavePosition)

    fun triggerBounce(strong: Boolean = false) {
        scope.launch {
            bounceAnim.snapTo(if (strong) 0.78f else 0.86f)
            bounceAnim.animateTo(
                targetValue = if (strong) 1.16f else 1.10f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            )
            bounceAnim.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessLow,
                ),
            )
        }
    }

    fun triggerReaction(reaction: EllenReaction, durationMs: Long = 3_400L) {
        ellenReaction = reaction
        reactionDurationMs = durationMs
        reactionToken++
        when (reaction) {
            EllenReaction.ANGRY_TAIL -> {
                scope.launch {
                    val shakes = listOf(-8f, 8f, -6.5f, 6.5f, -4f, 4f, 0f)
                    for (deg in shakes) {
                        angryShakeAnim.animateTo(deg, animationSpec = tween(48))
                    }
                }
            }
            EllenReaction.HAPPY_HEADPAT,
            EllenReaction.FED_BLISS,
            -> {
                scope.launch {
                    heartProgressAnim.snapTo(0.02f)
                    heartProgressAnim.animateTo(
                        1f,
                        animationSpec = tween(
                            if (reaction == EllenReaction.FED_BLISS) 1_900 else 1_550,
                            easing = FastOutSlowInEasing,
                        ),
                    )
                    heartProgressAnim.snapTo(0f)
                }
            }
            else -> Unit
        }
    }

    fun showSpeech(message: String, durationMs: Long = 3_600L) {
        if (message.isBlank()) return
        bubbleText = message
        speechDurationMs = durationMs
        showBubble = true
        speechToken++
    }

    LaunchedEffect(reactionToken) {
        if (reactionToken > 0) {
            delay(reactionDurationMs)
            ellenReaction = EllenReaction.NONE
        }
    }

    LaunchedEffect(speechToken) {
        if (speechToken > 0) {
            delay(speechDurationMs)
            showBubble = false
        }
    }

    // Initial welcome greeting shortly after app opens (skipped if Welcome Onboarding drives greeting)
    LaunchedEffect(Unit) {
        delay(550L)
        if (!latestIsWelcome && speechToken == 0 && !isDragging && !isFlinging) {
            triggerBounce(strong = false)
            triggerReaction(EllenReaction.HAPPY_HEADPAT, durationMs = 3_400L)
            val greeting = CompanionDialogue.welcomeLine(
                isVi = latestIsVi,
                isLsposedActive = latestIsLsposed,
                telemetry = latestTelemetry,
                isReturning = false,
            )
            showSpeech(greeting, durationMs = 4_200L)
        }
    }

    // Periodic hunger evaluator & occasional snack prompt (never nags during Welcome Onboarding)
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000L)
            val nowWall = System.currentTimeMillis()
            val nowElapsed = SystemClock.elapsedRealtime()
            val shouldBeHungry = if (lastFedWallMs <= 0L) {
                (nowElapsed - sessionOpenedElapsedMs) >= FIRST_RUN_HUNGER_DELAY_MS
            } else {
                (nowWall - lastFedWallMs) >= COMPANION_HUNGER_THRESHOLD_MS
            }
            isHungry = shouldBeHungry

            if (shouldBeHungry &&
                !latestIsWelcome &&
                !isDragging &&
                !isFlinging &&
                !showBubble &&
                ellenReaction == EllenReaction.NONE &&
                (nowElapsed - lastHungrySpeechMs) >= HUNGRY_REMINDER_INTERVAL_MS
            ) {
                lastHungrySpeechMs = nowElapsed
                hungryPromptCount++
                val includeHint = hungryPromptCount % 2 == 0
                triggerBounce(strong = false)
                showSpeech(
                    CompanionDialogue.hungryLine(latestIsVi, includeHint = includeHint),
                    durationMs = 4_600L,
                )
            }
        }
    }

    // Welcome-back greeting when user returns to OriginHooks after >= 8s away
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    stoppedAtMs = SystemClock.elapsedRealtime()
                }
                Lifecycle.Event.ON_RESUME -> {
                    val leftAt = stoppedAtMs
                    if (leftAt > 0L && SystemClock.elapsedRealtime() - leftAt >= 8_000L) {
                        stoppedAtMs = 0L
                        scope.launch {
                            delay(350L)
                            if (!latestIsWelcome && !isDragging && !isFlinging) {
                                triggerBounce(strong = true)
                                triggerReaction(EllenReaction.EXCITED, durationMs = 3_800L)
                                val greeting = CompanionDialogue.welcomeLine(
                                    isVi = latestIsVi,
                                    isLsposedActive = latestIsLsposed,
                                    telemetry = latestTelemetry,
                                    isReturning = true,
                                )
                                showSpeech(greeting, durationMs = 4_200L)
                            }
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // React live to feature toggles, feeding, secret drawer knocks, onboarding steps, and mini-game events
    LaunchedEffect(Unit) {
        CompanionEventBus.events.collect { event ->
            if (isDragging || isFlinging) return@collect
            when (event) {
                is CompanionSpeechEvent.FeatureToggled -> {
                    triggerBounce(strong = event.enabled)
                    if (event.enabled) {
                        triggerReaction(EllenReaction.EXCITED, durationMs = 3_000L)
                    }
                    val line = CompanionDialogue.featureToggleLine(
                        isVi = latestIsVi,
                        featureId = event.featureId,
                        featureTitle = event.featureTitle,
                        category = event.category,
                        enabled = event.enabled,
                    )
                    showSpeech(line, durationMs = 3_600L)
                }

                is CompanionSpeechEvent.Fed -> {
                    lastFedWallMs = System.currentTimeMillis()
                    isHungry = false
                    hungryPromptCount = 0
                    lastHungrySpeechMs = 0L
                    triggerBounce(strong = true)
                    triggerReaction(EllenReaction.FED_BLISS, durationMs = 4_400L)
                    showSpeech(
                        CompanionDialogue.fedLine(
                            isVi = latestIsVi,
                            feedCount = event.feedCount,
                            alreadyFull = event.alreadyFull,
                        ),
                        durationMs = 4_400L,
                    )
                }

                is CompanionSpeechEvent.SecretKnock -> {
                    triggerBounce(strong = event.tapCount >= 5)
                    triggerReaction(
                        if (event.tapCount >= 5) EllenReaction.EXCITED else EllenReaction.NONE,
                        durationMs = 3_600L,
                    )
                    showSpeech(
                        CompanionDialogue.secretKnockLine(latestIsVi, event.tapCount),
                        durationMs = if (event.tapCount >= 5) 4_200L else 2_600L,
                    )
                }

                is CompanionSpeechEvent.OnboardingPage -> {
                    triggerBounce(strong = event.page == 0 || event.page == 4)
                    triggerReaction(
                        if (event.page == 0 || event.page == 4) EllenReaction.HAPPY_HEADPAT else EllenReaction.EXCITED,
                        durationMs = 3_200L,
                    )
                    showSpeech(
                        CompanionDialogue.onboardingPageLine(latestIsVi, event.page),
                        durationMs = 4_400L,
                    )
                }

                is CompanionSpeechEvent.MiniGame -> {
                    val highPriority = event.kind in setOf(
                        MiniGameMoodEvent.ENTER_HUB,
                        MiniGameMoodEvent.ENTER_GAME,
                        MiniGameMoodEvent.WIN,
                        MiniGameMoodEvent.GAME_OVER,
                        MiniGameMoodEvent.NEW_BEST,
                        MiniGameMoodEvent.STUCK,
                    )
                    val now = SystemClock.elapsedRealtime()
                    if (!highPriority && (now - lastMinorGameSpeechMs) < MINIGAME_MINOR_COOLDOWN_MS) {
                        return@collect
                    }
                    lastMinorGameSpeechMs = now
                    val reaction = when (event.kind) {
                        MiniGameMoodEvent.WIN,
                        MiniGameMoodEvent.NEW_BEST,
                        -> EllenReaction.HAPPY_HEADPAT
                        MiniGameMoodEvent.GAME_OVER -> if (event.gameId == "miner") {
                            EllenReaction.ANGRY_TAIL
                        } else {
                            EllenReaction.NONE
                        }
                        MiniGameMoodEvent.ENTER_HUB,
                        MiniGameMoodEvent.ENTER_GAME,
                        MiniGameMoodEvent.MILESTONE,
                        MiniGameMoodEvent.HINT_USED,
                        -> EllenReaction.EXCITED
                        else -> EllenReaction.NONE
                    }
                    triggerBounce(strong = event.kind == MiniGameMoodEvent.WIN || event.kind == MiniGameMoodEvent.NEW_BEST)
                    if (reaction != EllenReaction.NONE) {
                        triggerReaction(reaction, durationMs = 3_400L)
                    }
                    showSpeech(
                        CompanionDialogue.miniGameLine(
                            isVi = latestIsVi,
                            gameId = event.gameId,
                            kind = event.kind,
                            value = event.value,
                            extra = event.extra,
                        ),
                        durationMs = if (highPriority) 4_000L else 3_200L,
                    )
                }

                is CompanionSpeechEvent.CustomLine -> {
                    triggerBounce(strong = false)
                    showSpeech(event.message, durationMs = event.durationMs)
                }
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val clampedSizePct = sizePct.coerceIn(60, 160)
        val petSize = (86f * (clampedSizePct / 100f)).dp
        val petSizePx = with(density) { petSize.toPx() }
        val edgePadPx = with(density) { 6.dp.toPx() }
        val topInsetPx = WindowInsets.statusBars.getTop(density) + with(density) { 8.dp.toPx() }
        val bottomInsetPx = WindowInsets.navigationBars.getBottom(density) + with(density) { 10.dp.toPx() }
        val dropQuoteThresholdPx = with(density) { 72.dp.toPx() }
        val baseMinFlingSpeedPx = with(density) { 130.dp.toPx() }
        val hardThrowSpeedPx = with(density) { 640.dp.toPx() }
        val baseMaxFlingSpeedPx = with(density) { 2_800.dp.toPx() }
        val stopSpeedPx = with(density) { 22.dp.toPx() }
        val tiltDivisorPx = with(density) { 58.dp.toPx() }.coerceAtLeast(1f)

        val maxW = constraints.maxWidth.toFloat().coerceAtLeast(petSizePx)
        val maxH = constraints.maxHeight.toFloat().coerceAtLeast(petSizePx)
        val minX = edgePadPx
        val maxX = (maxW - petSizePx - edgePadPx).coerceAtLeast(minX)
        val minY = topInsetPx
        val maxY = (maxH - petSizePx - bottomInsetPx).coerceAtLeast(minY)

        val latestMinX by rememberUpdatedState(minX)
        val latestMaxX by rememberUpdatedState(maxX)
        val latestMinY by rememberUpdatedState(minY)
        val latestMaxY by rememberUpdatedState(maxY)
        val latestPetSizePx by rememberUpdatedState(petSizePx)

        val posX = minX + normX * (maxX - minX)
        val posY = minY + normY * (maxY - minY)

        fun launchBounceFling(rawVx: Float, rawVy: Float) {
            val sens = latestFlingSensitivityPct.coerceIn(50, 200) / 100f
            val launchBoost = 1.35f * sens
            val maxSpeedPx = baseMaxFlingSpeedPx * sens.coerceIn(0.70f, 1.85f)
            val wallRestitution = (0.76f + 0.12f * sens).coerceIn(0.78f, 0.94f)
            val airDragBase = (0.42f + 0.20f * sens).coerceIn(0.45f, 0.78f)

            val rawSpeed = hypot(rawVx, rawVy)
            val boostedVx = rawVx * launchBoost
            val boostedVy = rawVy * launchBoost
            val boostedSpeed = hypot(boostedVx, boostedVy)
            val clampRatio = if (boostedSpeed > maxSpeedPx) maxSpeedPx / boostedSpeed else 1f
            var vx = boostedVx * clampRatio
            var vy = boostedVy * clampRatio
            val hardThrow = rawSpeed * sens >= hardThrowSpeedPx

            flingJob?.cancel()
            isFlinging = true
            showBubble = false
            triggerReaction(
                if (hardThrow) EllenReaction.ANGRY_TAIL else EllenReaction.EXCITED,
                durationMs = 6_000L,
            )

            flingJob = scope.launch {
                var bounces = 0
                var completedNormally = false
                try {
                    var px = latestMinX + normX * (latestMaxX - latestMinX)
                    var py = latestMinY + normY * (latestMaxY - latestMinY)
                    var lastNanos = 0L

                    while (true) {
                        var keepGoing = true
                        withFrameNanos { frameNanos ->
                            if (lastNanos == 0L) {
                                lastNanos = frameNanos
                                return@withFrameNanos
                            }
                            val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.032f)
                            lastNanos = frameNanos

                            px += vx * dt
                            py += vy * dt

                            val curMinX = latestMinX
                            val curMaxX = latestMaxX
                            val curMinY = latestMinY
                            val curMaxY = latestMaxY
                            var hitWall = false

                            if (px < curMinX) {
                                px = curMinX
                                vx = abs(vx) * wallRestitution
                                hitWall = true
                            } else if (px > curMaxX) {
                                px = curMaxX
                                vx = -abs(vx) * wallRestitution
                                hitWall = true
                            }
                            if (py < curMinY) {
                                py = curMinY
                                vy = abs(vy) * wallRestitution
                                hitWall = true
                            } else if (py > curMaxY) {
                                py = curMaxY
                                vy = -abs(vy) * wallRestitution
                                hitWall = true
                            }

                            if (hitWall) {
                                bounces++
                                triggerBounce(strong = bounces == 1 && hardThrow)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }

                            val drag = airDragBase.pow(dt)
                            vx *= drag
                            vy *= drag

                            val spanX = (curMaxX - curMinX).coerceAtLeast(1f)
                            val spanY = (curMaxY - curMinY).coerceAtLeast(1f)
                            normX = ((px - curMinX) / spanX).coerceIn(0f, 1f)
                            normY = ((py - curMinY) / spanY).coerceIn(0f, 1f)
                            targetDragTilt = (vx / tiltDivisorPx).coerceIn(-26f, 26f)

                            if (hypot(vx, vy) < stopSpeedPx) {
                                keepGoing = false
                            }
                        }
                        if (!keepGoing) break
                    }
                    completedNormally = true
                } finally {
                    isFlinging = false
                    targetDragTilt = 0f
                    latestOnSavePosition(normX, normY)
                }

                if (completedNormally) {
                    triggerBounce(strong = false)
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastDropQuoteMs >= 3_200L) {
                        lastDropQuoteMs = now
                        val dizzy = hardThrow || bounces >= 2
                        if (dizzy) {
                            triggerReaction(EllenReaction.ANGRY_TAIL, durationMs = 3_600L)
                        }
                        showSpeech(
                            CompanionDialogue.flingLine(latestIsVi, dizzy = dizzy),
                            durationMs = 3_600L,
                        )
                    }
                }
            }
        }

        // Auto-flipping speech bubble (never clips off left, right, top, or bottom edge)
        if (bubbleText.isNotBlank()) {
            FloatingCompanionBubble(
                visible = showBubble && !isDragging && !isFlinging,
                text = bubbleText,
                accentColor = when {
                    ellenReaction == EllenReaction.ANGRY_TAIL -> Color(0xFFFF4D6D)
                    ellenReaction == EllenReaction.FED_BLISS -> Color(0xFFFF6B9D)
                    isHungry -> Color(0xFFFFA726)
                    else -> accent
                },
                isDarkSurface = isDark || hasGlobalBg,
                posX = posX,
                posY = posY,
                petSizePx = petSizePx,
                maxW = maxW,
                maxH = maxH,
                topInsetPx = topInsetPx,
                bottomInsetPx = bottomInsetPx,
                onDismiss = { showBubble = false },
            )
        }

        // Draggable, fling-bouncing, tappable (with shark-tail easter egg!), long-pressable Ellen Joe
        Box(
            modifier = Modifier
                .offset { IntOffset(posX.roundToInt(), posY.roundToInt()) }
                .size(petSize)
                .pointerInput(density) {
                    val slop = viewConfiguration.touchSlop
                    val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
                    val velocityTracker = VelocityTracker()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        // Catch mid-air if currently flying/bouncing
                        if (flingJob?.isActive == true) {
                            flingJob?.cancel()
                            flingJob = null
                            isFlinging = false
                            targetDragTilt = 0f
                        }
                        val downUptime = SystemClock.uptimeMillis()
                        var totalDx = 0f
                        var totalDy = 0f
                        var trackX = 0f
                        var trackY = 0f
                        var dragDistance = 0f
                        var startedDrag = false
                        var firedLongPress = false
                        velocityTracker.resetTracking()
                        velocityTracker.addPosition(down.uptimeMillis, Offset.Zero)

                        try {
                            while (true) {
                                val event = if (!startedDrag && !firedLongPress) {
                                    val remaining = (longPressTimeoutMs - (SystemClock.uptimeMillis() - downUptime))
                                        .coerceAtLeast(1L)
                                    withTimeoutOrNull(remaining) { awaitPointerEvent() }
                                } else {
                                    awaitPointerEvent()
                                }

                                if (event == null) {
                                    firedLongPress = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    triggerBounce(strong = true)
                                    triggerReaction(EllenReaction.HAPPY_HEADPAT, durationMs = 3_600L)
                                    showSpeech(
                                        CompanionDialogue.longPressLine(latestIsVi),
                                        durationMs = 3_400L,
                                    )
                                    continue
                                }

                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) {
                                    if (startedDrag) {
                                        isDragging = false
                                        startedDrag = false
                                        val releaseVel = velocityTracker.calculateVelocity()
                                        val speed = hypot(releaseVel.x, releaseVel.y)
                                        val sens = latestFlingSensitivityPct.coerceIn(50, 200) / 100f
                                        val minFlingPx = baseMinFlingSpeedPx / sens.coerceIn(0.65f, 1.80f)
                                        if (speed >= minFlingPx) {
                                            launchBounceFling(releaseVel.x, releaseVel.y)
                                        } else {
                                            targetDragTilt = 0f
                                            latestOnSavePosition(normX, normY)
                                            triggerBounce(strong = false)
                                            val now = SystemClock.elapsedRealtime()
                                            if (dragDistance >= dropQuoteThresholdPx && now - lastDropQuoteMs >= 5_000L) {
                                                lastDropQuoteMs = now
                                                showSpeech(
                                                    CompanionDialogue.dragDropLine(latestIsVi),
                                                    durationMs = 3_200L,
                                                )
                                            }
                                        }
                                    } else if (!firedLongPress && change != null) {
                                        change.consume()
                                        val touchedTail = down.position.x >= latestPetSizePx * 0.62f &&
                                            down.position.y >= latestPetSizePx * 0.24f
                                        if (touchedTail) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            triggerBounce(strong = true)
                                            triggerReaction(EllenReaction.ANGRY_TAIL, durationMs = 3_800L)
                                            showSpeech(
                                                CompanionDialogue.tailTouchLine(latestIsVi),
                                                durationMs = 3_800L,
                                            )
                                        } else {
                                            tapCount++
                                            triggerBounce(strong = false)
                                            if (isHungry && !latestIsWelcome && tapCount % 2 == 0) {
                                                hungryPromptCount++
                                                lastHungrySpeechMs = SystemClock.elapsedRealtime()
                                                showSpeech(
                                                    CompanionDialogue.hungryLine(
                                                        isVi = latestIsVi,
                                                        includeHint = hungryPromptCount % 2 == 0,
                                                    ),
                                                    durationMs = 4_400L,
                                                )
                                            } else {
                                                if (tapCount % 2 == 0) {
                                                    triggerReaction(EllenReaction.EXCITED, durationMs = 2_800L)
                                                }
                                                val line = CompanionDialogue.tapLine(
                                                    isVi = latestIsVi,
                                                    mood = latestMood,
                                                    telemetry = latestTelemetry,
                                                    enabledCount = latestEnabledCount,
                                                    strings = latestStrings,
                                                    tapIndex = tapCount,
                                                )
                                                showSpeech(line, durationMs = 3_600L)
                                            }
                                        }
                                    }
                                    break
                                }

                                val delta = change.positionChange()
                                if (!startedDrag) {
                                    totalDx += delta.x
                                    totalDy += delta.y
                                    if (hypot(totalDx, totalDy) > slop) {
                                        startedDrag = true
                                        isDragging = true
                                        showBubble = false
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        change.consume()
                                        trackX += totalDx
                                        trackY += totalDy
                                        velocityTracker.addPosition(change.uptimeMillis, Offset(trackX, trackY))
                                        val spanX = (latestMaxX - latestMinX).coerceAtLeast(1f)
                                        val spanY = (latestMaxY - latestMinY).coerceAtLeast(1f)
                                        normX = (normX + totalDx / spanX).coerceIn(0f, 1f)
                                        normY = (normY + totalDy / spanY).coerceIn(0f, 1f)
                                        dragDistance += hypot(totalDx, totalDy)
                                        targetDragTilt = (totalDx * 0.35f).coerceIn(-14f, 14f)
                                    }
                                } else if (delta != Offset.Zero) {
                                    change.consume()
                                    trackX += delta.x
                                    trackY += delta.y
                                    velocityTracker.addPosition(change.uptimeMillis, Offset(trackX, trackY))
                                    val spanX = (latestMaxX - latestMinX).coerceAtLeast(1f)
                                    val spanY = (latestMaxY - latestMinY).coerceAtLeast(1f)
                                    normX = (normX + delta.x / spanX).coerceIn(0f, 1f)
                                    normY = (normY + delta.y / spanY).coerceIn(0f, 1f)
                                    dragDistance += hypot(delta.x, delta.y)
                                    targetDragTilt = (delta.x * 0.45f).coerceIn(-16f, 16f)
                                }
                            }
                        } finally {
                            if (startedDrag) {
                                isDragging = false
                                targetDragTilt = 0f
                                latestOnSavePosition(normX, normY)
                            }
                        }
                    }
                }
                .graphicsLayer {
                    rotationZ = dragTilt
                    scaleX = dragScale
                    scaleY = dragScale
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(petSize)) {
                val scaleVal = bounceAnim.value
                val bobAmplitude = when {
                    mood == CompanionMood.MUSIC -> this.size.height * 0.06f
                    isHungry && ellenReaction == EllenReaction.NONE -> this.size.height * 0.022f
                    else -> this.size.height * 0.036f
                }
                val bobY = if (isDragging || isFlinging) 0f else (bobPhase - 0.5f) * 2f * bobAmplitude
                val hungryShiverX = if (isHungry && ellenReaction == EllenReaction.NONE && !isDragging && !isFlinging) {
                    val pulse = sin(rumblePhase * 2.0 * PI).toFloat()
                    if (rumblePhase < 0.30f) pulse * this.size.width * 0.016f else 0f
                } else {
                    0f
                }
                scale(scaleX = scaleVal, scaleY = scaleVal, pivot = center) {
                    translate(left = hungryShiverX, top = bobY) {
                        drawEllenCompanion(
                            sprite = ellenSprites.spriteFor(mood, ellenReaction, isHungry = isHungry && !isWelcomeOnboarding),
                            accent = accent,
                            mood = mood,
                            reaction = ellenReaction,
                            isHungry = isHungry && !isWelcomeOnboarding,
                            bobPhase = bobPhase,
                            rumblePhase = rumblePhase,
                            angryShakeDeg = angryShakeAnim.value,
                            heartProgress = heartProgressAnim.value,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingCompanionBubble(
    visible: Boolean,
    text: String,
    accentColor: Color,
    isDarkSurface: Boolean,
    posX: Float,
    posY: Float,
    petSizePx: Float,
    maxW: Float,
    maxH: Float,
    topInsetPx: Float,
    bottomInsetPx: Float,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val gapPx = with(density) { 8.dp.toPx() }
    val edgeMarginPx = with(density) { 10.dp.toPx() }
    val availLeftDp = with(density) { (posX - gapPx - edgeMarginPx).toDp() }
    val availRightDp = with(density) { (maxW - (posX + petSizePx) - gapPx - edgeMarginPx).toDp() }
    val useSideLayout = maxOf(availLeftDp, availRightDp) >= 158.dp

    val bubbleContent: @Composable () -> Unit = {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.86f, animationSpec = tween(190)),
            exit = fadeOut(tween(220)) + scaleOut(targetScale = 0.90f, animationSpec = tween(220)),
        ) {
            Row(
                modifier = Modifier
                    .widthIn(min = 96.dp, max = 236.dp)
                    .shadow(elevation = 8.dp, shape = RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isDarkSurface) Color(0xEC111827) else Color(0xF6FFFFFF))
                    .border(
                        width = 1.dp,
                        color = accentColor.copy(alpha = 0.62f),
                        shape = RoundedCornerShape(16.dp),
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    )
                    .padding(horizontal = 11.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                )
                Text(
                    text = text,
                    fontSize = 11.5.sp,
                    lineHeight = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isDarkSurface) Color.White else Color(0xFF111827),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    if (useSideLayout) {
        val onLeft = availLeftDp >= availRightDp
        val bubbleY = (posY + with(density) { 4.dp.toPx() }).coerceIn(
            topInsetPx,
            (maxH - bottomInsetPx - with(density) { 74.dp.toPx() }).coerceAtLeast(topInsetPx),
        )
        val startPad = if (onLeft) {
            10.dp
        } else {
            with(density) { (posX + petSizePx + gapPx).coerceAtLeast(edgeMarginPx).toDp() }
        }
        val endPad = if (onLeft) {
            with(density) { (maxW - posX + gapPx).coerceAtLeast(edgeMarginPx).toDp() }
        } else {
            10.dp
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, bubbleY.roundToInt()) }
                .padding(start = startPad, end = endPad),
            contentAlignment = if (onLeft) Alignment.TopEnd else Alignment.TopStart,
        ) {
            bubbleContent()
        }
    } else {
        val roomAbovePx = posY - topInsetPx - gapPx
        if (roomAbovePx >= with(density) { 68.dp.toPx() }) {
            val containerH = with(density) { roomAbovePx.toDp() }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, topInsetPx.roundToInt()) }
                    .height(containerH)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                bubbleContent()
            }
        } else {
            val belowY = (posY + petSizePx + gapPx).coerceAtMost(
                (maxH - bottomInsetPx - with(density) { 64.dp.toPx() }).coerceAtLeast(topInsetPx),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, belowY.roundToInt()) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                bubbleContent()
            }
        }
    }
}

private fun DrawScope.drawEllenCompanion(
    sprite: ImageBitmap?,
    accent: Color,
    mood: CompanionMood,
    reaction: EllenReaction,
    isHungry: Boolean,
    bobPhase: Float,
    rumblePhase: Float,
    angryShakeDeg: Float,
    heartProgress: Float,
) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val cy = h * 0.52f
    val r = minOf(w, h) * 0.34f

    val reactionGlow = when (reaction) {
        EllenReaction.ANGRY_TAIL -> Color(0xFFFF4D6D)
        EllenReaction.HAPPY_HEADPAT -> Color(0xFFFF7AA2)
        EllenReaction.FED_BLISS -> Color(0xFFFF85B3)
        else -> null
    }
    if (reactionGlow != null) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(reactionGlow.copy(alpha = 0.30f), Color.Transparent),
                center = Offset(cx, cy),
                radius = r * 1.44f,
            ),
            radius = r * 1.44f,
            center = Offset(cx, cy),
        )
    }

    val breath = bobPhase - 0.5f
    val breathScaleY = 1f + breath * (if (isHungry && reaction == EllenReaction.NONE) 0.026f else 0.044f)
    val breathScaleX = 1f - breath * (if (isHungry && reaction == EllenReaction.NONE) 0.018f else 0.028f)
    val swayDeg = when {
        reaction == EllenReaction.ANGRY_TAIL -> angryShakeDeg
        mood == CompanionMood.MUSIC -> breath * 10.5f
        isHungry && reaction == EllenReaction.NONE -> -3.2f + breath * 2.4f
        mood == CompanionMood.LOW_BATTERY -> breath * 2.2f
        else -> breath * 4.2f
    }
    val footPivot = Offset(cx, h * 0.90f)

    rotate(degrees = swayDeg, pivot = footPivot) {
        scale(scaleX = breathScaleX, scaleY = breathScaleY, pivot = footPivot) {
            if (sprite != null) {
                val side = (minOf(w, h) * 0.96f).roundToInt().coerceAtLeast(1)
                val ox = ((w - side) * 0.5f).roundToInt()
                val oy = ((h - side) * 0.5f).roundToInt()
                drawImage(
                    image = sprite,
                    dstOffset = IntOffset(ox, oy),
                    dstSize = IntSize(side, side),
                )
            }
        }
    }

    if (reaction == EllenReaction.ANGRY_TAIL) {
        val vx = w * 0.19f
        val vy = h * 0.18f
        val s = r * 0.24f
        val veinColor = Color(0xFFFF3355)
        val veinStroke = Stroke(width = (r * 0.085f).coerceAtLeast(2.2f), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val g = s * 0.34f
        drawPath(Path().apply { moveTo(vx - s, vy - g); quadraticTo(vx - g, vy - g, vx - g, vy - s) }, veinColor, style = veinStroke)
        drawPath(Path().apply { moveTo(vx + s, vy - g); quadraticTo(vx + g, vy - g, vx + g, vy - s) }, veinColor, style = veinStroke)
        drawPath(Path().apply { moveTo(vx - s, vy + g); quadraticTo(vx - g, vy + g, vx - g, vy + s) }, veinColor, style = veinStroke)
        drawPath(Path().apply { moveTo(vx + s, vy + g); quadraticTo(vx + g, vy + g, vx + g, vy + s) }, veinColor, style = veinStroke)
    }

    if (heartProgress in 0.01f..0.99f) {
        val alpha = (1f - heartProgress).coerceIn(0f, 1f)
        val rise = heartProgress * h * 0.28f
        val heartColor = Color(0xFFFF6B9D).copy(alpha = alpha)
        val offsets = listOf(
            Triple(w * 0.22f, h * 0.22f - rise, r * 0.18f),
            Triple(w * 0.44f, h * 0.13f - rise * 1.15f, r * 0.22f),
            Triple(w * 0.66f, h * 0.20f - rise * 0.90f, r * 0.16f),
        )
        for ((hx, hy, hs) in offsets) {
            drawMiniHeart(hx, hy, hs, heartColor)
        }
        if (reaction == EllenReaction.FED_BLISS) {
            val starColor = Color(0xFFFBBF24).copy(alpha = alpha)
            drawMiniSparkle(w * 0.16f, h * 0.34f - rise * 0.85f, r * 0.17f, starColor)
            drawMiniSparkle(w * 0.82f, h * 0.24f - rise * 1.10f, r * 0.19f, starColor)
            drawMiniLollipop(
                cx = w * 0.78f,
                cy = h * 0.36f - rise * 1.05f,
                radius = r * 0.19f,
                alpha = alpha,
            )
        }
    }

    if (reaction == EllenReaction.NONE && isHungry) {
        drawHungryOverlayProps(cx, cy, r * 0.96f, bobPhase, rumblePhase)
    } else if (reaction == EllenReaction.NONE && mood != CompanionMood.HAPPY && mood != CompanionMood.BYPASS) {
        drawMoodOverlayProps(cx, cy, r * 0.94f, accent, mood, bobPhase)
    }
}

private fun DrawScope.drawHungryOverlayProps(
    cx: Float,
    cy: Float,
    r: Float,
    bobPhase: Float,
    rumblePhase: Float,
) {
    // 1. Animated wavy tummy-rumble arcs on lower-left and lower-right of Ellen's torso
    val rumblePulse = (0.45f + 0.55f * abs(sin(rumblePhase * PI))).toFloat()
    val rumbleShift = sin(rumblePhase * 2.0 * PI).toFloat() * r * 0.06f
    val rumbleColor = Color(0xFFFFA726).copy(alpha = 0.88f * rumblePulse)
    val rumbleStroke = Stroke(
        width = (r * 0.085f).coerceAtLeast(1.8f),
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
    )
    for (side in listOf(-1f, 1f)) {
        val baseX = cx + side * r * 0.92f + side * rumbleShift
        val baseY = cy + r * 0.42f
        val waveH = r * 0.22f
        val waveW = r * 0.13f * side
        val path = Path().apply {
            moveTo(baseX, baseY - waveH)
            quadraticTo(baseX + waveW, baseY - waveH * 0.45f, baseX, baseY)
            quadraticTo(baseX - waveW * 0.6f, baseY + waveH * 0.45f, baseX, baseY + waveH)
        }
        drawPath(path, color = rumbleColor, style = rumbleStroke)
        val outerX = baseX + side * r * 0.19f
        val path2 = Path().apply {
            moveTo(outerX, baseY - waveH * 0.72f)
            quadraticTo(outerX + waveW * 0.8f, baseY, outerX, baseY + waveH * 0.72f)
        }
        drawPath(path2, color = rumbleColor.copy(alpha = 0.62f * rumblePulse), style = rumbleStroke)
    }

    // 2. Floating craving thought cloud with strawberry lollipop inside (upper-right)
    val cloudLift = (bobPhase - 0.5f) * r * 0.16f
    val bubbleX = cx + r * 0.86f
    val bubbleY = cy - r * 1.00f - cloudLift
    val bubbleR = r * 0.42f

    // Connector thought dots
    drawCircle(
        color = Color(0xEEFFF7ED),
        radius = r * 0.075f,
        center = Offset(cx + r * 0.42f, cy - r * 0.48f),
    )
    drawCircle(
        color = Color(0xEEFFF7ED),
        radius = r * 0.115f,
        center = Offset(cx + r * 0.58f, cy - r * 0.68f - cloudLift * 0.5f),
    )
    // Cloud body + warm rim
    drawCircle(
        color = Color(0xF5FFF8F2),
        radius = bubbleR,
        center = Offset(bubbleX, bubbleY),
    )
    drawCircle(
        color = Color(0xFFFF8A65).copy(alpha = 0.82f),
        radius = bubbleR,
        center = Offset(bubbleX, bubbleY),
        style = Stroke(width = (r * 0.06f).coerceAtLeast(1.4f)),
    )
    drawMiniLollipop(
        cx = bubbleX,
        cy = bubbleY - bubbleR * 0.12f,
        radius = bubbleR * 0.46f,
        alpha = 1f,
    )

    // 3. Drooping hungry sweat-drop on upper-left temple
    val dropY = cy - r * 0.88f + bobPhase * r * 0.24f
    val dropX = cx - r * 0.90f
    val drop = Path().apply {
        moveTo(dropX, dropY - r * 0.22f)
        quadraticTo(dropX + r * 0.19f, dropY + r * 0.08f, dropX, dropY + r * 0.19f)
        quadraticTo(dropX - r * 0.19f, dropY + r * 0.08f, dropX, dropY - r * 0.22f)
        close()
    }
    drawPath(drop, color = Color(0xFF38BDF8).copy(alpha = 0.88f))
}

private fun DrawScope.drawMiniLollipop(cx: Float, cy: Float, radius: Float, alpha: Float) {
    // Stick
    drawLine(
        color = Color(0xFFD6B99B).copy(alpha = alpha),
        start = Offset(cx, cy + radius * 0.72f),
        end = Offset(cx, cy + radius * 1.95f),
        strokeWidth = (radius * 0.30f).coerceAtLeast(1.4f),
        cap = StrokeCap.Round,
    )
    // Strawberry candy head
    drawCircle(
        color = Color(0xFFFF5C8A).copy(alpha = alpha),
        radius = radius,
        center = Offset(cx, cy),
    )
    // White candy swirl arc
    drawArc(
        color = Color.White.copy(alpha = 0.90f * alpha),
        startAngle = -35f,
        sweepAngle = 215f,
        useCenter = false,
        topLeft = Offset(cx - radius * 0.56f, cy - radius * 0.56f),
        size = Size(radius * 1.12f, radius * 1.12f),
        style = Stroke(width = (radius * 0.24f).coerceAtLeast(1.1f), cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawMiniSparkle(cx: Float, cy: Float, s: Float, color: Color) {
    val path = Path().apply {
        moveTo(cx, cy - s)
        quadraticTo(cx + s * 0.16f, cy - s * 0.16f, cx + s, cy)
        quadraticTo(cx + s * 0.16f, cy + s * 0.16f, cx, cy + s)
        quadraticTo(cx - s * 0.16f, cy + s * 0.16f, cx - s, cy)
        quadraticTo(cx - s * 0.16f, cy - s * 0.16f, cx, cy - s)
        close()
    }
    drawPath(path, color = color)
}

private fun DrawScope.drawMiniHeart(cx: Float, cy: Float, s: Float, color: Color) {
    val path = Path().apply {
        moveTo(cx, cy + s * 0.72f)
        cubicTo(cx - s * 1.1f, cy + s * 0.10f, cx - s * 0.95f, cy - s * 0.85f, cx, cy - s * 0.25f)
        cubicTo(cx + s * 0.95f, cy - s * 0.85f, cx + s * 1.1f, cy + s * 0.10f, cx, cy + s * 0.72f)
        close()
    }
    drawPath(path, color = color)
}

private fun DrawScope.drawMoodOverlayProps(
    cx: Float,
    cy: Float,
    r: Float,
    accent: Color,
    mood: CompanionMood,
    bobPhase: Float,
) {
    when (mood) {
        CompanionMood.OVERHEAT -> {
            val dropY = cy - r * 0.95f + bobPhase * r * 0.36f
            val dropX = cx + r * 0.92f
            val drop = Path().apply {
                moveTo(dropX, dropY - r * 0.26f)
                quadraticTo(dropX + r * 0.24f, dropY + r * 0.10f, dropX, dropY + r * 0.22f)
                quadraticTo(dropX - r * 0.24f, dropY + r * 0.10f, dropX, dropY - r * 0.26f)
                close()
            }
            drawPath(drop, color = Color(0xFF38BDF8))
        }
        CompanionMood.FAST_CHARGING, CompanionMood.CHARGING -> {
            val bx = cx + r * 0.96f
            val by = cy - r * 0.95f
            val s = r * 0.34f
            val bolt = Path().apply {
                moveTo(bx + s * 0.15f, by - s)
                lineTo(bx - s * 0.55f, by + s * 0.08f)
                lineTo(bx + s * 0.05f, by + s * 0.08f)
                lineTo(bx - s * 0.20f, by + s)
                lineTo(bx + s * 0.60f, by - s * 0.12f)
                lineTo(bx + s * 0.02f, by - s * 0.12f)
                close()
            }
            drawPath(bolt, color = if (mood == CompanionMood.FAST_CHARGING) Color(0xFFFBBF24) else Color(0xFF38BDF8))
        }
        CompanionMood.MUSIC -> {
            val nx = cx + r * 0.96f
            val ny = cy - r * 0.88f - bobPhase * r * 0.24f
            val s = r * 0.26f
            drawCircle(color = accent, radius = s * 0.55f, center = Offset(nx, ny + s * 0.65f))
            drawLine(accent, Offset(nx + s * 0.44f, ny + s * 0.55f), Offset(nx + s * 0.44f, ny - s * 0.75f), s * 0.34f, StrokeCap.Round)
            drawLine(accent, Offset(nx + s * 0.44f, ny - s * 0.75f), Offset(nx + s * 1.10f, ny - s * 0.42f), s * 0.34f, StrokeCap.Round)
        }
        CompanionMood.BYPASS, CompanionMood.HAPPY -> Unit
        CompanionMood.INACTIVE -> {
            val ax = cx + r * 0.92f
            val ay = cy - r * 0.92f
            drawCircle(color = Color(0xFFF59E0B), radius = r * 0.26f, center = Offset(ax, ay))
            drawLine(Color(0xFF111827), Offset(ax, ay - r * 0.13f), Offset(ax, ay + r * 0.04f), r * 0.09f, StrokeCap.Round)
            drawCircle(Color(0xFF111827), radius = r * 0.05f, center = Offset(ax, ay + r * 0.14f))
        }
        CompanionMood.LOW_BATTERY -> {
            val zx = cx + r * 0.88f
            val zy = cy - r * 0.94f - bobPhase * r * 0.18f
            val s = r * 0.20f
            val st = Stroke(width = r * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawPath(
                Path().apply {
                    moveTo(zx - s, zy - s)
                    lineTo(zx + s, zy - s)
                    lineTo(zx - s, zy + s)
                    lineTo(zx + s, zy + s)
                },
                color = Color(0xFFFB923C),
                style = st,
            )
        }
    }
}

/**
 * Static high-DPI Android Canvas renderer for embedding Ellen Joe inside exported PNG Setup Cards.
 */
@Suppress("UNUSED_PARAMETER")
fun drawMascotOnAndroidCanvas(
    canvas: AndroidCanvas,
    style: HeroMascotStyle,
    mood: CompanionMood,
    cx: Float,
    cy: Float,
    radius: Float,
    ellenBitmap: Bitmap? = null,
) {
    val accentInt = when (mood) {
        CompanionMood.INACTIVE -> AndroidColor.parseColor("#F59E0B")
        CompanionMood.OVERHEAT -> AndroidColor.parseColor("#FF4D6D")
        CompanionMood.BYPASS -> AndroidColor.parseColor("#06D6A0")
        CompanionMood.FAST_CHARGING -> AndroidColor.parseColor("#FBBF24")
        CompanionMood.CHARGING -> AndroidColor.parseColor("#38BDF8")
        CompanionMood.MUSIC -> AndroidColor.parseColor("#A78BFA")
        CompanionMood.LOW_BATTERY -> AndroidColor.parseColor("#FB923C")
        CompanionMood.HAPPY -> AndroidColor.parseColor("#F46A8E")
    }

    val glowPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            cx,
            cy,
            radius * 1.65f,
            intArrayOf(
                AndroidColor.argb(110, AndroidColor.red(accentInt), AndroidColor.green(accentInt), AndroidColor.blue(accentInt)),
                AndroidColor.TRANSPARENT,
            ),
            null,
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawCircle(cx, cy, radius * 1.65f, glowPaint)

    if (ellenBitmap != null && !ellenBitmap.isRecycled) {
        val half = radius * 1.28f
        val dst = AndroidRectF(cx - half, cy - half, cx + half, cy + half)
        val bmpPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(ellenBitmap, null, dst, bmpPaint)
    } else {
        val fillPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            this.style = AndroidPaint.Style.FILL
        }
        fillPaint.color = AndroidColor.parseColor("#2E323B")
        canvas.drawCircle(cx, cy, radius * 0.92f, fillPaint)
        fillPaint.color = AndroidColor.parseColor("#FFF6F1")
        canvas.drawCircle(cx, cy + radius * 0.10f, radius * 0.62f, fillPaint)
        fillPaint.color = AndroidColor.parseColor("#D61C27")
        canvas.drawCircle(cx - radius * 0.26f, cy + radius * 0.04f, radius * 0.17f, fillPaint)
        canvas.drawCircle(cx + radius * 0.26f, cy + radius * 0.04f, radius * 0.17f, fillPaint)
    }
}
