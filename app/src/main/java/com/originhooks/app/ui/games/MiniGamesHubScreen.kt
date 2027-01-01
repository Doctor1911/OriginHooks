package com.originhooks.app.ui.games

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.home.CompanionEventBus
import com.originhooks.app.ui.home.MiniGameMoodEvent
import com.originhooks.app.ui.theme.LocalCardAlpha
import com.originhooks.app.ui.theme.LocalIsDarkTheme
import com.originhooks.app.ui.theme.originTopBarColor
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun MiniGamesHubScreen(
    hasGlobalBg: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    var activeGame by remember { mutableStateOf<OriginMiniGame?>(null) }
    var bestRefreshNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        CompanionEventBus.emitMiniGame("hub", MiniGameMoodEvent.ENTER_HUB)
    }

    val selected = activeGame
    if (selected != null) {
        MiniGameArenaScreen(
            game = selected,
            onBack = {
                bestRefreshNonce++
                activeGame = null
            },
            onBestUpdated = { bestRefreshNonce++ },
        )
        return
    }

    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val gamePairs = remember { OriginMiniGame.entries.chunked(2) }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.miniGamesTitle,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        MiuixIcon(
                            imageVector = AppIcons.Back,
                            contentDescription = strings.back,
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 14.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
                start = 14.dp,
                end = 14.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(gamePairs.size) { rowIdx ->
                val pair = gamePairs[rowIdx]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (game in pair) {
                        val best = remember(bestRefreshNonce, game) {
                            resolveHubBest(context, game)
                        }
                        MiniGamePickerCard(
                            game = game,
                            title = game.title(strings),
                            subtitle = game.subtitle(strings),
                            bestLabel = formatBestBadge(game, best, strings.miniGameBestFmt),
                            hasGlobalBg = hasGlobalBg,
                            onClick = { activeGame = game },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private fun resolveHubBest(context: android.content.Context, game: OriginMiniGame): Int {
    if (game == OriginMiniGame.HANOI) {
        val default4 = MiniGameScoreStore.getBest(context, OriginMiniGame.HANOI, "4")
        if (default4 > 0) return default4
        for (r in 3..7) {
            val v = MiniGameScoreStore.getBest(context, OriginMiniGame.HANOI, r.toString())
            if (v > 0) return v
        }
        return 0
    }
    val normalBest = MiniGameScoreStore.getBest(context, game)
    if (normalBest > 0 || !game.supportsDifficulty) return normalBest
    for (diff in game.difficulties) {
        val v = MiniGameScoreStore.getBest(context, game, diff.key)
        if (v > 0) return v
    }
    return 0
}

private fun formatBestBadge(game: OriginMiniGame, best: Int, bestFmt: String): String {
    if (best <= 0) return ""
    val valueText = when (game) {
        OriginMiniGame.MINER -> "${best}s"
        else -> best.toString()
    }
    return String.format(bestFmt, valueText)
}

@Composable
private fun MiniGamePickerCard(
    game: OriginMiniGame,
    title: String,
    subtitle: String,
    bestLabel: String,
    hasGlobalBg: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalIsDarkTheme.current
    val cardAlpha = LocalCardAlpha.current
    val shape = RoundedCornerShape(18.dp)

    val baseBg = if (isDark) Color(0xFF1A1D24) else MiuixTheme.colorScheme.surfaceContainer
    val bgColor = if (hasGlobalBg) {
        baseBg.copy(alpha = cardAlpha.coerceIn(0.62f, 0.92f))
    } else {
        baseBg
    }

    Column(
        modifier = modifier
            .height(166.dp)
            .clip(shape)
            .background(bgColor)
            .border(
                width = 1.dp,
                color = game.accent.copy(alpha = if (isDark) 0.50f else 0.44f),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(game.accent.copy(alpha = if (isDark) 0.24f else 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            MiniGameCardIcon(
                game = game,
                tint = game.accent,
                modifier = Modifier.size(24.dp),
            )
        }

        Spacer(Modifier.height(10.dp))

        MiuixText(
            text = title,
            style = MiuixTheme.textStyles.body1,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        MiuixText(
            text = subtitle,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.weight(1f))

        if (bestLabel.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isDark) Color(0xCC12151C) else game.accent.copy(alpha = 0.14f))
                    .border(0.8.dp, game.accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                MiuixText(
                    text = bestLabel,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = game.accent,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun MiniGameArenaScreen(
    game: OriginMiniGame,
    onBack: () -> Unit,
    onBestUpdated: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    var difficulty by remember(game) { mutableStateOf(MiniGameDifficulty.NORMAL) }
    var hanoiRings by remember(game) { mutableIntStateOf(4) }

    val activeVariant = when {
        game == OriginMiniGame.HANOI -> hanoiRings.toString()
        game.supportsDifficulty -> difficulty.key
        else -> "normal"
    }

    var score by remember(game) { mutableIntStateOf(0) }
    var best by remember(game, activeVariant) {
        mutableIntStateOf(MiniGameScoreStore.getBest(context, game, activeVariant))
    }
    var paused by remember(game) { mutableStateOf(false) }
    var running by remember(game) { mutableStateOf(false) }
    var restartNonce by remember(game) { mutableIntStateOf(0) }

    var blocksLevel by remember(game) { mutableIntStateOf(1) }
    var blocksLines by remember(game) { mutableIntStateOf(0) }
    var bricksLives by remember(game) { mutableIntStateOf(3) }
    var bricksMaxLives by remember(game) { mutableIntStateOf(3) }
    var minerMinesLeft by remember(game) { mutableIntStateOf(10) }
    var minerFlagMode by remember(game) { mutableStateOf(false) }
    var pairsMatched by remember(game) { mutableIntStateOf(0) }
    var pairsTotal by remember(game) { mutableIntStateOf(8) }
    var solitaireMoves by remember(game) { mutableIntStateOf(0) }
    var solitaireCanUndo by remember(game) { mutableStateOf(false) }
    var solitaireUndoNonce by remember(game) { mutableIntStateOf(0) }
    var solitaireCanHint by remember(game) { mutableStateOf(false) }
    var solitaireHintActive by remember(game) { mutableStateOf(false) }
    var solitaireHintNonce by remember(game) { mutableIntStateOf(0) }
    var quickMathStage by remember(game) { mutableIntStateOf(1) }
    var announcedBestThisRun by remember(game) { mutableStateOf(false) }
    var lastMilestoneMark by remember(game) { mutableIntStateOf(0) }
    var prevBricksLives by remember(game) { mutableIntStateOf(3) }
    var prevBlocksLevel by remember(game) { mutableIntStateOf(1) }
    var prevQuickMathStage by remember(game) { mutableIntStateOf(1) }
    var announcedPairsHalf by remember(game) { mutableStateOf(false) }

    LaunchedEffect(game) {
        CompanionEventBus.emitMiniGame(game.id, MiniGameMoodEvent.ENTER_GAME)
    }

    LaunchedEffect(activeVariant) {
        best = MiniGameScoreStore.getBest(context, game, activeVariant)
        paused = false
        running = false
        score = 0
        minerFlagMode = false
        announcedBestThisRun = false
        lastMilestoneMark = 0
        prevBricksLives = bricksMaxLives
        prevBlocksLevel = 1
        prevQuickMathStage = 1
        announcedPairsHalf = false
    }

    BackHandler(onBack = onBack)

    fun maybeEmitScoreMilestone(newScore: Int) {
        val thresholds = when (game) {
            OriginMiniGame.GAME_2048 -> intArrayOf(500, 1_500, 3_000, 6_000)
            OriginMiniGame.FLAPPY -> intArrayOf(5, 15, 30, 50)
            OriginMiniGame.SNAKE -> intArrayOf(5, 15, 30, 50)
            OriginMiniGame.DINO -> intArrayOf(200, 500, 1_000, 2_000)
            OriginMiniGame.BRICKS -> intArrayOf(300, 800, 1_500)
            OriginMiniGame.SOLITAIRE -> intArrayOf(100, 250, 450)
            else -> return
        }
        val reached = thresholds.lastOrNull { newScore >= it } ?: return
        if (reached > lastMilestoneMark) {
            lastMilestoneMark = reached
            CompanionEventBus.emitMiniGame(game.id, MiniGameMoodEvent.MILESTONE, value = newScore)
        }
    }

    fun updateLiveScore(newScore: Int) {
        val prevBest = best
        score = newScore
        if (!game.lowerScoreIsBetter && newScore > prevBest) {
            best = MiniGameScoreStore.recordScore(context, game, newScore, activeVariant)
            onBestUpdated()
            if (prevBest > 0 && !announcedBestThisRun) {
                announcedBestThisRun = true
                CompanionEventBus.emitMiniGame(game.id, MiniGameMoodEvent.NEW_BEST, value = newScore)
                return
            }
        }
        maybeEmitScoreMilestone(newScore)
    }

    fun recordFinalResult(finalValue: Int, isWin: Boolean = false) {
        val prevBest = best
        score = finalValue
        val updated = MiniGameScoreStore.recordScore(context, game, finalValue, activeVariant)
        val beatRecord = updated != prevBest && prevBest > 0
        if (updated != prevBest) {
            best = updated
            onBestUpdated()
        }
        when {
            isWin -> {
                val extra = if (game == OriginMiniGame.HANOI) (1 shl hanoiRings) - 1 else 0
                CompanionEventBus.emitMiniGame(game.id, MiniGameMoodEvent.WIN, value = finalValue, extra = extra)
            }
            beatRecord && !announcedBestThisRun -> {
                announcedBestThisRun = true
                CompanionEventBus.emitMiniGame(game.id, MiniGameMoodEvent.NEW_BEST, value = finalValue)
            }
            else -> {
                CompanionEventBus.emitMiniGame(game.id, MiniGameMoodEvent.GAME_OVER, value = finalValue)
            }
        }
    }

    fun triggerRestart() {
        val hadProgress = score > 0 || solitaireMoves > 0
        paused = false
        running = false
        score = 0
        blocksLevel = 1
        blocksLines = 0
        minerFlagMode = false
        pairsMatched = 0
        solitaireMoves = 0
        solitaireCanUndo = false
        solitaireCanHint = false
        solitaireHintActive = false
        quickMathStage = 1
        announcedBestThisRun = false
        lastMilestoneMark = 0
        prevBricksLives = bricksMaxLives
        prevBlocksLevel = 1
        prevQuickMathStage = 1
        announcedPairsHalf = false
        restartNonce++
        if (hadProgress) {
            CompanionEventBus.emitMiniGame(game.id, MiniGameMoodEvent.RESTART)
        }
    }

    val bestValueText = if (best > 0) {
        formatBestBadge(game, best, strings.miniGameBestFmt)
    } else {
        String.format(strings.miniGameBestFmt, "—")
    }
    val beatBestNow = !game.lowerScoreIsBetter && score > 0 && score >= best

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = game.title(strings),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        MiuixIcon(
                            imageVector = AppIcons.Back,
                            contentDescription = strings.back,
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    start = 16.dp,
                    end = 16.dp,
                )
                .navigationBarsPadding()
                .padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top high-contrast HUD stat cards
            when (game) {
                OriginMiniGame.BLOCKS -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HudStatPill(
                                text = String.format(strings.miniGameScoreFmt, score),
                                accent = game.accent,
                                highlighted = false,
                                modifier = Modifier.weight(1f),
                            )
                            HudStatPill(
                                text = bestValueText,
                                accent = game.accent,
                                highlighted = beatBestNow,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HudStatPill(
                                text = String.format(strings.miniGameLevelFmt, blocksLevel),
                                accent = game.accent,
                                highlighted = false,
                                modifier = Modifier.weight(1f),
                            )
                            HudStatPill(
                                text = String.format(strings.miniGameLinesFmt, blocksLines),
                                accent = game.accent,
                                highlighted = false,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                OriginMiniGame.BRICKS -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HudStatPill(
                            text = String.format(strings.miniGameScoreFmt, score),
                            accent = game.accent,
                            highlighted = false,
                            modifier = Modifier.weight(1f),
                        )
                        HudStatPill(
                            text = bestValueText,
                            accent = game.accent,
                            highlighted = beatBestNow,
                            modifier = Modifier.weight(1f),
                        )
                        HudStatPill(
                            text = String.format(strings.miniGameLivesFmt, bricksLives, bricksMaxLives),
                            accent = game.accent,
                            highlighted = false,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                OriginMiniGame.MINER -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HudStatPill(
                            text = "${score}s",
                            accent = game.accent,
                            highlighted = false,
                            modifier = Modifier.weight(1f),
                        )
                        HudStatPill(
                            text = bestValueText,
                            accent = game.accent,
                            highlighted = false,
                            modifier = Modifier.weight(1f),
                        )
                        HudStatPill(
                            text = String.format(strings.miniGameMinesFmt, minerMinesLeft),
                            accent = game.accent,
                            highlighted = false,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                OriginMiniGame.PAIRS -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HudStatPill(
                            text = String.format(strings.miniGameMovesFmt, score),
                            accent = game.accent,
                            highlighted = false,
                            modifier = Modifier.weight(1f),
                        )
                        HudStatPill(
                            text = bestValueText,
                            accent = game.accent,
                            highlighted = false,
                            modifier = Modifier.weight(1f),
                        )
                        HudStatPill(
                            text = String.format(strings.miniGamePairsProgressFmt, pairsMatched, pairsTotal),
                            accent = game.accent,
                            highlighted = false,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                OriginMiniGame.HANOI -> {
                    val optimal = (1 shl hanoiRings) - 1
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HudStatPill(
                            text = String.format(strings.miniGameMovesFmt, score),
                            accent = game.accent,
                            highlighted = false,
                            modifier = Modifier.weight(1f),
                        )
                        HudStatPill(
                            text = String.format(strings.miniGameOptimalFmt, optimal),
                            accent = game.accent,
                            highlighted = false,
                            modifier = Modifier.weight(1f),
                        )
                        HudStatPill(
                            text = bestValueText,
                            accent = game.accent,
                            highlighted = best > 0 && best == optimal,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                OriginMiniGame.SOLITAIRE -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HudStatPill(
                            text = String.format(strings.miniGameScoreFmt, score),
                            accent = game.accent,
                            highlighted = false,
                            modifier = Modifier.weight(1f),
                        )
                        HudStatPill(
                            text = bestValueText,
                            accent = game.accent,
                            highlighted = beatBestNow,
                            modifier = Modifier.weight(1f),
                        )
                        HudStatPill(
                            text = String.format(strings.miniGameMovesFmt, solitaireMoves),
                            accent = game.accent,
                            highlighted = false,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                OriginMiniGame.QUICK_MATH -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HudStatPill(
                            text = String.format(strings.miniGameScoreFmt, score),
                            accent = game.accent,
                            highlighted = false,
                            modifier = Modifier.weight(1f),
                        )
                        HudStatPill(
                            text = bestValueText,
                            accent = game.accent,
                            highlighted = beatBestNow,
                            modifier = Modifier.weight(1f),
                        )
                        HudStatPill(
                            text = String.format(strings.miniGameLevelFmt, quickMathStage),
                            accent = game.accent,
                            highlighted = false,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                else -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HudStatPill(
                            text = String.format(strings.miniGameScoreFmt, score),
                            accent = game.accent,
                            highlighted = false,
                            modifier = Modifier.weight(1f),
                        )
                        HudStatPill(
                            text = bestValueText,
                            accent = game.accent,
                            highlighted = beatBestNow,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Difficulty selector (2048, Bricks, Miner, Pairs) or Ring Count selector (Tower of Hanoi)
            if (game.supportsDifficulty) {
                val chipFontSize = if (game.difficulties.size >= 4) 11.5.sp else 12.sp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xEE141820))
                        .border(1.dp, game.accent.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (diff in game.difficulties) {
                        val sel = difficulty == diff
                        val chipText = if (game == OriginMiniGame.QUICK_MATH) {
                            "${diff.label(strings)} (${quickMathTimeSeconds(diff)}s)"
                        } else {
                            diff.label(strings)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (sel) game.accent else Color.Transparent)
                                .clickable {
                                    if (difficulty != diff) {
                                        difficulty = diff
                                        restartNonce++
                                    }
                                }
                                .padding(horizontal = 2.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            MiuixText(
                                text = chipText,
                                fontSize = chipFontSize,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                color = if (sel) Color.White else Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            } else if (game == OriginMiniGame.HANOI) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xEE141820))
                        .border(1.dp, game.accent.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (rings in 3..7) {
                        val sel = hanoiRings == rings
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (sel) game.accent else Color.Transparent)
                                .clickable {
                                    if (hanoiRings != rings) {
                                        hanoiRings = rings
                                        restartNonce++
                                    }
                                }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            MiuixText(
                                text = String.format(strings.miniGameRingsFmt, rings),
                                fontSize = 11.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                color = if (sel) Color.White else Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Main playfield container
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                when (game) {
                    OriginMiniGame.GAME_2048 -> Game2048Playfield(
                        difficulty = difficulty,
                        restartNonce = restartNonce,
                        onScoreChanged = ::updateLiveScore,
                        onGameOver = { recordFinalResult(it, isWin = false) },
                    )

                    OriginMiniGame.FLAPPY -> FlappyGamePlayfield(
                        paused = paused,
                        restartNonce = restartNonce,
                        onResume = { paused = false },
                        onRunningChanged = { running = it },
                        onScoreChanged = ::updateLiveScore,
                        onGameOver = { recordFinalResult(it, isWin = false) },
                    )

                    OriginMiniGame.SNAKE -> SnakeGamePlayfield(
                        paused = paused,
                        restartNonce = restartNonce,
                        onResume = { paused = false },
                        onRunningChanged = { running = it },
                        onScoreChanged = ::updateLiveScore,
                        onGameOver = { recordFinalResult(it, isWin = false) },
                    )

                    OriginMiniGame.DINO -> DinoGamePlayfield(
                        paused = paused,
                        restartNonce = restartNonce,
                        onResume = { paused = false },
                        onRunningChanged = { running = it },
                        onScoreChanged = ::updateLiveScore,
                        onGameOver = { recordFinalResult(it, isWin = false) },
                    )

                    OriginMiniGame.BLOCKS -> BlocksGamePlayfield(
                        paused = paused,
                        restartNonce = restartNonce,
                        onResume = { paused = false },
                        onRunningChanged = { running = it },
                        onStatsChanged = { s, lvl, lns ->
                            blocksLevel = lvl
                            blocksLines = lns
                            if (lvl > prevBlocksLevel) {
                                prevBlocksLevel = lvl
                                CompanionEventBus.emitMiniGame(game.id, MiniGameMoodEvent.MILESTONE, value = lvl)
                            }
                            updateLiveScore(s)
                        },
                        onGameOver = { recordFinalResult(it, isWin = false) },
                    )

                    OriginMiniGame.BRICKS -> BricksGamePlayfield(
                        difficulty = difficulty,
                        paused = paused,
                        restartNonce = restartNonce,
                        onResume = { paused = false },
                        onRunningChanged = { running = it },
                        onStatsChanged = { s, l, maxL ->
                            bricksLives = l
                            bricksMaxLives = maxL
                            if (l in 1 until prevBricksLives) {
                                CompanionEventBus.emitMiniGame(game.id, MiniGameMoodEvent.LIFE_LOST, value = l)
                            }
                            prevBricksLives = l
                            updateLiveScore(s)
                        },
                        onGameOver = { recordFinalResult(it, isWin = false) },
                    )

                    OriginMiniGame.MINER -> MinerGamePlayfield(
                        difficulty = difficulty,
                        flagMode = minerFlagMode,
                        restartNonce = restartNonce,
                        onStatsChanged = { sec, minesLeft ->
                            score = sec
                            minerMinesLeft = minesLeft
                        },
                        onWin = { recordFinalResult(it, isWin = true) },
                    )

                    OriginMiniGame.PAIRS -> PairsGamePlayfield(
                        difficulty = difficulty,
                        restartNonce = restartNonce,
                        onProgressChanged = { mv, mp, tot ->
                            score = mv
                            pairsMatched = mp
                            pairsTotal = tot
                            if (!announcedPairsHalf && tot > 0 && mp >= tot / 2 && mp < tot) {
                                announcedPairsHalf = true
                                CompanionEventBus.emitMiniGame(game.id, MiniGameMoodEvent.MILESTONE, value = mp)
                            }
                        },
                        onWin = { recordFinalResult(it, isWin = true) },
                    )

                    OriginMiniGame.HANOI -> HanoiGamePlayfield(
                        ringCount = hanoiRings,
                        restartNonce = restartNonce,
                        onMovesChanged = { score = it },
                        onWin = { recordFinalResult(it, isWin = true) },
                    )

                    OriginMiniGame.SOLITAIRE -> SolitaireGamePlayfield(
                        restartNonce = restartNonce,
                        undoNonce = solitaireUndoNonce,
                        hintNonce = solitaireHintNonce,
                        onStatsChanged = { s, mv, canUndo, canHint, hintActive ->
                            solitaireMoves = mv
                            solitaireCanUndo = canUndo
                            solitaireCanHint = canHint
                            solitaireHintActive = hintActive
                            updateLiveScore(s)
                        },
                        onWin = { recordFinalResult(it, isWin = true) },
                    )

                    OriginMiniGame.QUICK_MATH -> QuickMathPlayfield(
                        difficulty = difficulty,
                        paused = paused,
                        restartNonce = restartNonce,
                        onResume = { paused = false },
                        onRunningChanged = { running = it },
                        onStatsChanged = { s, stg ->
                            quickMathStage = stg
                            if (stg > prevQuickMathStage) {
                                prevQuickMathStage = stg
                                CompanionEventBus.emitMiniGame(game.id, MiniGameMoodEvent.MILESTONE, value = stg)
                            }
                            updateLiveScore(s)
                        },
                        onGameOver = { recordFinalResult(it, isWin = false) },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // High-contrast bottom action bar
            val compactBar = game == OriginMiniGame.SOLITAIRE
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (compactBar) 8.dp else 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (game.realTime) {
                    ArenaActionPill(
                        label = if (paused) "▷ ${strings.miniGameResume}" else "⏸ ${strings.miniGamePause}",
                        accent = game.accent,
                        active = paused,
                        enabled = running || paused,
                        onClick = {
                            val nextPaused = !paused
                            paused = nextPaused
                            if (nextPaused) {
                                CompanionEventBus.emitMiniGame(game.id, MiniGameMoodEvent.PAUSE)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                } else if (game == OriginMiniGame.MINER) {
                    ArenaActionPill(
                        label = "⚑ ${strings.miniGameFlagMode}",
                        accent = game.accent,
                        active = minerFlagMode,
                        enabled = true,
                        onClick = { minerFlagMode = !minerFlagMode },
                        modifier = Modifier.weight(1f),
                    )
                } else if (game == OriginMiniGame.SOLITAIRE) {
                    ArenaActionPill(
                        label = "↩ ${strings.miniGameUndo}",
                        accent = game.accent,
                        active = false,
                        enabled = solitaireCanUndo,
                        compact = true,
                        onClick = { solitaireUndoNonce++ },
                        modifier = Modifier.weight(1f),
                    )
                    ArenaActionPill(
                        label = "💡 ${strings.miniGameHint}",
                        accent = Color(0xFFE8A838),
                        active = solitaireHintActive,
                        enabled = solitaireCanHint,
                        compact = true,
                        onClick = { solitaireHintNonce++ },
                        modifier = Modifier.weight(1f),
                    )
                }

                ArenaActionPill(
                    label = "↻ ${strings.miniGameRestart}",
                    accent = game.accent,
                    active = false,
                    enabled = true,
                    compact = compactBar,
                    onClick = { triggerRestart() },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun HudStatPill(
    text: String,
    accent: Color,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
) {
    val bgColor = if (highlighted) Color(0xF025201A) else Color(0xEE181C24)
    val borderColor = if (highlighted) accent.copy(alpha = 0.72f) else accent.copy(alpha = 0.34f)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        MiuixText(
            text = text,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            color = if (highlighted) accent else Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ArenaActionPill(
    label: String,
    accent: Color,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val bg = when {
        active -> accent
        enabled -> Color(0xEE181C24)
        else -> Color(0xB8161920)
    }
    val border = when {
        active -> accent
        enabled -> accent.copy(alpha = 0.45f)
        else -> Color.White.copy(alpha = 0.14f)
    }
    val textColor = when {
        active -> Color.White
        enabled -> Color.White
        else -> Color.White.copy(alpha = 0.42f)
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (compact) 8.dp else 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        MiuixText(
            text = label,
            fontSize = if (compact) 13.sp else 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
