package com.originhooks.app.ui.home

import android.graphics.Bitmap
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.BuildConfig
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.OriginHooksUiState
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.miuix.readOriginSystemProp
import com.originhooks.app.ui.theme.originTopBarColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun SetupCardScreen(
    state: OriginHooksUiState,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    val isBypassEnabled = remember(state.features) {
        state.features.firstOrNull { it.feature.id == FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE }?.isEnabled == true
    }
    val telemetry = rememberLiveDeviceTelemetry(isAutoBypassEnabled = isBypassEnabled)
    val impact = rememberImpactSnapshot()
    val mood = remember(state.isLsposedActive, telemetry) {
        resolveCompanionMood(state.isLsposedActive, telemetry)
    }

    val originOsVersion = remember {
        readOriginSystemProp("ro.vivo.os.build.display.id")
            .ifBlank {
                val osName = readOriginSystemProp("ro.vivo.os.name")
                val osVer = readOriginSystemProp("ro.vivo.os.version")
                listOf(osName, osVer).filter { it.isNotBlank() }.joinToString(" ")
            }
            .ifBlank { "OriginOS" }
    }

    var selectedTheme by remember { mutableStateOf(SetupCardTheme.ORIGIN_DARK) }
    var customHeadline by remember {
        mutableStateOf(
            state.settings.customHomeTitle.ifBlank { strings.setupCardCustomTitleHint },
        )
    }
    var includeMascot by remember { mutableStateOf(state.settings.showHeroMascot) }
    var includeFeatures by remember { mutableStateOf(true) }
    var includeStats by remember { mutableStateOf(true) }
    var busyExport by remember { mutableStateOf(false) }

    val enabledFeatures = remember(state.features) {
        state.features.filter { it.isEnabled }
    }
    val priorityIndex = remember {
        SETUP_CARD_SIGNATURE_PRIORITY.withIndex().associate { (i, id) -> id to i }
    }
    val sortedHighlights = remember(enabledFeatures, strings) {
        enabledFeatures
            .sortedBy { priorityIndex[it.feature.id] ?: Int.MAX_VALUE }
            .map { it.feature.titleProvider(strings) }
    }
    val maxHighlightChips = if (includeStats) 8 else 12
    val visibleHighlights = sortedHighlights.take(maxHighlightChips)
    val remainingCount = (sortedHighlights.size - visibleHighlights.size).coerceAtLeast(0)

    val cardData = remember(
        customHeadline,
        selectedTheme,
        includeMascot,
        includeFeatures,
        includeStats,
        state.isLsposedActive,
        state.frameworkBanner,
        state.features,
        state.settings.heroMascotStyle,
        mood,
        impact,
        strings,
    ) {
        SetupCardData(
            headline = customHeadline.ifBlank { strings.setupCardCustomTitleHint },
            deviceModel = "${Build.MODEL} · ${Build.PRODUCT}",
            originOsVersion = originOsVersion,
            androidVersion = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            appVersion = BuildConfig.VERSION_NAME,
            frameworkBanner = state.frameworkBanner.ifEmpty { "LSPosed" },
            isLsposedActive = state.isLsposedActive,
            enabledCount = enabledFeatures.size,
            confirmedCount = state.features.count { it.isHookConfirmed },
            totalCount = state.features.size,
            highlightFeatures = visibleHighlights,
            remainingFeatureCount = remainingCount,
            mascotStyle = state.settings.heroMascotStyle,
            companionMood = mood,
            theme = selectedTheme,
            includeMascot = includeMascot,
            includeFeatures = includeFeatures,
            includeImpactStats = includeStats,
            impactTodayTotal = impact.todayEventTotal,
            impactAllTimeTotal = impact.allTimeEventTotal,
            bypassDurationText = formatDurationMinutes(impact.totalBypassMinutes, strings),
            labelHooksActive = strings.setupCardHooksActiveLabel,
            labelVerified = strings.impactHookActiveTag.uppercase(),
            labelFramework = "LSPosed",
            labelHighlights = strings.setupCardHighlightsLabel,
            labelImpact = strings.setupCardImpactLabel,
            labelToday = strings.impactTodayLabel,
            labelTotal = strings.impactAllTimeLabel,
            labelBypass = strings.liveStateBypass,
            labelMoreFmt = strings.setupCardMoreFmt,
            statusActiveText = "ACTIVE",
            statusStandbyText = "STANDBY",
        )
    }

    val ellenBitmap = remember(context) {
        loadEllenCompanionBitmap(context)
    }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(cardData, ellenBitmap) {
        previewBitmap = withContext(Dispatchers.Default) {
            renderSetupCardBitmap(cardData, width = 720, height = 986, ellenBitmap = ellenBitmap)
        }
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.setupCardScreenTitle,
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
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = paddingValues.calculateTopPadding() + 8.dp,
                bottom = paddingValues.calculateBottomPadding() + 28.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Live WYSIWYG Preview Card
            item(key = "setup_card_preview") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.86f)
                            .aspectRatio(1080f / 1480f)
                            .clip(RoundedCornerShape(22.dp))
                            .border(
                                width = 1.dp,
                                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(22.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        val bmp = previewBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = strings.setupCardScreenTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = strings.setupCardPreviewHint,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }

            // 2. Quick Save / Share Buttons right below preview
            item(key = "setup_card_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextButton(
                        text = strings.setupCardSaveBtn,
                        enabled = !busyExport,
                        onClick = {
                            if (busyExport) return@TextButton
                            busyExport = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    val hiRes = renderSetupCardBitmap(
                                        cardData,
                                        width = 1080,
                                        height = 1480,
                                        ellenBitmap = ellenBitmap,
                                    )
                                    try {
                                        saveSetupCardPng(context, hiRes)
                                    } finally {
                                        hiRes.recycle()
                                    }
                                }
                                busyExport = false
                                val msg = res.fold(
                                    onSuccess = { path -> String.format(strings.setupCardSavedFmt, path) },
                                    onFailure = { strings.setupCardSaveFailed },
                                )
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = strings.setupCardShareBtn,
                        enabled = !busyExport,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            if (busyExport) return@TextButton
                            busyExport = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    val hiRes = renderSetupCardBitmap(
                                        cardData,
                                        width = 1080,
                                        height = 1480,
                                        ellenBitmap = ellenBitmap,
                                    )
                                    try {
                                        shareSetupCardPng(context, hiRes, strings.setupCardShareTitle)
                                    } finally {
                                        hiRes.recycle()
                                    }
                                }
                                busyExport = false
                                if (res.isFailure) {
                                    Toast.makeText(context, strings.setupCardSaveFailed, Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // 3. Theme Selector
            item(key = "setup_card_theme_title") {
                SmallTitle(text = strings.setupCardThemeSection)
            }
            item(key = "setup_card_themes") {
                val themeOptions = listOf(
                    Triple(SetupCardTheme.ORIGIN_DARK, strings.setupCardThemeDark, listOf(Color(0xFF0A101D), Color(0xFF10B981))),
                    Triple(SetupCardTheme.CLEAN_LIGHT, strings.setupCardThemeLight, listOf(Color(0xFFF5F8FD), Color(0xFF3B82F6))),
                    Triple(SetupCardTheme.CYBER_NEON, strings.setupCardThemeNeon, listOf(Color(0xFF12081F), Color(0xFFFF2E63))),
                    Triple(SetupCardTheme.AURORA_GLASS, strings.setupCardThemeAurora, listOf(Color(0xFF1E1B4B), Color(0xFF2DD4BF))),
                )
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for ((theme, label, colors) in themeOptions) {
                            val selected = selectedTheme == theme
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (selected) {
                                            MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        } else {
                                            Color.Transparent
                                        },
                                    )
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) {
                                            MiuixTheme.colorScheme.primary
                                        } else {
                                            MiuixTheme.colorScheme.outline.copy(alpha = 0.22f)
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                    )
                                    .clickable { selectedTheme = theme }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(Brush.linearGradient(colors))
                                        .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape),
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // 4. Customize Options
            item(key = "setup_card_opts_title") {
                SmallTitle(text = strings.setupCardOptionsSection)
            }
            item(key = "setup_card_opts") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Text(
                                text = strings.setupCardCustomTitleLabel,
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f))
                                    .border(
                                        1.dp,
                                        MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                                        RoundedCornerShape(12.dp),
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                if (customHeadline.isEmpty()) {
                                    Text(
                                        text = strings.setupCardCustomTitleHint,
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.7f),
                                    )
                                }
                                BasicTextField(
                                    value = customHeadline,
                                    onValueChange = { customHeadline = it.take(36) },
                                    singleLine = true,
                                    textStyle = MiuixTheme.textStyles.body2.copy(
                                        color = MiuixTheme.colorScheme.onSurface,
                                    ),
                                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.setupCardIncludeMascotTitle,
                            checked = includeMascot,
                            onCheckedChange = { includeMascot = it },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.setupCardIncludeFeaturesTitle,
                            checked = includeFeatures,
                            onCheckedChange = { includeFeatures = it },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.setupCardIncludeStatsTitle,
                            checked = includeStats,
                            onCheckedChange = { includeStats = it },
                        )
                    }
                }
            }
        }
    }
}
