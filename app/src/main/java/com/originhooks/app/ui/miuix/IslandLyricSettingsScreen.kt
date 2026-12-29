package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.originTopBarColor
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
fun IslandLyricSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemUiScopeGranted: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    val isMusicWidgetScopeGranted = remember(service) {
        HookPreferences.getGrantedScopes(service).contains(FeatureRegistry.PKG_VIVO_MUSIC_WIDGET)
    }

    var showStrip by remember { mutableStateOf(HookPreferences.isLyricStripShowStrip(context, service)) }
    var playerLyrics by remember { mutableStateOf(HookPreferences.isPlayerLyricsSubEnabled(context, service)) }
    var onlineFetch by remember { mutableStateOf(HookPreferences.isLyricStripOnlineFetch(context, service)) }
    var dualLine by remember { mutableStateOf(HookPreferences.isLyricStripDualLine(context, service)) }
    var hideLandscape by remember { mutableStateOf(HookPreferences.isLyricStripHideLandscape(context, service)) }
    var opacity by remember { mutableIntStateOf(HookPreferences.getLyricStripOpacity(context, service)) }
    var fontSp by remember { mutableIntStateOf(HookPreferences.getLyricStripFontSp(context, service)) }
    var offsetYDp by remember { mutableIntStateOf(HookPreferences.getLyricStripOffsetYDp(context, service)) }
    var syncOffsetMs by remember { mutableIntStateOf(HookPreferences.getLyricStripSyncOffsetMs(context, service)) }
    var playerFontSp by remember { mutableIntStateOf(HookPreferences.getPlayerLyricsFontSp(context, service)) }

    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.featLyricStripTitle,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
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
                top = innerPadding.calculateTopPadding() + 12.dp,
                bottom = innerPadding.calculateBottomPadding() + 20.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featLyricStripTitle,
                        summary = strings.featLyricStripDesc,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = "System UI (com.android.systemui)",
                        value = if (isSystemUiScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemUiScopeGranted) activeGreen else warnAmber,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = "Origin Player (com.vivo.musicwidgetmix)",
                        value = if (isMusicWidgetScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isMusicWidgetScopeGranted) activeGreen else warnAmber,
                    )
                }
            }

            item {
                SmallTitle(text = strings.lyricModeSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.lyricShowStripTitle,
                        summary = strings.lyricShowStripDesc,
                        checked = showStrip,
                        onCheckedChange = { checked ->
                            showStrip = checked
                            HookPreferences.setLyricStripShowStrip(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.featPlayerLyricsTitle,
                        summary = strings.featPlayerLyricsDesc,
                        checked = playerLyrics,
                        onCheckedChange = { checked ->
                            playerLyrics = checked
                            HookPreferences.setPlayerLyricsSubEnabled(context, service, checked)
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.playerLyricsOptionsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SliderRow(
                        label = strings.playerLyricsFontTitle,
                        valueText = if (playerFontSp == 18) {
                            "${playerFontSp} sp (${strings.playerLyricsFontDefaultLabel})"
                        } else {
                            "${playerFontSp} sp"
                        },
                        value = playerFontSp.toFloat(),
                        range = 10f..28f,
                        onValueChange = { raw ->
                            val snapped = raw.roundToInt().coerceIn(10, 28)
                            if (snapped != playerFontSp) {
                                playerFontSp = snapped
                                HookPreferences.setPlayerLyricsFontSp(context, service, snapped)
                            }
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.lyricStripOptionsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.lyricStripOnlineTitle,
                        summary = strings.lyricStripOnlineDesc,
                        checked = onlineFetch,
                        onCheckedChange = { checked ->
                            onlineFetch = checked
                            HookPreferences.setLyricStripOnlineFetch(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.lyricStripDualLineTitle,
                        summary = strings.lyricStripDualLineDesc,
                        checked = dualLine,
                        onCheckedChange = { checked ->
                            dualLine = checked
                            HookPreferences.setLyricStripDualLine(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.lyricStripHideLandTitle,
                        summary = strings.lyricStripHideLandDesc,
                        checked = hideLandscape,
                        onCheckedChange = { checked ->
                            hideLandscape = checked
                            HookPreferences.setLyricStripHideLandscape(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SliderRow(
                        label = strings.lyricStripOpacityTitle,
                        valueText = "$opacity%",
                        value = opacity.toFloat(),
                        range = 20f..95f,
                        onValueChange = { raw ->
                            val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(20, 95)
                            if (snapped != opacity) {
                                opacity = snapped
                                HookPreferences.setLyricStripOpacity(context, service, snapped)
                            }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SliderRow(
                        label = strings.lyricStripFontTitle,
                        valueText = "${fontSp} sp",
                        value = fontSp.toFloat(),
                        range = 10f..16f,
                        onValueChange = { raw ->
                            val snapped = raw.roundToInt().coerceIn(10, 16)
                            if (snapped != fontSp) {
                                fontSp = snapped
                                HookPreferences.setLyricStripFontSp(context, service, snapped)
                            }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SliderRow(
                        label = strings.lyricStripOffsetYTitle,
                        valueText = "${if (offsetYDp >= 0) "+" else ""}${offsetYDp} dp",
                        value = offsetYDp.toFloat(),
                        range = -12f..36f,
                        onValueChange = { raw ->
                            val snapped = raw.roundToInt().coerceIn(-12, 36)
                            if (snapped != offsetYDp) {
                                offsetYDp = snapped
                                HookPreferences.setLyricStripOffsetYDp(context, service, snapped)
                            }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SliderRow(
                        label = strings.lyricStripSyncOffsetTitle,
                        valueText = "${if (syncOffsetMs >= 0) "+" else ""}${syncOffsetMs} ms",
                        value = syncOffsetMs.toFloat(),
                        range = -2000f..2000f,
                        onValueChange = { raw ->
                            val snapped = ((raw / 100f).roundToInt() * 100).coerceIn(-2000, 2000)
                            if (snapped != syncOffsetMs) {
                                syncOffsetMs = snapped
                                HookPreferences.setLyricStripSyncOffsetMs(context, service, snapped)
                            }
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.lyricStripNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}
