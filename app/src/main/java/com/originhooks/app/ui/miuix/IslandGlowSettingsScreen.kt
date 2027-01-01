package com.originhooks.app.ui.miuix

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.originTopBarColor
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

private val ISLAND_GLOW_PRESETS = listOf(
    "#38BDF8",
    "#A855F7",
    "#34D399",
    "#FF4D6D",
    "#FBBF24",
    "#FFFFFF",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IslandGlowSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemUiScopeGranted: Boolean,
    isSystemUiPluginScopeGranted: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    // Edge Glow
    var style by remember { mutableStateOf(HookPreferences.getIslandGlowStyle(context, service)) }
    var colorMode by remember { mutableStateOf(HookPreferences.getIslandGlowColorMode(context, service)) }
    var colorHex by remember { mutableStateOf(HookPreferences.getIslandGlowColorHex(context, service)) }
    var widthDp by remember { mutableIntStateOf(HookPreferences.getIslandGlowWidthDp(context, service)) }
    var intensity by remember { mutableIntStateOf(HookPreferences.getIslandGlowIntensity(context, service)) }
    var speed by remember { mutableIntStateOf(HookPreferences.getIslandGlowSpeed(context, service)) }
    var glowExpanded by remember { mutableStateOf(HookPreferences.isIslandGlowExpanded(context, service)) }

    // Aura / Spot Glow
    var spotStyle by remember { mutableIntStateOf(HookPreferences.getIslandSpotStyle(context, service)) }
    var spotSize by remember { mutableIntStateOf(HookPreferences.getIslandSpotSize(context, service)) }
    var spotSpeed by remember { mutableIntStateOf(HookPreferences.getIslandSpotSpeed(context, service)) }
    var spotAlpha by remember { mutableIntStateOf(HookPreferences.getIslandSpotAlpha(context, service)) }
    var spotOnlyMusic by remember { mutableStateOf(HookPreferences.isIslandSpotOnlyMusic(context, service)) }
    var spotExpanded by remember { mutableStateOf(HookPreferences.isIslandSpotExpanded(context, service)) }

    // Progress Ring
    var ringStyle by remember { mutableIntStateOf(HookPreferences.getIslandRingStyle(context, service)) }
    var ringThickness by remember { mutableIntStateOf(HookPreferences.getIslandRingThickness(context, service)) }

    // Expanded Island Custom Background
    var expandedBgEnabled by remember { mutableStateOf(HookPreferences.isIslandExpandedBgEnabled(context, service)) }
    var expandedBgAlpha by remember { mutableIntStateOf(HookPreferences.getIslandExpandedBgAlpha(context, service)) }
    var bgPreviewBmp by remember {
        mutableStateOf<Bitmap?>(
            runCatching {
                val f = File(context.filesDir, HookPreferences.ISLAND_EXPANDED_BG_FILE)
                if (f.exists() && f.length() > 0L) BitmapFactory.decodeFile(f.absolutePath) else null
            }.getOrNull(),
        )
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching
            val decoded = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return@runCatching
            val maxDim = 960f
            val finalBmp = if (decoded.width > maxDim || decoded.height > maxDim) {
                val sc = min(maxDim / decoded.width, maxDim / decoded.height)
                val scaled = Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * sc).roundToInt().coerceAtLeast(1),
                    (decoded.height * sc).roundToInt().coerceAtLeast(1),
                    true,
                )
                if (scaled !== decoded) decoded.recycle()
                scaled
            } else {
                decoded
            }
            val bos = ByteArrayOutputStream()
            finalBmp.compress(Bitmap.CompressFormat.PNG, 95, bos)
            val pngBytes = bos.toByteArray()
            HookPreferences.saveIslandExpandedBgBytes(context, service, pngBytes)
            bgPreviewBmp = finalBmp
            expandedBgEnabled = true
            Toast.makeText(context, strings.islandBgSavedToast, Toast.LENGTH_SHORT).show()
        }
    }

    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)
    val isClassicEdgeStyle = style == HookPreferences.ISLAND_GLOW_STYLE_BREATHING ||
        style == HookPreferences.ISLAND_GLOW_STYLE_FLOWING ||
        style == HookPreferences.ISLAND_GLOW_STYLE_STATIC ||
        style == HookPreferences.ISLAND_GLOW_STYLE_GYRO_GLASS

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.featIslandGlowTitle,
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
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 0. Status
            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SimpleStatusRow(
                        label = strings.privacyStateLabel,
                        value = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        color = if (isFeatureEnabled) activeGreen else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = "System UI (com.android.systemui)",
                        value = if (isSystemUiScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemUiScopeGranted) activeGreen else warnAmber,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = "SystemUI Plugin (com.vivo.systemuiplugin)",
                        value = if (isSystemUiPluginScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemUiPluginScopeGranted) activeGreen else warnAmber,
                    )
                }
            }

            // 1. Edge Glow Border (Classic + 8 NeOrigin Styles)
            item {
                SmallTitle(text = strings.islandGlowStyleSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        val edgeStyles = listOf(
                            HookPreferences.ISLAND_GLOW_STYLE_OFF to strings.islandEdgeStyleOff,
                            HookPreferences.ISLAND_GLOW_STYLE_BREATHING to strings.islandGlowStyleBreathing,
                            HookPreferences.ISLAND_GLOW_STYLE_FLOWING to strings.islandGlowStyleFlowing,
                            HookPreferences.ISLAND_GLOW_STYLE_STATIC to strings.islandGlowStyleStatic,
                            HookPreferences.ISLAND_GLOW_STYLE_RAINBOW to strings.islandEdgeStyleRainbow,
                            HookPreferences.ISLAND_GLOW_STYLE_COMET to strings.islandEdgeStyleComet,
                            HookPreferences.ISLAND_GLOW_STYLE_NEON to strings.islandEdgeStyleNeon,
                            HookPreferences.ISLAND_GLOW_STYLE_PULSE to strings.islandEdgeStylePulse,
                            HookPreferences.ISLAND_GLOW_STYLE_AURORA to strings.islandEdgeStyleAurora,
                            HookPreferences.ISLAND_GLOW_STYLE_MUSIC_BEAT to strings.islandEdgeStyleMusicBeat,
                            HookPreferences.ISLAND_GLOW_STYLE_DUAL_COMETS to strings.islandEdgeStyleDualComets,
                            HookPreferences.ISLAND_GLOW_STYLE_PRISM_CRYSTAL to strings.islandEdgeStylePrismCrystal,
                            HookPreferences.ISLAND_GLOW_STYLE_GYRO_GLASS to strings.islandEdgeStyleGyroGlass,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            for ((key, label) in edgeStyles) {
                                SelectableChip(
                                    label = label,
                                    selected = style == key,
                                    onClick = {
                                        style = key
                                        HookPreferences.setIslandGlowStyle(context, service, key)
                                    },
                                )
                            }
                        }

                        if (isClassicEdgeStyle) {
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = strings.islandGlowColorModeTitle,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val modes = listOf(
                                    HookPreferences.ISLAND_GLOW_COLOR_AUTO to strings.islandGlowColorAuto,
                                    HookPreferences.ISLAND_GLOW_COLOR_RGB to "RGB",
                                    HookPreferences.ISLAND_GLOW_COLOR_CUSTOM to strings.islandGlowColorCustom,
                                )
                                for ((key, label) in modes) {
                                    SegmentedChip(
                                        label = label,
                                        selected = colorMode == key,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            colorMode = key
                                            HookPreferences.setIslandGlowColorMode(context, service, key)
                                        },
                                    )
                                }
                            }

                            if (colorMode == HookPreferences.ISLAND_GLOW_COLOR_CUSTOM) {
                                Spacer(Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    for (preset in ISLAND_GLOW_PRESETS) {
                                        val selected = colorHex.equals(preset, ignoreCase = true)
                                        val c = Color(AndroidColor.parseColor(preset))
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(c)
                                                .border(
                                                    width = if (selected) 3.dp else 1.dp,
                                                    color = if (selected) MiuixTheme.colorScheme.primary
                                                    else MiuixTheme.colorScheme.outline.copy(alpha = 0.4f),
                                                    shape = CircleShape,
                                                )
                                                .clickable {
                                                    colorHex = preset
                                                    HookPreferences.setIslandGlowColorHex(context, service, preset)
                                                },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (style != HookPreferences.ISLAND_GLOW_STYLE_OFF) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SliderRow(
                            label = strings.islandGlowWidthTitle,
                            valueText = "${widthDp} dp",
                            value = widthDp.toFloat(),
                            range = 1f..5f,
                            onValueChange = { raw ->
                                val snapped = raw.roundToInt().coerceIn(1, 5)
                                if (snapped != widthDp) {
                                    widthDp = snapped
                                    HookPreferences.setIslandGlowWidthDp(context, service, snapped)
                                }
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SliderRow(
                            label = strings.islandGlowIntensityTitle,
                            valueText = "$intensity%",
                            value = intensity.toFloat(),
                            range = 20f..100f,
                            onValueChange = { raw ->
                                val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(20, 100)
                                if (snapped != intensity) {
                                    intensity = snapped
                                    HookPreferences.setIslandGlowIntensity(context, service, snapped)
                                }
                            },
                        )
                        if (style != HookPreferences.ISLAND_GLOW_STYLE_STATIC) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            SliderRow(
                                label = strings.islandGlowSpeedTitle,
                                valueText = "$speed/10",
                                value = speed.toFloat(),
                                range = 1f..10f,
                                onValueChange = { raw ->
                                    val snapped = raw.roundToInt().coerceIn(1, 10)
                                    if (snapped != speed) {
                                        speed = snapped
                                        HookPreferences.setIslandGlowSpeed(context, service, snapped)
                                    }
                                },
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.islandGlowExpandedTitle,
                            summary = strings.islandGlowExpandedDesc,
                            checked = glowExpanded,
                            onCheckedChange = { checked ->
                                glowExpanded = checked
                                HookPreferences.setIslandGlowExpanded(context, service, checked)
                            },
                        )
                    }
                }
            }

            // 2. Dynamic Island Aura / Spot Glow (13 NeOrigin Effects)
            item {
                SmallTitle(text = strings.islandSpotSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        val spotStyles = listOf(
                            0 to strings.islandEdgeStyleOff,
                            1 to strings.islandSpotAurora,
                            2 to strings.islandSpotSunset,
                            3 to strings.islandSpotNebula,
                            4 to strings.islandSpotOpal,
                            5 to strings.islandSpotMusicGlow,
                            6 to strings.islandSpotPrismMist,
                            7 to strings.islandSpotLiquidWave,
                            8 to strings.islandSpotMusicWave,
                            9 to strings.islandSpotStardust,
                            10 to strings.islandSpotLaserBeam,
                            11 to strings.islandSpotAuroraCurtains,
                            12 to strings.islandSpotHoloPrism,
                            13 to strings.islandSpotSolarFlare,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            for ((id, label) in spotStyles) {
                                SelectableChip(
                                    label = label,
                                    selected = spotStyle == id,
                                    onClick = {
                                        spotStyle = id
                                        HookPreferences.setIslandSpotStyle(context, service, id)
                                    },
                                )
                            }
                        }

                        if (spotStyle > 0) {
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = strings.islandSpotSizeTitle,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(
                                    0 to strings.islandSizeCompact,
                                    1 to strings.islandSizeMedium,
                                    2 to strings.islandSizeLarge,
                                ).forEach { (id, label) ->
                                    SegmentedChip(
                                        label = label,
                                        selected = spotSize == id,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            spotSize = id
                                            HookPreferences.setIslandSpotSize(context, service, id)
                                        },
                                    )
                                }
                            }

                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = strings.islandSpotSpeedTitle,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(
                                    0 to strings.islandSpeedSlow,
                                    1 to strings.islandSpeedNormal,
                                    2 to strings.islandSpeedFast,
                                ).forEach { (id, label) ->
                                    SegmentedChip(
                                        label = label,
                                        selected = spotSpeed == id,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            spotSpeed = id
                                            HookPreferences.setIslandSpotSpeed(context, service, id)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    if (spotStyle > 0) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SliderRow(
                            label = strings.islandSpotAlphaTitle,
                            valueText = "$spotAlpha%",
                            value = spotAlpha.toFloat(),
                            range = 10f..100f,
                            onValueChange = { raw ->
                                val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(10, 100)
                                if (snapped != spotAlpha) {
                                    spotAlpha = snapped
                                    HookPreferences.setIslandSpotAlpha(context, service, snapped)
                                }
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.islandSpotOnlyMusicTitle,
                            summary = strings.islandSpotOnlyMusicDesc,
                            checked = spotOnlyMusic,
                            onCheckedChange = { checked ->
                                spotOnlyMusic = checked
                                HookPreferences.setIslandSpotOnlyMusic(context, service, checked)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.islandSpotExpandedTitle,
                            summary = strings.islandSpotExpandedDesc,
                            checked = spotExpanded,
                            onCheckedChange = { checked ->
                                spotExpanded = checked
                                HookPreferences.setIslandSpotExpanded(context, service, checked)
                            },
                        )
                    }
                }
            }

            // 3. Progress Ring Customization
            item {
                SmallTitle(text = strings.islandRingSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        val ringStyles = listOf(
                            0 to strings.islandRingDefault,
                            1 to strings.islandEdgeStyleRainbow,
                            2 to strings.islandEdgeStyleComet,
                            3 to strings.islandEdgeStyleNeon,
                            4 to strings.islandEdgeStylePulse,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            for ((id, label) in ringStyles) {
                                SelectableChip(
                                    label = label,
                                    selected = ringStyle == id,
                                    onClick = {
                                        ringStyle = id
                                        HookPreferences.setIslandRingStyle(context, service, id)
                                    },
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = strings.islandRingThicknessTitle,
                            style = MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                1 to strings.islandRingThin,
                                0 to strings.islandRingNormal,
                                2 to strings.islandRingThick,
                            ).forEach { (id, label) ->
                                SegmentedChip(
                                    label = label,
                                    selected = ringThickness == id,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        ringThickness = id
                                        HookPreferences.setIslandRingThickness(context, service, id)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // 4. Expanded Island Custom Background
            item {
                SmallTitle(text = strings.islandBgSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.islandBgEnableTitle,
                        summary = strings.islandBgEnableDesc,
                        checked = expandedBgEnabled,
                        onCheckedChange = { checked ->
                            expandedBgEnabled = checked
                            HookPreferences.setIslandExpandedBgEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color(0xFF101216)),
                            contentAlignment = Alignment.Center,
                        ) {
                            bgPreviewBmp?.let { bmp ->
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    alpha = expandedBgAlpha / 100f,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            ) {
                                Text(
                                    text = if (bgPreviewBmp != null) "Origin Island — Expanded Preview"
                                    else strings.islandBgNoImage,
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                text = strings.islandBgPickBtn,
                                onClick = { imagePicker.launch("image/*") },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = strings.islandBgResetBtn,
                                onClick = {
                                    HookPreferences.saveIslandExpandedBgBytes(context, service, null)
                                    bgPreviewBmp = null
                                    expandedBgEnabled = false
                                    Toast.makeText(context, strings.islandBgResetToast, Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SliderRow(
                        label = strings.islandBgAlphaTitle,
                        valueText = "$expandedBgAlpha%",
                        value = expandedBgAlpha.toFloat(),
                        range = 10f..100f,
                        onValueChange = { raw ->
                            val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(10, 100)
                            if (snapped != expandedBgAlpha) {
                                expandedBgAlpha = snapped
                                HookPreferences.setIslandExpandedBgAlpha(context, service, snapped)
                            }
                        },
                    )
                }
            }

            // 5. Note
            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.islandGlowNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.surfaceVariant,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) MiuixTheme.colorScheme.onPrimary
            else MiuixTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun SegmentedChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.surfaceVariant,
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) MiuixTheme.colorScheme.onPrimary
            else MiuixTheme.colorScheme.onSurface,
        )
    }
}

@Composable
internal fun SliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = valueText,
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(8.dp))
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
        )
    }
}
