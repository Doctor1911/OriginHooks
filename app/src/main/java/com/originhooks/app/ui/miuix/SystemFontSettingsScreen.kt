package com.originhooks.app.ui.miuix

import android.app.Activity
import android.graphics.Typeface
import android.provider.OpenableColumns
import android.util.TypedValue
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.font.FontActionResult
import com.originhooks.app.font.FontInspectInfo
import com.originhooks.app.font.FontPatchOptions
import com.originhooks.app.font.SavedFontEntry
import com.originhooks.app.font.SystemFontStorage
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
import com.originhooks.app.ui.adaptive.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SystemFontSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemScopeGranted: Boolean,
    onEnableFeature: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    val service = OriginHooksApplication.currentService

    BackHandler(onBack = onBack)

    var liveStatus by remember { mutableStateOf(SystemFontStorage.readLiveStatus(context)) }
    var library by remember { mutableStateOf(SystemFontStorage.loadLibrary(context)) }
    val builtinFonts = remember { SystemFontStorage.listBuiltinRomFonts() }

    val savedActiveId = remember { HookPreferences.getSfActiveFontId(context, service) }
    var selectedEntryId by remember {
        mutableStateOf(
            library.firstOrNull { it.id == savedActiveId }?.id
                ?: library.firstOrNull()?.id.orEmpty(),
        )
    }
    val selectedEntry: SavedFontEntry? = library.firstOrNull { it.id == selectedEntryId }

    var inspectInfo by remember { mutableStateOf<FontInspectInfo?>(null) }
    var patchOptions by remember { mutableStateOf(HookPreferences.getSfPatchOptions(context, service)) }
    var previewFile by remember { mutableStateOf<File?>(null) }
    var isPatchingPreview by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }

    // Fine system typography state
    var sysFontScale by remember { mutableFloatStateOf(liveStatus.fontScale.coerceIn(0.70f, 1.50f)) }
    var sysWeightAdj by remember { mutableIntStateOf(liveStatus.fontWeightAdjustment.coerceIn(0, 300)) }
    var vivoWeight by remember { mutableIntStateOf(liveStatus.vivoWeightProp.coerceIn(100, 900)) }

    // Helper to prompt our own Activity window to re-measure/redraw after live system font reload
    fun refreshUiAfterFontReload() {
        scope.launch {
            delay(140L)
            (context as? Activity)?.window?.decorView?.let { v ->
                v.requestLayout()
                v.invalidate()
            }
        }
    }

    // Independent Status Bar & Marquee font state
    var sbFontEnabled by remember { mutableStateOf(HookPreferences.isSfStatusBarFontEnabled(context, service)) }
    var sbFontName by remember { mutableStateOf(HookPreferences.getSfStatusBarFontName(context, service)) }

    // Load detailed font inspection whenever selection changes
    LaunchedEffect(selectedEntryId, library) {
        val entry = library.firstOrNull { it.id == selectedEntryId }
        if (entry == null) {
            inspectInfo = null
            previewFile = null
            return@LaunchedEffect
        }
        val info = withContext(Dispatchers.IO) { SystemFontStorage.inspectSavedFont(context, entry) }
        inspectInfo = info
        if (info != null && info.hasFvarWght && patchOptions.variableWeight == 0) {
            patchOptions = patchOptions.copy(variableWeight = info.wghtDefault)
        } else if (info != null && !info.hasFvarWght && patchOptions.variableWeight != 0) {
            patchOptions = patchOptions.copy(variableWeight = 0)
        }
    }

    // Build live patched preview file (debounced) whenever entry or patchOptions change
    LaunchedEffect(selectedEntryId, patchOptions, library) {
        val entry = library.firstOrNull { it.id == selectedEntryId } ?: return@LaunchedEffect
        isPatchingPreview = true
        delay(140L)
        val built = withContext(Dispatchers.Default) {
            SystemFontStorage.buildPatchedPreviewFile(context, entry, patchOptions)
        }
        previewFile = built
        isPatchingPreview = false
    }

    // Font file picker (.ttf / .otf)
    val fontPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isBusy = true
            val fileName = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                }.getOrNull()
            }
            val (entry, info) = withContext(Dispatchers.IO) {
                SystemFontStorage.importFontUri(context, uri, fallbackLabel = fileName)
            }
            isBusy = false
            if (entry != null) {
                library = SystemFontStorage.loadLibrary(context)
                selectedEntryId = entry.id
                inspectInfo = info
                patchOptions = patchOptions.copy(
                    variableWeight = if (info.hasFvarWght) info.wghtDefault else 0,
                )
                Toast.makeText(
                    context,
                    "${strings.sfToastImported}: ${entry.displayName}",
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                Toast.makeText(
                    context,
                    "${strings.sfToastImportFailed}: ${info.errorReason ?: "?"}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.sfScreenTitle,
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
                start = 12.dp,
                end = 12.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!isSystemScopeGranted) {
                item(key = "sf_scope_warn") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = strings.featSysFontLsposedHint,
                            style = MiuixTheme.textStyles.footnote1,
                            color = Color(0xFFD97706),
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }

            // 1. Live System Font Status + 1-tap Restore
            item(key = "sf_status") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SmallTitle(text = strings.sfStatusSection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = strings.sfActiveFontLabel,
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                    Text(
                                        text = liveStatus.activeFontLabel,
                                        style = MiuixTheme.textStyles.headline2,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                    if (liveStatus.activeSymlinkTarget.isNotEmpty()) {
                                        Text(
                                            text = liveStatus.activeSymlinkTarget,
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Scale: %.2fx  •  Weight Adj: %d  •  vivoSans: %d",
                                    liveStatus.fontScale,
                                    liveStatus.fontWeightAdjustment,
                                    liveStatus.vivoWeightProp,
                                ),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            val defaultRom = builtinFonts.firstOrNull { it.isDefaultVivoSans } ?: builtinFonts.firstOrNull()
                            if (defaultRom != null) {
                                TextButton(
                                    text = strings.sfRestoreDefaultBtn,
                                    enabled = !isBusy,
                                    onClick = {
                                        scope.launch {
                                            isBusy = true
                                            val res = withContext(Dispatchers.IO) {
                                                SystemFontStorage.applyBuiltinSystemFont(context, service, defaultRom)
                                            }
                                            liveStatus = withContext(Dispatchers.IO) {
                                                SystemFontStorage.readLiveStatus(context)
                                            }
                                            isBusy = false
                                            when (res) {
                                                is FontActionResult.Success -> {
                                                    refreshUiAfterFontReload()
                                                    Toast.makeText(
                                                        context,
                                                        strings.sfToastRestored,
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                                is FontActionResult.Failed -> Toast.makeText(
                                                    context,
                                                    "${strings.sfToastFailedPrefix}: ${res.reason}",
                                                    Toast.LENGTH_LONG,
                                                ).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }

            // 2. Live Patched Preview + Inspection Badges
            item(key = "sf_preview") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SmallTitle(text = strings.sfPreviewSection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (selectedEntry == null) {
                                Text(
                                    text = strings.sfPreviewHint,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            } else {
                                val info = inspectInfo
                                if (info != null && info.isValid) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        FontBadgePill(
                                            text = if (info.hasFvarWght) {
                                                "${strings.sfInspectVariable} (${info.wghtMin}–${info.wghtMax})"
                                            } else {
                                                strings.sfInspectStatic
                                            },
                                            accent = MiuixTheme.colorScheme.primary,
                                        )
                                        FontBadgePill(
                                            text = "${strings.sfInspectVnOk}: ${info.vnNfcCovered}/${info.vnNfcTotal}",
                                            accent = if (info.vnNfcCovered >= 120) Color(0xFF16A34A) else Color(0xFFD97706),
                                        )
                                        if (info.missingNfdMarks.isNotEmpty()) {
                                            FontBadgePill(
                                                text = if (patchOptions.fixVietnameseNfd && info.isTrueType) {
                                                    strings.sfInspectNfdFixed
                                                } else {
                                                    "${strings.sfInspectNfdMissing} (${info.missingNfdMarks.size})"
                                                },
                                                accent = if (patchOptions.fixVietnameseNfd && info.isTrueType) {
                                                    Color(0xFF16A34A)
                                                } else {
                                                    Color(0xFFD97706)
                                                },
                                            )
                                        }
                                        if (info.needsCjkPunctFix) {
                                            FontBadgePill(
                                                text = if (patchOptions.fixCjkPunctuationWidth) {
                                                    strings.sfInspectPunctFixed
                                                } else {
                                                    strings.sfInspectPunctWide
                                                },
                                                accent = if (patchOptions.fixCjkPunctuationWidth) {
                                                    Color(0xFF16A34A)
                                                } else {
                                                    Color(0xFFD97706)
                                                },
                                            )
                                        }
                                    }
                                }

                                val onSurfaceArgb = MiuixTheme.colorScheme.onSurface.toArgb()
                                val subArgb = MiuixTheme.colorScheme.onSurfaceVariantSummary.toArgb()
                                val surfaceBg = MiuixTheme.colorScheme.surfaceContainerHigh

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(surfaceBg)
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (isPatchingPreview) {
                                        Text(
                                            text = strings.sfPreviewPatching,
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = MiuixTheme.colorScheme.primary,
                                        )
                                    }
                                    NativeFontPreviewBox(
                                        fontFile = previewFile,
                                        primaryColorArgb = onSurfaceArgb,
                                        secondaryColorArgb = subArgb,
                                    )
                                }
                            }

                            TextButton(
                                text = strings.sfImportBtn,
                                enabled = !isBusy,
                                onClick = {
                                    runCatching { fontPicker.launch(arrayOf("*/*")) }
                                },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // 3. Saved Font Library + Built-in ROM Fonts
            item(key = "sf_library") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SmallTitle(text = strings.sfLibrarySection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (library.isEmpty()) {
                                Text(
                                    text = strings.sfLibraryEmpty,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.padding(4.dp),
                                )
                            } else {
                                library.forEach { entry ->
                                    val isSelected = entry.id == selectedEntryId
                                    val borderColor = if (isSelected) {
                                        MiuixTheme.colorScheme.primary
                                    } else {
                                        MiuixTheme.colorScheme.outline.copy(alpha = 0.25f)
                                    }
                                    val sizeMb = String.format(Locale.US, "%.1f MB", entry.sizeBytes / (1024f * 1024f))
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                                            .clickable { selectedEntryId = entry.id }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = entry.displayName,
                                                style = MiuixTheme.textStyles.body1,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                                color = MiuixTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (isSelected) {
                                                FontBadgePill(
                                                    text = strings.sfSelectedTag,
                                                    accent = MiuixTheme.colorScheme.primary,
                                                )
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = "$sizeMb • VN ${entry.vnNfcCovered}/134",
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            TextButton(
                                                text = strings.sfApplyThisBtn,
                                                enabled = !isBusy,
                                                colors = if (isSelected) {
                                                    ButtonDefaults.textButtonColorsPrimary()
                                                } else {
                                                    ButtonDefaults.textButtonColors()
                                                },
                                                onClick = {
                                                    selectedEntryId = entry.id
                                                    if (!isFeatureEnabled) onEnableFeature()
                                                    val applyOpts = if (entry.isVariable) {
                                                        val w = if (patchOptions.variableWeight > 0) {
                                                            patchOptions.variableWeight.coerceIn(entry.wghtMin, entry.wghtMax)
                                                        } else {
                                                            entry.wghtDefault
                                                        }
                                                        patchOptions.copy(variableWeight = w)
                                                    } else {
                                                        patchOptions.copy(variableWeight = 0)
                                                    }
                                                    scope.launch {
                                                        isBusy = true
                                                        val res = withContext(Dispatchers.IO) {
                                                            SystemFontStorage.applyCustomSystemFont(
                                                                context,
                                                                service,
                                                                entry,
                                                                applyOpts,
                                                            )
                                                        }
                                                        liveStatus = withContext(Dispatchers.IO) {
                                                            SystemFontStorage.readLiveStatus(context)
                                                        }
                                                        isBusy = false
                                                        when (res) {
                                                            is FontActionResult.Success -> {
                                                                refreshUiAfterFontReload()
                                                                Toast.makeText(
                                                                    context,
                                                                    if (res.usedRootFallback) strings.sfToastAppliedRoot else strings.sfToastAppliedLive,
                                                                    Toast.LENGTH_LONG,
                                                                ).show()
                                                            }
                                                            is FontActionResult.Failed -> Toast.makeText(
                                                                context,
                                                                "${strings.sfToastFailedPrefix}: ${res.reason}",
                                                                Toast.LENGTH_LONG,
                                                            ).show()
                                                        }
                                                    }
                                                },
                                            )
                                            TextButton(
                                                text = strings.sfDeleteBtn,
                                                enabled = !isBusy,
                                                onClick = {
                                                    library = SystemFontStorage.deleteEntry(context, entry.id)
                                                    if (selectedEntryId == entry.id) {
                                                        selectedEntryId = library.firstOrNull()?.id.orEmpty()
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Built-in ROM stock fonts
            if (builtinFonts.isNotEmpty()) {
                item(key = "sf_builtin") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SmallTitle(text = strings.sfBuiltinSection)
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                builtinFonts.forEach { romFont ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = romFont.displayName,
                                                style = MiuixTheme.textStyles.body1,
                                                fontWeight = FontWeight.Medium,
                                                color = MiuixTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                text = romFont.path,
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        TextButton(
                                            text = strings.sfApplyThisBtn,
                                            enabled = !isBusy,
                                            onClick = {
                                                scope.launch {
                                                    isBusy = true
                                                    val res = withContext(Dispatchers.IO) {
                                                        SystemFontStorage.applyBuiltinSystemFont(context, service, romFont)
                                                    }
                                                    liveStatus = withContext(Dispatchers.IO) {
                                                        SystemFontStorage.readLiveStatus(context)
                                                    }
                                                    isBusy = false
                                                    when (res) {
                                                        is FontActionResult.Success -> {
                                                            refreshUiAfterFontReload()
                                                            Toast.makeText(
                                                                context,
                                                                if (res.usedRootFallback) strings.sfToastAppliedRoot else strings.sfToastAppliedLive,
                                                                Toast.LENGTH_SHORT,
                                                            ).show()
                                                        }
                                                        is FontActionResult.Failed -> Toast.makeText(
                                                            context,
                                                            "${strings.sfToastFailedPrefix}: ${res.reason}",
                                                            Toast.LENGTH_LONG,
                                                        ).show()
                                                    }
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. TTF Binary Patcher Controls
            item(key = "sf_patcher") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SmallTitle(text = strings.sfPatchSection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SwitchPreference(
                                title = strings.sfFixVnNfdTitle,
                                summary = strings.sfFixVnNfdDesc,
                                checked = patchOptions.fixVietnameseNfd,
                                onCheckedChange = { checked ->
                                    patchOptions = patchOptions.copy(fixVietnameseNfd = checked)
                                },
                            )
                            HorizontalDivider()
                            SwitchPreference(
                                title = strings.sfFixCjkPunctTitle,
                                summary = strings.sfFixCjkPunctDesc,
                                checked = patchOptions.fixCjkPunctuationWidth,
                                onCheckedChange = { checked ->
                                    patchOptions = patchOptions.copy(fixCjkPunctuationWidth = checked)
                                },
                            )
                            HorizontalDivider()

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                // Space width
                                SliderSettingRow(
                                    label = strings.sfSpaceWidthLabel,
                                    valueText = "${patchOptions.spaceWidthPercent}%",
                                    value = patchOptions.spaceWidthPercent.toFloat(),
                                    valueRange = 60f..160f,
                                    steps = 19,
                                    onValueChange = { v ->
                                        val snapped = ((v / 5f).roundToInt() * 5).coerceIn(60, 160)
                                        patchOptions = patchOptions.copy(spaceWidthPercent = snapped)
                                    },
                                )

                                // Line height
                                SliderSettingRow(
                                    label = strings.sfLineHeightLabel,
                                    valueText = "${patchOptions.lineHeightPercent}%",
                                    value = patchOptions.lineHeightPercent.toFloat(),
                                    valueRange = 80f..130f,
                                    steps = 24,
                                    onValueChange = { v ->
                                        val snapped = ((v / 2f).roundToInt() * 2).coerceIn(80, 130)
                                        patchOptions = patchOptions.copy(lineHeightPercent = snapped)
                                    },
                                )

                                // UPM Font Scale
                                SliderSettingRow(
                                    label = strings.sfFontScaleLabel,
                                    valueText = "${patchOptions.fontScalePercent}%",
                                    value = patchOptions.fontScalePercent.toFloat(),
                                    valueRange = 80f..120f,
                                    steps = 19,
                                    onValueChange = { v ->
                                        val snapped = ((v / 2f).roundToInt() * 2).coerceIn(80, 120)
                                        patchOptions = patchOptions.copy(fontScalePercent = snapped)
                                    },
                                )

                                // Variable Font Weight (only when selected font has fvar wght)
                                val curInfo = inspectInfo
                                if (curInfo != null && curInfo.hasFvarWght && curInfo.wghtMax > curInfo.wghtMin) {
                                    val minW = curInfo.wghtMin.toFloat()
                                    val maxW = curInfo.wghtMax.toFloat()
                                    val curW = (if (patchOptions.variableWeight > 0) patchOptions.variableWeight else curInfo.wghtDefault)
                                        .coerceIn(curInfo.wghtMin, curInfo.wghtMax)
                                    SliderSettingRow(
                                        label = strings.sfVarWeightLabel,
                                        valueText = curW.toString(),
                                        value = curW.toFloat(),
                                        valueRange = minW..maxW,
                                        steps = ((curInfo.wghtMax - curInfo.wghtMin) / 25 - 1).coerceAtLeast(0),
                                        onValueChange = { v ->
                                            val snapped = when {
                                                v <= minW + 12f -> curInfo.wghtMin
                                                v >= maxW - 12f -> curInfo.wghtMax
                                                else -> ((v / 25f).roundToInt() * 25).coerceIn(curInfo.wghtMin, curInfo.wghtMax)
                                            }
                                            patchOptions = patchOptions.copy(variableWeight = snapped)
                                        },
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    TextButton(
                                        text = strings.sfApplySystemBtn,
                                        enabled = !isBusy && selectedEntry != null,
                                        onClick = {
                                            val entry = selectedEntry
                                            if (entry == null) {
                                                Toast.makeText(context, strings.sfToastPickFirst, Toast.LENGTH_SHORT).show()
                                                return@TextButton
                                            }
                                            if (!isFeatureEnabled) onEnableFeature()
                                            scope.launch {
                                                isBusy = true
                                                val res = withContext(Dispatchers.IO) {
                                                    SystemFontStorage.applyCustomSystemFont(
                                                        context,
                                                        service,
                                                        entry,
                                                        patchOptions,
                                                    )
                                                }
                                                liveStatus = withContext(Dispatchers.IO) {
                                                    SystemFontStorage.readLiveStatus(context)
                                                }
                                                isBusy = false
                                                when (res) {
                                                    is FontActionResult.Success -> {
                                                        refreshUiAfterFontReload()
                                                        Toast.makeText(
                                                            context,
                                                            if (res.usedRootFallback) strings.sfToastAppliedRoot else strings.sfToastAppliedLive,
                                                            Toast.LENGTH_LONG,
                                                        ).show()
                                                    }
                                                    is FontActionResult.Failed -> Toast.makeText(
                                                        context,
                                                        "${strings.sfToastFailedPrefix}: ${res.reason}",
                                                        Toast.LENGTH_LONG,
                                                    ).show()
                                                }
                                            }
                                        },
                                        colors = ButtonDefaults.textButtonColorsPrimary(),
                                        modifier = Modifier.weight(1.4f),
                                    )
                                    TextButton(
                                        text = strings.sfResetPatchBtn,
                                        enabled = !isBusy,
                                        onClick = {
                                            val defW = if (inspectInfo?.hasFvarWght == true) inspectInfo!!.wghtDefault else 0
                                            val resetOpts = FontPatchOptions(variableWeight = defW)
                                            patchOptions = resetOpts
                                            val entry = selectedEntry
                                            if (entry != null && liveStatus.isCustomActive) {
                                                scope.launch {
                                                    isBusy = true
                                                    val res = withContext(Dispatchers.IO) {
                                                        SystemFontStorage.applyCustomSystemFont(
                                                            context,
                                                            service,
                                                            entry,
                                                            resetOpts,
                                                        )
                                                    }
                                                    liveStatus = withContext(Dispatchers.IO) {
                                                        SystemFontStorage.readLiveStatus(context)
                                                    }
                                                    isBusy = false
                                                    when (res) {
                                                        is FontActionResult.Success -> {
                                                            refreshUiAfterFontReload()
                                                            Toast.makeText(
                                                                context,
                                                                if (res.usedRootFallback) strings.sfToastAppliedRoot else strings.sfToastAppliedLive,
                                                                Toast.LENGTH_SHORT,
                                                            ).show()
                                                        }
                                                        is FontActionResult.Failed -> Toast.makeText(
                                                            context,
                                                            "${strings.sfToastFailedPrefix}: ${res.reason}",
                                                            Toast.LENGTH_LONG,
                                                        ).show()
                                                    }
                                                }
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5. System Typography Controls (Fine Font Scale + Weight Adjustment + vivoSans Weight)
            item(key = "sf_typography") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SmallTitle(text = strings.sfTypographySection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SliderSettingRow(
                                label = strings.sfSysFontScaleLabel,
                                valueText = String.format(Locale.US, "%.2fx", sysFontScale),
                                value = sysFontScale,
                                valueRange = 0.70f..1.50f,
                                steps = 39,
                                onValueChange = { v ->
                                    sysFontScale = ((v * 50f).roundToInt() / 50f).coerceIn(0.70f, 1.50f)
                                },
                            )
                            SliderSettingRow(
                                label = strings.sfSysWeightAdjLabel,
                                valueText = sysWeightAdj.toString(),
                                value = sysWeightAdj.toFloat(),
                                valueRange = 0f..300f,
                                steps = 5,
                                onValueChange = { v ->
                                    sysWeightAdj = ((v / 50f).roundToInt() * 50).coerceIn(0, 300)
                                },
                            )
                            if (liveStatus.isVivoSansActive) {
                                SliderSettingRow(
                                    label = strings.sfVivoWeightLabel,
                                    valueText = vivoWeight.toString(),
                                    value = vivoWeight.toFloat(),
                                    valueRange = 100f..900f,
                                    steps = 15,
                                    onValueChange = { v ->
                                        vivoWeight = ((v / 50f).roundToInt() * 50).coerceIn(100, 900)
                                    },
                                )
                            } else {
                                Text(
                                    text = strings.sfVivoWeightOnlyNote,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TextButton(
                                    text = strings.sfApplyTypoBtn,
                                    enabled = !isBusy,
                                    onClick = {
                                        scope.launch {
                                            isBusy = true
                                            val res = withContext(Dispatchers.IO) {
                                                SystemFontStorage.applySystemTypography(
                                                    context,
                                                    service,
                                                    sysFontScale,
                                                    sysWeightAdj,
                                                    vivoWeight,
                                                )
                                            }
                                            liveStatus = withContext(Dispatchers.IO) {
                                                SystemFontStorage.readLiveStatus(context)
                                            }
                                            isBusy = false
                                            when (res) {
                                                is FontActionResult.Success -> {
                                                    refreshUiAfterFontReload()
                                                    Toast.makeText(
                                                        context,
                                                        strings.sfToastTypoApplied,
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                                is FontActionResult.Failed -> Toast.makeText(
                                                    context,
                                                    "${strings.sfToastFailedPrefix}: ${res.reason}",
                                                    Toast.LENGTH_LONG,
                                                ).show()
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    modifier = Modifier.weight(1.3f),
                                )
                                TextButton(
                                    text = strings.sfResetTypoBtn,
                                    enabled = !isBusy,
                                    onClick = {
                                        sysFontScale = 1.00f
                                        sysWeightAdj = 0
                                        vivoWeight = 550
                                        scope.launch {
                                            isBusy = true
                                            val res = withContext(Dispatchers.IO) {
                                                SystemFontStorage.applySystemTypography(
                                                    context,
                                                    service,
                                                    1.00f,
                                                    0,
                                                    550,
                                                )
                                            }
                                            liveStatus = withContext(Dispatchers.IO) {
                                                SystemFontStorage.readLiveStatus(context)
                                            }
                                            isBusy = false
                                            when (res) {
                                                is FontActionResult.Success -> {
                                                    refreshUiAfterFontReload()
                                                    Toast.makeText(
                                                        context,
                                                        strings.sfToastTypoApplied,
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                                is FontActionResult.Failed -> Toast.makeText(
                                                    context,
                                                    "${strings.sfToastFailedPrefix}: ${res.reason}",
                                                    Toast.LENGTH_LONG,
                                                ).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            // 6. Independent Status Bar & Marquee Font
            item(key = "sf_statusbar_font") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SmallTitle(text = strings.sfStatusBarFontSection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SwitchPreference(
                                title = strings.sfSbFontEnableTitle,
                                summary = strings.sfSbFontEnableDesc,
                                checked = sbFontEnabled,
                                onCheckedChange = { checked ->
                                    if (!checked) {
                                        sbFontEnabled = false
                                        scope.launch(Dispatchers.IO) {
                                            SystemFontStorage.applyStatusBarFont(context, service, false, null, patchOptions)
                                        }
                                        Toast.makeText(context, strings.sfToastSbFontDisabled, Toast.LENGTH_SHORT).show()
                                    } else {
                                        val entry = selectedEntry
                                        if (entry == null) {
                                            Toast.makeText(context, strings.sfToastPickFirst, Toast.LENGTH_SHORT).show()
                                            return@SwitchPreference
                                        }
                                        scope.launch {
                                            isBusy = true
                                            val res = withContext(Dispatchers.IO) {
                                                SystemFontStorage.applyStatusBarFont(context, service, true, entry, patchOptions)
                                            }
                                            isBusy = false
                                            when (res) {
                                                is FontActionResult.Success -> {
                                                    sbFontEnabled = true
                                                    sbFontName = entry.displayName
                                                    Toast.makeText(context, strings.sfToastSbFontApplied, Toast.LENGTH_SHORT).show()
                                                }
                                                is FontActionResult.Failed -> Toast.makeText(
                                                    context,
                                                    "${strings.sfToastFailedPrefix}: ${res.reason}",
                                                    Toast.LENGTH_LONG,
                                                ).show()
                                            }
                                        }
                                    }
                                },
                            )
                            if (sbFontEnabled && sbFontName.isNotEmpty()) {
                                Text(
                                    text = "${strings.sfSbFontActivePrefix}: $sbFontName",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                TextButton(
                                    text = strings.sfSbFontApplySelectedBtn,
                                    enabled = !isBusy && selectedEntry != null,
                                    onClick = {
                                        val entry = selectedEntry ?: return@TextButton
                                        scope.launch {
                                            isBusy = true
                                            val res = withContext(Dispatchers.IO) {
                                                SystemFontStorage.applyStatusBarFont(context, service, true, entry, patchOptions)
                                            }
                                            isBusy = false
                                            when (res) {
                                                is FontActionResult.Success -> {
                                                    sbFontEnabled = true
                                                    sbFontName = entry.displayName
                                                    Toast.makeText(context, strings.sfToastSbFontApplied, Toast.LENGTH_SHORT).show()
                                                }
                                                is FontActionResult.Failed -> Toast.makeText(
                                                    context,
                                                    "${strings.sfToastFailedPrefix}: ${res.reason}",
                                                    Toast.LENGTH_LONG,
                                                ).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }

            // 7. Compatibility & Safety Note
            item(key = "sf_note") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                ) {
                    Text(
                        text = strings.sfNote,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }
    }
}

/**
 * Renders live preview text with Android's native `TextView` + `Typeface.createFromFile()`
 * so HarfBuzz `ccmp` NFD->NFC composition and `hmtx`/`head`/`hhea` patches are previewed accurately.
 */
@Composable
private fun NativeFontPreviewBox(
    fontFile: File?,
    primaryColorArgb: Int,
    secondaryColorArgb: Int,
) {
    // Deliberately includes real Vivo OriginOS NFD sequences (`ô+\u0323`, `ê+\u0323`, `ư+\u0301`, `i+\u0300`, `ư+\u0303`)
    val lineTitle = "OriginHooks • Chế đô\u0323 siêu trò chơi"
    val lineBody = "Hiê\u0323u ư\u0301ng đèn màn hi\u0300nh • như\u0303ng tuỳ chỉnh mượt mà"
    val lineStatus = "08:00:00   32.4°C   100–800   92.50%"

    AndroidView(
        modifier = Modifier.fillMaxWidth(),
        factory = { ctx ->
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(
                    TextView(ctx).apply {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                        text = lineTitle
                    },
                )
                addView(
                    TextView(ctx).apply {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                        setPadding(0, 8, 0, 0)
                        text = lineBody
                    },
                )
                addView(
                    TextView(ctx).apply {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                        setPadding(0, 8, 0, 0)
                        text = lineStatus
                    },
                )
            }
        },
        update = { container ->
            val tf = fontFile?.takeIf { it.isFile }?.let { f ->
                runCatching { Typeface.createFromFile(f) }.getOrNull()
            } ?: Typeface.DEFAULT
            val boldTf = runCatching { Typeface.create(tf, Typeface.BOLD) }.getOrDefault(tf)
            (container.getChildAt(0) as? TextView)?.apply {
                setTextColor(primaryColorArgb)
                typeface = boldTf
            }
            (container.getChildAt(1) as? TextView)?.apply {
                setTextColor(primaryColorArgb)
                typeface = tf
            }
            (container.getChildAt(2) as? TextView)?.apply {
                setTextColor(secondaryColorArgb)
                typeface = tf
            }
        },
    )
}

@Composable
private fun FontBadgePill(
    text: String,
    accent: Color,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote1,
        fontWeight = FontWeight.Medium,
        color = accent,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun SliderSettingRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = valueText,
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.primary,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
