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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.width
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
import com.originhooks.app.touchdot.TouchDotBgRemover
import com.originhooks.app.touchdot.TouchDotConfig
import com.originhooks.app.touchdot.TouchDotRenderer
import com.originhooks.app.touchdot.TouchDotStorage
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.ui.adaptive.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import com.originhooks.app.ui.adaptive.OverlayDialog
import com.originhooks.app.ui.adaptive.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TouchDotSettingsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    BackHandler(onBack = onBack)

    var config by remember { mutableStateOf(TouchDotStorage.loadConfig(context)) }
    var rawMediaBytes by remember { mutableStateOf<ByteArray?>(null) }
    var sourceFrames by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var previewFrames by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var showBgSeedDialog by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    // Initial load of saved media / preset
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val loadedCfg = TouchDotStorage.loadConfig(context)
            val bytes = TouchDotStorage.loadRawMediaBytes(context, loadedCfg)
            val decoded = TouchDotStorage.decodeSourceFrames(bytes)
            withContext(Dispatchers.Main) {
                config = loadedCfg
                rawMediaBytes = bytes
                sourceFrames = decoded?.first?.toList().orEmpty()
            }
        }
    }

    // Re-render preview bitmaps whenever config or source frames change
    LaunchedEffect(config, sourceFrames) {
        if (sourceFrames.isEmpty()) {
            previewFrames = emptyList()
            return@LaunchedEffect
        }
        val px = with(density) { config.sizeDp.dp.roundToPx().coerceAtLeast(16) }
        val cfgSnap = config
        val rendered = withContext(Dispatchers.Default) {
            sourceFrames.mapNotNull { frame ->
                if (frame.isRecycled) null else TouchDotRenderer.applyEffects(frame, px, cfgSnap)
            }
        }
        previewFrames = rendered
    }

    // Image / GIF picker
    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: return@runCatching null
                    if (bytes.size > TouchDotConfig.MAX_MEDIA_BYTES) return@runCatching null
                    val (normBytes, isAnimatedGif) = TouchDotStorage.normalizePickedMedia(bytes)
                        ?: return@runCatching null
                    val decoded = TouchDotStorage.decodeSourceFrames(normBytes)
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
                presetId = TouchDotConfig.PRESET_CUSTOM,
                isGif = isAnimatedGif,
                gifDelayMs = if (isAnimatedGif) decoded.second.coerceIn(70, 350) else TouchDotConfig.DEFAULT_GIF_DELAY_MS,
                cropScale = 1.0f,
                cropOffsetX = 0.0f,
                cropOffsetY = 0.0f,
                bgExtraSeeds = "",
            )
        }
    }

    fun selectPreset(presetId: Int, color: Int = config.dotColor) {
        scope.launch {
            val (png, bmp) = withContext(Dispatchers.Default) {
                val b = TouchDotRenderer.createPresetBitmap(presetId, 192, color)
                    ?: TouchDotRenderer.createPresetBitmap(TouchDotConfig.PRESET_NEON, 192, color)!!
                TouchDotRenderer.encodePng(b) to b
            }
            rawMediaBytes = png
            sourceFrames = listOf(bmp)
            config = config.copy(
                presetId = presetId,
                dotColor = color,
                isGif = false,
                removeBg = false,
                bgExtraSeeds = "",
                tintEnabled = false,
                cropScale = 1.0f,
                cropOffsetX = 0.0f,
                cropOffsetY = 0.0f,
            )
        }
    }

    fun applyConfig() {
        if (isSaving) return
        isSaving = true
        val cfgSnap = config
        val bytesSnap = rawMediaBytes
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                TouchDotStorage.saveAndNotify(context, cfgSnap, bytesSnap)
            }
            config = saved
            isSaving = false
            Toast.makeText(context, strings.appliedToast, Toast.LENGTH_SHORT).show()
        }
    }

    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.tdEditorTitle,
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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiuixTheme.colorScheme.surface)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                TextButton(
                    text = strings.applyNow,
                    onClick = { applyConfig() },
                    enabled = !isSaving,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
        ) {
            // 1. Pinned Live Touch Preview Stage (stays fixed while scrolling settings below)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiuixTheme.colorScheme.background)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    TouchPreviewStage(
                        frames = previewFrames,
                        gifDelayMs = config.gifDelayMs,
                        hint = if (config.isGif && previewFrames.size > 1) {
                            strings.tdPreviewHintGif
                        } else {
                            strings.tdPreviewHintStatic
                        },
                        meta = buildString {
                            append("${config.sizeDp} dp • ${config.alpha}%")
                            if (config.isGif && previewFrames.size > 1) append(" • GIF (${previewFrames.size}f)")
                            if (config.removeBg) append(" • BG")
                        },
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
                // 2. Source: Image/GIF Picker + 5 Presets + Smart Color Row
            item {
                SmallTitle(text = strings.tdSourceSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        TextButton(
                            text = strings.tdPickMediaBtn,
                            onClick = {
                                mediaPicker.launch(
                                    arrayOf("image/gif", "image/png", "image/jpeg", "image/webp", "image/*"),
                                )
                            },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Spacer(Modifier.height(12.dp))

                        val presets = listOf(
                            TouchDotConfig.PRESET_NEON to strings.tdPresetNeon,
                            TouchDotConfig.PRESET_ORB to strings.tdPresetOrb,
                            TouchDotConfig.PRESET_STAR to strings.tdPresetStar,
                            TouchDotConfig.PRESET_HEART to strings.tdPresetHeart,
                            TouchDotConfig.PRESET_CROSSHAIR to strings.tdPresetCrosshair,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            presets.forEach { (id, label) ->
                                val selected = config.presetId == id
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
                                        .clickable { selectPreset(id) }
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

                        // For custom media: optional tint switch; for presets: color directly tints preset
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
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = strings.tdColorLabel,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TouchDotConfig.COLOR_PRESETS.forEach { argb ->
                                    val selected = config.dotColor == argb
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
                                            .clickable {
                                                if (!config.isCustomMedia) {
                                                    selectPreset(config.presetId, argb)
                                                } else {
                                                    config = config.copy(dotColor = argb)
                                                }
                                            },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Display Sliders (Size, Opacity, GIF speed only when GIF, Hover/Anchor switch)
            item {
                SmallTitle(text = strings.tdDisplaySection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        MiuixLabeledSlider(
                            label = "${strings.tdSizeLabel}: ${config.sizeDp} dp",
                            value = config.sizeDp.toFloat(),
                            valueRange = 16f..100f,
                            onValueChange = { config = config.copy(sizeDp = it.roundToInt()) },
                        )
                        MiuixLabeledSlider(
                            label = "${strings.tdAlphaLabel}: ${config.alpha}%",
                            value = config.alpha.toFloat(),
                            valueRange = 20f..100f,
                            onValueChange = { config = config.copy(alpha = it.roundToInt()) },
                        )
                        if (config.isGif && sourceFrames.size > 1) {
                            MiuixLabeledSlider(
                                label = "${strings.tdGifSpeedLabel}: ${config.gifDelayMs} ms",
                                value = config.gifDelayMs.toFloat(),
                                valueRange = 70f..350f,
                                onValueChange = { config = config.copy(gifDelayMs = it.roundToInt()) },
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.tdReplaceAllTitle,
                        summary = strings.tdReplaceAllDesc,
                        checked = config.replaceAllSpots,
                        onCheckedChange = { config = config.copy(replaceAllSpots = it) },
                    )
                }
            }

            // 4. Unified Background Removal & Framing (only shown for custom media — zero clutter for presets!)
            if (config.isCustomMedia) {
                item {
                    SmallTitle(text = strings.tdImageEditSection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        SwitchPreference(
                            title = strings.tdRemoveBgTitle,
                            summary = strings.tdRemoveBgDesc,
                            checked = config.removeBg,
                            onCheckedChange = { checked ->
                                config = config.copy(
                                    removeBg = checked,
                                    circleCrop = if (checked) false else config.circleCrop,
                                )
                            },
                        )

                        if (config.removeBg) {
                            Column(
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                MiuixLabeledSlider(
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

                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        SwitchPreference(
                            title = strings.tdCircleCropTitle,
                            summary = strings.tdCircleCropDesc,
                            checked = config.circleCrop,
                            onCheckedChange = { config = config.copy(circleCrop = it) },
                        )

                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MiuixLabeledSlider(
                                label = "${strings.tdZoomLabel}: ${(config.cropScale * 100).roundToInt()}%",
                                value = config.cropScale,
                                valueRange = 0.5f..3.0f,
                                onValueChange = { config = config.copy(cropScale = it) },
                            )
                            MiuixLabeledSlider(
                                label = "${strings.tdOffsetXLabel}: ${(config.cropOffsetX * 100).roundToInt()}%",
                                value = config.cropOffsetX,
                                valueRange = -0.5f..0.5f,
                                onValueChange = { config = config.copy(cropOffsetX = it) },
                            )
                            MiuixLabeledSlider(
                                label = "${strings.tdOffsetYLabel}: ${(config.cropOffsetY * 100).roundToInt()}%",
                                value = config.cropOffsetY,
                                valueRange = -0.5f..0.5f,
                                onValueChange = { config = config.copy(cropOffsetY = it) },
                            )
                            if (config.cropScale != 1.0f || config.cropOffsetX != 0.0f || config.cropOffsetY != 0.0f) {
                                TextButton(
                                    text = strings.tdResetCropBtn,
                                    onClick = {
                                        config = config.copy(
                                            cropScale = 1.0f,
                                            cropOffsetX = 0.0f,
                                            cropOffsetY = 0.0f,
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
        }

        // Tap-to-erase interior background regions dialog
        if (showBgSeedDialog && sourceFrames.isNotEmpty()) {
            BgSeedOverlayDialog(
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
private fun MiuixLabeledSlider(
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
private fun TouchPreviewStage(
    frames: List<Bitmap>,
    gifDelayMs: Int,
    hint: String,
    meta: String,
) {
    var frameIdx by remember { mutableIntStateOf(0) }
    var touchPos by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(frames.size, gifDelayMs) {
        frameIdx = 0
        if (frames.size > 1) {
            while (true) {
                delay(gifDelayMs.coerceIn(70, 500).toLong())
                frameIdx = (frameIdx + 1) % frames.size
            }
        }
    }

    val activeBitmap = frames.getOrNull(frameIdx % frames.size.coerceAtLeast(1))
    val gridColor = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(156.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    touchPos = down.position
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) {
                            touchPos = null
                            break
                        }
                        touchPos = change.position
                        change.consume()
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Subtle checkerboard grid so transparency is clearly visible
            val cell = 16.dp.toPx()
            val cols = (size.width / cell).toInt() + 1
            val rows = (size.height / cell).toInt() + 1
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    if ((r + c) % 2 == 0) {
                        drawRect(
                            color = gridColor,
                            topLeft = Offset(c * cell, r * cell),
                            size = androidx.compose.ui.geometry.Size(cell, cell),
                        )
                    }
                }
            }

            val bmp = activeBitmap
            if (bmp != null && !bmp.isRecycled) {
                val center = touchPos ?: Offset(size.width / 2f, size.height / 2f)
                val img = bmp.asImageBitmap()
                val left = (center.x - bmp.width / 2f).roundToInt()
                val top = (center.y - bmp.height / 2f).roundToInt()
                drawImage(
                    image = img,
                    dstOffset = IntOffset(left, top),
                    dstSize = IntSize(bmp.width, bmp.height),
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(MiuixTheme.colorScheme.surface.copy(alpha = 0.78f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = hint,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = meta,
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun BgSeedOverlayDialog(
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
