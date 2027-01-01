package com.originhooks.app.ui.miuix

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.originhooks.app.fingerprinticon.FingerprintIconConfig
import com.originhooks.app.fingerprinticon.FingerprintIconRenderer
import com.originhooks.app.fingerprinticon.FingerprintIconStorage
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.touchdot.TouchDotBgRemover
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.OverlayDialog
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.originTopBarColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun FingerprintIconSettingsScreen(
    isFeatureEnabled: Boolean,
    isFingerprintUiScopeGranted: Boolean,
    isSystemUiScopeGranted: Boolean,
    onForceStop: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    BackHandler(onBack = onBack)

    var config by remember { mutableStateOf(FingerprintIconStorage.loadConfig(context)) }
    var rawMediaBytes by remember { mutableStateOf<ByteArray?>(null) }
    var sourceFrames by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var previewFrames by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var previewAodMode by remember { mutableStateOf(false) }
    var showBgSeedDialog by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val loadedCfg = FingerprintIconStorage.loadConfig(context)
            val bytes = FingerprintIconStorage.loadRawMediaBytes(context, loadedCfg)
            val decoded = FingerprintIconStorage.decodeSourceFrames(bytes)
            withContext(Dispatchers.Main) {
                config = loadedCfg
                rawMediaBytes = bytes
                sourceFrames = decoded?.first?.toList().orEmpty()
            }
        }
    }

    LaunchedEffect(config, sourceFrames, previewAodMode) {
        if (sourceFrames.isEmpty()) {
            previewFrames = emptyList()
            return@LaunchedEffect
        }
        if (previewAodMode && config.aodMode == FingerprintIconConfig.AOD_STOCK) {
            previewFrames = emptyList()
            return@LaunchedEffect
        }
        val densityVal = density.density
        val px = (config.sizeDp * densityVal).roundToInt().coerceAtLeast(32)
        val cfgSnap = config
        val forAod = previewAodMode
        val rendered = withContext(Dispatchers.Default) {
            if (forAod) {
                val f0 = sourceFrames.firstOrNull()
                if (f0 != null && !f0.isRecycled) {
                    listOfNotNull(
                        FingerprintIconRenderer.applyEffects(f0, px, densityVal, cfgSnap, forAod = true),
                    )
                } else {
                    emptyList()
                }
            } else {
                sourceFrames.mapNotNull { frame ->
                    if (frame.isRecycled) {
                        null
                    } else {
                        FingerprintIconRenderer.applyEffects(frame, px, densityVal, cfgSnap, forAod = false)
                    }
                }
            }
        }
        previewFrames = rendered
    }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val (normBytes, isAnimatedGif) = FingerprintIconStorage.normalizePickedUri(context, uri)
                        ?: return@runCatching null
                    val decoded = FingerprintIconStorage.decodeSourceFrames(normBytes)
                        ?: return@runCatching null
                    Triple(normBytes, decoded, isAnimatedGif)
                }.getOrNull()
            }
            if (result == null) {
                Toast.makeText(context, strings.tdPickFailedToast, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val (normBytes, decoded, isAnimatedGif) = result
            rawMediaBytes = normBytes
            sourceFrames = decoded.first.toList()
            config = config.copy(
                presetId = FingerprintIconConfig.PRESET_CUSTOM,
                isGif = isAnimatedGif,
                gifDelayMs = if (isAnimatedGif) {
                    decoded.second.coerceIn(70, 350)
                } else {
                    FingerprintIconConfig.DEFAULT_GIF_DELAY_MS
                },
                cropScale = 1.0f,
                cropOffsetX = 0.0f,
                cropOffsetY = 0.0f,
                rotationDeg = 0,
                flipHorizontal = false,
                bgExtraSeeds = "",
            )
        }
    }

    fun selectPreset(presetId: Int, color: Int = config.accentColor) {
        scope.launch {
            val (png, bmp) = withContext(Dispatchers.Default) {
                val b = FingerprintIconRenderer.createPresetBitmap(presetId, 256, color)
                    ?: FingerprintIconRenderer.createPresetBitmap(
                        FingerprintIconConfig.PRESET_CYBER_RING,
                        256,
                        color,
                    )!!
                FingerprintIconRenderer.encodePng(b) to b
            }
            rawMediaBytes = png
            sourceFrames = listOf(bmp)
            config = config.copy(
                presetId = presetId,
                accentColor = color,
                isGif = false,
                removeBg = false,
                bgExtraSeeds = "",
                tintEnabled = false,
                cropScale = 1.0f,
                cropOffsetX = 0.0f,
                cropOffsetY = 0.0f,
                rotationDeg = 0,
                flipHorizontal = false,
            )
        }
    }

    fun resetAll() {
        val def = FingerprintIconConfig()
        config = def
        selectPreset(def.presetId, def.accentColor)
    }

    fun applyConfig() {
        if (isSaving) return
        isSaving = true
        val cfgSnap = config
        val bytesSnap = rawMediaBytes
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                FingerprintIconStorage.saveAndNotify(context, cfgSnap, bytesSnap)
            }
            config = saved
            isSaving = false
            Toast.makeText(context, strings.appliedToast, Toast.LENGTH_SHORT).show()
        }
    }

    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.fpIconEditorTitle,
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
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiuixTheme.colorScheme.surface)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    text = strings.reset,
                    onClick = { resetAll() },
                    enabled = !isSaving,
                    modifier = Modifier.weight(0.34f),
                )
                TextButton(
                    text = strings.applyNow,
                    onClick = { applyConfig() },
                    enabled = !isSaving,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(0.66f),
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
        ) {
            // 1. Pinned Live Lockscreen / AOD Preview Stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiuixTheme.colorScheme.background)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    FpIconPreviewStage(
                        frames = previewFrames,
                        gifDelayMs = config.gifDelayMs,
                        isAodPreview = previewAodMode,
                        isAodStock = previewAodMode && config.aodMode == FingerprintIconConfig.AOD_STOCK,
                        offsetXdp = config.posOffsetXdp,
                        offsetYdp = config.posOffsetYdp,
                        lockLabel = strings.fpIconPreviewLock,
                        aodLabel = strings.fpIconPreviewAod,
                        aodStockHint = strings.fpIconPreviewAodStockHint,
                        meta = buildString {
                            append("${config.sizeDp} dp")
                            if (previewAodMode) {
                                append(" • AOD ${config.aodAlpha}%")
                            } else {
                                append(" • ${config.lockscreenAlpha}%")
                            }
                            if (config.isGif && !previewAodMode && previewFrames.size > 1) {
                                append(" • GIF (${previewFrames.size}f)")
                            }
                            if (config.glowEnabled) append(" • Glow")
                            if (config.borderEnabled) append(" • Border")
                        },
                        onSelectAodPreview = { previewAodMode = it },
                    )
                }
            }
            HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding = PaddingValues(
                    top = 8.dp,
                    bottom = innerPadding.calculateBottomPadding() + 16.dp,
                    start = 12.dp,
                    end = 12.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 2. Scope Status + Force Stop FingerprintUI
                item {
                    SmallTitle(text = strings.fpIconStatusSection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "FingerprintUI (${FeatureRegistry.PKG_VIVO_FINGERPRINTUI})",
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = if (isFingerprintUiScopeGranted) {
                                        strings.bgNetScopeReady
                                    } else {
                                        strings.bgNetScopeMissing
                                    },
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isFingerprintUiScopeGranted) activeGreen else warnAmber,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "System UI (${FeatureRegistry.PKG_SYSTEMUI})",
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = if (isSystemUiScopeGranted) {
                                        strings.bgNetScopeReady
                                    } else {
                                        strings.bgNetScopeMissing
                                    },
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isSystemUiScopeGranted) activeGreen else warnAmber,
                                )
                            }
                            if (!isFeatureEnabled || !isFingerprintUiScopeGranted || (config.applyBiometricPrompt && !isSystemUiScopeGranted)) {
                                Text(
                                    text = strings.fpIconScopeNote,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            TextButton(
                                text = strings.fpIconForceStopBtn,
                                onClick = {
                                    onForceStop(listOf(FeatureRegistry.PKG_VIVO_FINGERPRINTUI))
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                // 3. Source: Pick Custom Image/GIF + 6 Vector Presets + Accent/Tint Color
                item {
                    SmallTitle(text = strings.fpIconSourceSection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            TextButton(
                                text = strings.fpIconPickMediaBtn,
                                onClick = {
                                    mediaPicker.launch(
                                        arrayOf("image/png", "image/webp", "image/jpeg", "image/gif", "image/*"),
                                    )
                                },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                modifier = Modifier.fillMaxWidth(),
                            )

                            Spacer(Modifier.height(12.dp))

                            val presets = listOf(
                                FingerprintIconConfig.PRESET_CYBER_RING to strings.fpIconPresetCyber,
                                FingerprintIconConfig.PRESET_BIOMETRIC_CORE to strings.fpIconPresetBio,
                                FingerprintIconConfig.PRESET_ENERGY_ORB to strings.fpIconPresetOrb,
                                FingerprintIconConfig.PRESET_STAR_HALO to strings.fpIconPresetStar,
                                FingerprintIconConfig.PRESET_HEART_GLOW to strings.fpIconPresetHeart,
                                FingerprintIconConfig.PRESET_HEX_SHIELD to strings.fpIconPresetHex,
                            )
                            FpChipRow(
                                items = presets,
                                selectedId = config.presetId,
                                onSelect = { selectPreset(it) },
                            )

                            if (config.isCustomMedia) {
                                Spacer(Modifier.height(8.dp))
                                HorizontalDivider()
                                SwitchPreference(
                                    title = strings.tdTintTitle,
                                    summary = strings.tdTintDesc,
                                    checked = config.tintEnabled,
                                    onCheckedChange = { config = config.copy(tintEnabled = it) },
                                    insideMargin = PaddingValues(vertical = 10.dp),
                                )
                            }

                            if (!config.isCustomMedia || config.tintEnabled) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = strings.tdColorLabel,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Spacer(Modifier.height(8.dp))
                                FpColorRow(
                                    selectedColor = config.accentColor,
                                    onSelect = { argb ->
                                        if (!config.isCustomMedia) {
                                            selectPreset(config.presetId, argb)
                                        } else {
                                            config = config.copy(accentColor = argb)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                // 4. Size, Position, Opacity, GIF Speed & Entrance Suppression
                item {
                    SmallTitle(text = strings.fpIconDisplaySection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            FpLabeledSlider(
                                label = "${strings.fpIconSizeLabel}: ${config.sizeDp} dp",
                                value = config.sizeDp.toFloat(),
                                valueRange = FingerprintIconConfig.MIN_SIZE_DP.toFloat()..FingerprintIconConfig.MAX_SIZE_DP.toFloat(),
                                onValueChange = { config = config.copy(sizeDp = it.roundToInt()) },
                            )
                            FpLabeledSlider(
                                label = "${strings.fpIconLockAlphaLabel}: ${config.lockscreenAlpha}%",
                                value = config.lockscreenAlpha.toFloat(),
                                valueRange = 15f..100f,
                                onValueChange = { config = config.copy(lockscreenAlpha = it.roundToInt()) },
                            )
                            FpLabeledSlider(
                                label = "${strings.fpIconPosXLabel}: ${config.posOffsetXdp} dp",
                                value = config.posOffsetXdp.toFloat(),
                                valueRange = -24f..24f,
                                onValueChange = { config = config.copy(posOffsetXdp = it.roundToInt()) },
                            )
                            FpLabeledSlider(
                                label = "${strings.fpIconPosYLabel}: ${config.posOffsetYdp} dp",
                                value = config.posOffsetYdp.toFloat(),
                                valueRange = -24f..24f,
                                onValueChange = { config = config.copy(posOffsetYdp = it.roundToInt()) },
                            )
                            if (config.posOffsetXdp != 0 || config.posOffsetYdp != 0) {
                                TextButton(
                                    text = strings.fpIconResetPosBtn,
                                    onClick = { config = config.copy(posOffsetXdp = 0, posOffsetYdp = 0) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (config.isGif && sourceFrames.size > 1) {
                                FpLabeledSlider(
                                    label = "${strings.tdGifSpeedLabel}: ${config.gifDelayMs} ms",
                                    value = config.gifDelayMs.toFloat(),
                                    valueRange = 70f..350f,
                                    onValueChange = { config = config.copy(gifDelayMs = it.roundToInt()) },
                                )
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.fpIconSuppressEntranceTitle,
                            summary = strings.fpIconSuppressEntranceDesc,
                            checked = config.suppressEntranceAnim,
                            onCheckedChange = { config = config.copy(suppressEntranceAnim = it) },
                        )
                    }
                }

                // 5. Shape Mask, Transform (Zoom / Pan / Rotate / Flip) & Smart BG Removal
                item {
                    SmallTitle(text = strings.fpIconEditSection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = strings.fpIconShapeLabel,
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            val shapes = listOf(
                                FingerprintIconConfig.SHAPE_ORIGINAL to strings.fpIconShapeOriginal,
                                FingerprintIconConfig.SHAPE_CIRCLE to strings.fpIconShapeCircle,
                                FingerprintIconConfig.SHAPE_SQUIRCLE to strings.fpIconShapeSquircle,
                                FingerprintIconConfig.SHAPE_HEXAGON to strings.fpIconShapeHexagon,
                                FingerprintIconConfig.SHAPE_DIAMOND to strings.fpIconShapeDiamond,
                            )
                            FpChipRow(
                                items = shapes,
                                selectedId = config.shapeMode,
                                onSelect = { config = config.copy(shapeMode = it) },
                            )
                        }

                        if (config.isCustomMedia) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            SwitchPreference(
                                title = strings.tdRemoveBgTitle,
                                summary = strings.tdRemoveBgDesc,
                                checked = config.removeBg,
                                onCheckedChange = { checked ->
                                    config = config.copy(
                                        removeBg = checked,
                                        shapeMode = if (checked) FingerprintIconConfig.SHAPE_ORIGINAL else config.shapeMode,
                                    )
                                },
                            )
                            if (config.removeBg) {
                                Column(
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    FpLabeledSlider(
                                        label = "${strings.tdBgToleranceLabel}: ${config.bgTolerance}",
                                        value = config.bgTolerance.toFloat(),
                                        valueRange = 5f..95f,
                                        onValueChange = { config = config.copy(bgTolerance = it.roundToInt()) },
                                    )
                                    TextButton(
                                        text = strings.tdBgSeedsBtn,
                                        onClick = { showBgSeedDialog = true },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FpLabeledSlider(
                                label = "${strings.tdZoomLabel}: ${(config.cropScale * 100).roundToInt()}%",
                                value = config.cropScale,
                                valueRange = 0.4f..3.0f,
                                onValueChange = { config = config.copy(cropScale = it) },
                            )
                            FpLabeledSlider(
                                label = "${strings.tdOffsetXLabel}: ${(config.cropOffsetX * 100).roundToInt()}%",
                                value = config.cropOffsetX,
                                valueRange = -0.5f..0.5f,
                                onValueChange = { config = config.copy(cropOffsetX = it) },
                            )
                            FpLabeledSlider(
                                label = "${strings.tdOffsetYLabel}: ${(config.cropOffsetY * 100).roundToInt()}%",
                                value = config.cropOffsetY,
                                valueRange = -0.5f..0.5f,
                                onValueChange = { config = config.copy(cropOffsetY = it) },
                            )
                            FpLabeledSlider(
                                label = "${strings.fpIconRotationLabel}: ${config.rotationDeg}°",
                                value = config.rotationDeg.toFloat(),
                                valueRange = -180f..180f,
                                onValueChange = { config = config.copy(rotationDeg = it.roundToInt()) },
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TextButton(
                                    text = "+90°",
                                    onClick = {
                                        val next = ((config.rotationDeg + 90 + 180) % 360) - 180
                                        config = config.copy(rotationDeg = next)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = strings.fpIconFlipHBtn,
                                    onClick = { config = config.copy(flipHorizontal = !config.flipHorizontal) },
                                    colors = if (config.flipHorizontal) {
                                        ButtonDefaults.textButtonColorsPrimary()
                                    } else {
                                        ButtonDefaults.textButtonColors()
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (
                                config.cropScale != 1.0f ||
                                config.cropOffsetX != 0.0f ||
                                config.cropOffsetY != 0.0f ||
                                config.rotationDeg != 0 ||
                                config.flipHorizontal
                            ) {
                                TextButton(
                                    text = strings.tdResetCropBtn,
                                    onClick = {
                                        config = config.copy(
                                            cropScale = 1.0f,
                                            cropOffsetX = 0.0f,
                                            cropOffsetY = 0.0f,
                                            rotationDeg = 0,
                                            flipHorizontal = false,
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }

                // 6. Visual Effects: Border, Outer Glow Halo & Dark Glass Backdrop
                item {
                    SmallTitle(text = strings.fpIconEffectsSection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        SwitchPreference(
                            title = strings.fpIconBorderTitle,
                            summary = strings.fpIconBorderDesc,
                            checked = config.borderEnabled,
                            onCheckedChange = { config = config.copy(borderEnabled = it) },
                        )
                        if (config.borderEnabled) {
                            Column(
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                FpLabeledSlider(
                                    label = "${strings.fpIconBorderWidthLabel}: ${config.borderWidthDp} dp",
                                    value = config.borderWidthDp.toFloat(),
                                    valueRange = 1f..8f,
                                    onValueChange = { config = config.copy(borderWidthDp = it.roundToInt()) },
                                )
                                FpColorRow(
                                    selectedColor = config.borderColor,
                                    onSelect = { config = config.copy(borderColor = it) },
                                )
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        SwitchPreference(
                            title = strings.fpIconGlowTitle,
                            summary = strings.fpIconGlowDesc,
                            checked = config.glowEnabled,
                            onCheckedChange = { config = config.copy(glowEnabled = it) },
                        )
                        if (config.glowEnabled) {
                            Column(
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                FpLabeledSlider(
                                    label = "${strings.fpIconGlowIntensityLabel}: ${config.glowIntensity}%",
                                    value = config.glowIntensity.toFloat(),
                                    valueRange = 15f..100f,
                                    onValueChange = { config = config.copy(glowIntensity = it.roundToInt()) },
                                )
                                FpColorRow(
                                    selectedColor = config.glowColor,
                                    onSelect = { config = config.copy(glowColor = it) },
                                )
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        SwitchPreference(
                            title = strings.fpIconBackdropTitle,
                            summary = strings.fpIconBackdropDesc,
                            checked = config.backdropEnabled,
                            onCheckedChange = { config = config.copy(backdropEnabled = it) },
                        )
                        if (config.backdropEnabled) {
                            Column(
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                            ) {
                                FpLabeledSlider(
                                    label = "${strings.fpIconBackdropAlphaLabel}: ${config.backdropAlpha}%",
                                    value = config.backdropAlpha.toFloat(),
                                    valueRange = 10f..90f,
                                    onValueChange = { config = config.copy(backdropAlpha = it.roundToInt()) },
                                )
                            }
                        }
                    }
                }

                // 7. Always-On Display (AOD / Screen-Off) Customization
                item {
                    SmallTitle(text = strings.fpIconAodSection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = strings.fpIconAodModeLabel,
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            val aodModes = listOf(
                                FingerprintIconConfig.AOD_DIMMED_COLOR to strings.fpIconAodDimmed,
                                FingerprintIconConfig.AOD_GRAYSCALE to strings.fpIconAodGrayscale,
                                FingerprintIconConfig.AOD_SAME to strings.fpIconAodSame,
                                FingerprintIconConfig.AOD_STOCK to strings.fpIconAodStock,
                            )
                            FpChipRow(
                                items = aodModes,
                                selectedId = config.aodMode,
                                onSelect = { config = config.copy(aodMode = it) },
                            )

                            if (
                                config.aodMode == FingerprintIconConfig.AOD_DIMMED_COLOR ||
                                config.aodMode == FingerprintIconConfig.AOD_GRAYSCALE
                            ) {
                                FpLabeledSlider(
                                    label = "${strings.fpIconAodAlphaLabel}: ${config.aodAlpha}%",
                                    value = config.aodAlpha.toFloat(),
                                    valueRange = 10f..100f,
                                    onValueChange = { config = config.copy(aodAlpha = it.roundToInt()) },
                                )
                            }
                        }

                        if (
                            config.aodMode == FingerprintIconConfig.AOD_DIMMED_COLOR ||
                            config.aodMode == FingerprintIconConfig.AOD_GRAYSCALE
                        ) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            SwitchPreference(
                                title = strings.fpIconAodTintTitle,
                                summary = strings.fpIconAodTintDesc,
                                checked = config.aodTintEnabled,
                                onCheckedChange = { config = config.copy(aodTintEnabled = it) },
                            )
                            if (config.aodTintEnabled) {
                                Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
                                    FpColorRow(
                                        selectedColor = config.aodTintColor,
                                        onSelect = { config = config.copy(aodTintColor = it) },
                                    )
                                }
                            }
                        }
                    }
                }

                // 7.5 In-App BiometricPrompt Dialog Support
                item {
                    SmallTitle(text = strings.fpIconBiometricSection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        SwitchPreference(
                            title = strings.fpIconBiometricTitle,
                            summary = strings.fpIconBiometricDesc,
                            checked = config.applyBiometricPrompt,
                            onCheckedChange = { config = config.copy(applyBiometricPrompt = it) },
                        )
                    }
                }

                // 8. Usage & Compatibility Note
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = strings.fpIconNote,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
        }

        if (showBgSeedDialog && sourceFrames.isNotEmpty()) {
            FpBgSeedOverlayDialog(
                sourceFrame = sourceFrames.first(),
                tolerance = config.bgTolerance,
                seeds = config.bgExtraSeeds,
                onSeedsChange = { config = config.copy(bgExtraSeeds = it) },
                onDismiss = { showBgSeedDialog = false },
            )
        }
    }
}

@Composable
private fun FpChipRow(
    items: List<Pair<Int, String>>,
    selectedId: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { (id, label) ->
            val selected = selectedId == id
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (selected) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.secondaryContainer
                        },
                    )
                    .clickable { onSelect(id) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) {
                        MiuixTheme.colorScheme.onPrimary
                    } else {
                        MiuixTheme.colorScheme.onSecondaryContainer
                    },
                )
            }
        }
    }
}

@Composable
private fun FpColorRow(
    selectedColor: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FingerprintIconConfig.COLOR_PRESETS.forEach { argb ->
            val selected = selectedColor == argb
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(
                        width = if (selected) 3.dp else 1.dp,
                        color = if (selected) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.outline
                        },
                        shape = CircleShape,
                    )
                    .clickable { onSelect(argb) },
            )
        }
    }
}

@Composable
private fun FpLabeledSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
        )
    }
}

@Composable
private fun FpIconPreviewStage(
    frames: List<Bitmap>,
    gifDelayMs: Int,
    isAodPreview: Boolean,
    isAodStock: Boolean,
    offsetXdp: Int,
    offsetYdp: Int,
    lockLabel: String,
    aodLabel: String,
    aodStockHint: String,
    meta: String,
    onSelectAodPreview: (Boolean) -> Unit,
) {
    var frameIdx by remember { mutableIntStateOf(0) }

    LaunchedEffect(frames.size, gifDelayMs, isAodPreview) {
        frameIdx = 0
        if (!isAodPreview && frames.size > 1) {
            while (true) {
                delay(gifDelayMs.coerceIn(70, 350).toLong())
                frameIdx = (frameIdx + 1) % frames.size
            }
        }
    }

    val activeBitmap = frames.getOrNull(frameIdx % frames.size.coerceAtLeast(1))
    val bgBrush = if (isAodPreview) {
        Brush.verticalGradient(listOf(Color(0xFF000000), Color(0xFF050507)))
    } else {
        Brush.linearGradient(
            listOf(Color(0xFF0D2149), Color(0xFF1E4C8A), Color(0xFF15294B)),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp)
            .background(bgBrush),
    ) {
        // Subtle sensor crosshair indicator & icon bitmap
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f - 6.dp.toPx()
            val guideColor = Color.White.copy(alpha = if (isAodPreview) 0.12f else 0.18f)
            drawCircle(
                color = guideColor,
                radius = 34.dp.toPx(),
                center = Offset(cx, cy),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()),
            )
            val bmp = activeBitmap
            if (!isAodStock && bmp != null && !bmp.isRecycled) {
                val ox = offsetXdp.dp.toPx()
                val oy = offsetYdp.dp.toPx()
                val left = (cx + ox - bmp.width / 2f).roundToInt()
                val top = (cy + oy - bmp.height / 2f).roundToInt()
                drawImage(
                    image = bmp.asImageBitmap(),
                    dstOffset = IntOffset(left, top),
                    dstSize = IntSize(bmp.width, bmp.height),
                )
            }
        }

        if (isAodStock) {
            Text(
                text = aodStockHint,
                style = MiuixTheme.textStyles.footnote1,
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.align(Alignment.Center),
            )
        }

        // Top-right Lockscreen / AOD preview toggle pills
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(false to lockLabel, true to aodLabel).forEach { (aod, label) ->
                val selected = isAodPreview == aod
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) MiuixTheme.colorScheme.primary else Color.Transparent)
                        .clickable { onSelectAodPreview(aod) }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = label,
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MiuixTheme.colorScheme.onPrimary else Color.White.copy(alpha = 0.85f),
                    )
                }
            }
        }

        // Bottom meta caption
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.35f))
                .padding(horizontal = 12.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = meta,
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.9f),
            )
        }
    }
}

@Composable
private fun FpBgSeedOverlayDialog(
    sourceFrame: Bitmap,
    tolerance: Int,
    seeds: String,
    onSeedsChange: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(sourceFrame, tolerance, seeds) {
        previewBmp = withContext(Dispatchers.Default) {
            TouchDotBgRemover.removeBackground(sourceFrame, tolerance, seeds)
        }
    }

    OverlayDialog(
        title = strings.tdBgSeedsDialogTitle,
        summary = strings.tdBgSeedsDialogHint,
        show = true,
        onDismissRequest = onDismiss,
    ) {
        val bmp = previewBmp ?: sourceFrame
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(MiuixTheme.colorScheme.secondaryContainer)
                .pointerInput(seeds) {
                    detectTapGestures { offset ->
                        val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                        val entry = String.format(Locale.US, "%.3f,%.3f", nx, ny)
                        val updated = if (seeds.isBlank()) entry else "$seeds;$entry"
                        onSeedsChange(updated)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (!bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TextButton(
                text = strings.tdBgUndoSeed,
                onClick = {
                    val parts = seeds.split(';').filter { it.isNotBlank() }
                    onSeedsChange(if (parts.size <= 1) "" else parts.dropLast(1).joinToString(";"))
                },
                enabled = seeds.isNotBlank(),
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = strings.tdBgClearSeeds,
                onClick = { onSeedsChange("") },
                enabled = seeds.isNotBlank(),
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(8.dp))

        TextButton(
            text = strings.done,
            onClick = onDismiss,
            colors = ButtonDefaults.textButtonColorsPrimary(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
