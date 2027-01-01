package com.originhooks.app.ui.miuix

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog as MaterialAlertDialog
import androidx.compose.material3.ButtonDefaults as MaterialButtonDefaults
import androidx.compose.material3.FilledTonalButton as MaterialFilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface as MaterialSurface
import androidx.compose.material3.Text as MaterialText
import androidx.compose.material3.TextButton as MaterialTextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.diagnostics.FeatureScopeCatalog
import com.originhooks.app.model.AppUiStyle
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.model.FeatureRuntimeState
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.AppStrings
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.OriginHooksUiState
import com.originhooks.app.ui.theme.LocalCustomTextColor
import com.originhooks.app.ui.theme.LocalIsDarkTheme
import com.originhooks.app.ui.theme.LocalUiStyle
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class ForceStopTargetApp(
    val packageName: String,
    val displayName: String,
    val enabledFeatureTitles: List<String>,
    val isScopeGranted: Boolean,
    val isSystemUi: Boolean,
    val priority: Int,
)

private data class QuickForceStopCatalog(
    val activeTargets: List<ForceStopTargetApp>,
    val otherInstalledTargets: List<ForceStopTargetApp>,
) {
    val activeNonSystemUi: List<ForceStopTargetApp>
        get() = activeTargets.filterNot { it.isSystemUi }
}

private val ORDERED_FORCE_STOP_PACKAGES = listOf(
    FeatureRegistry.PKG_BBK_LAUNCHER,
    FeatureRegistry.PKG_VIVO_GAMECUBE,
    FeatureRegistry.PKG_VIVO_GAMEWATCH,
    FeatureRegistry.PKG_VIVO_CAMERA,
    FeatureRegistry.PKG_VIVO_MUSIC_WIDGET,
    FeatureRegistry.PKG_VIVO_NIGHTPEARL,
    FeatureRegistry.PKG_VIVO_AOD,
    FeatureRegistry.PKG_VIVO_FINGERPRINTUI,
    FeatureRegistry.PKG_SETTINGS,
    FeatureRegistry.PKG_VIVO_SMARTSHOT,
    FeatureRegistry.PKG_PACKAGE_INSTALLER,
    FeatureRegistry.PKG_EXTERNAL_STORAGE,
    FeatureRegistry.PKG_DOCUMENTSUI,
    FeatureRegistry.PKG_GOOGLE_DOCUMENTSUI,
    FeatureRegistry.PKG_BBK_UPDATER,
    FeatureRegistry.PKG_VIVO_UPSLIDE,
    FeatureRegistry.PKG_VIVO_RECENTS,
    FeatureRegistry.PKG_VIVO_MOODCUBE,
    FeatureRegistry.PKG_BBK_THEME,
    FeatureRegistry.PKG_GOOGLE_APP,
    FeatureRegistry.PKG_VIVO_SPS,
    FeatureRegistry.PKG_VIVO_DAEMON,
    FeatureRegistry.PKG_AOSP_LAUNCHER,
    FeatureRegistry.PKG_SYSTEMUI,
)

internal fun normalizeForceStopPackage(pkg: String): String? = when (pkg) {
    FeatureRegistry.PKG_SYSTEM,
    "android",
    FeatureRegistry.PKG_GMS,
    -> null
    // SystemUIPlugin loads directly inside com.android.systemui's process.
    FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN -> FeatureRegistry.PKG_SYSTEMUI
    else -> pkg.takeIf { it in ORDERED_FORCE_STOP_PACKAGES }
}

internal fun friendlyPackageLabel(pkg: String, strings: AppStrings): String = when (pkg) {
    FeatureRegistry.PKG_SYSTEMUI -> strings.qfsPkgSystemUi
    FeatureRegistry.PKG_BBK_LAUNCHER -> strings.qfsPkgLauncher
    FeatureRegistry.PKG_AOSP_LAUNCHER -> "AOSP Launcher"
    FeatureRegistry.PKG_VIVO_GAMECUBE -> strings.qfsPkgGameCube
    FeatureRegistry.PKG_VIVO_GAMEWATCH -> "GameWatch"
    FeatureRegistry.PKG_VIVO_CAMERA -> strings.qfsPkgCamera
    FeatureRegistry.PKG_VIVO_MUSIC_WIDGET -> strings.qfsPkgOriginPlayer
    FeatureRegistry.PKG_VIVO_NIGHTPEARL -> strings.qfsPkgNightPearlAod
    FeatureRegistry.PKG_VIVO_AOD -> strings.qfsPkgVivoAod
    FeatureRegistry.PKG_VIVO_FINGERPRINTUI -> strings.qfsPkgFingerprintUi
    FeatureRegistry.PKG_SETTINGS -> strings.qfsPkgSettings
    FeatureRegistry.PKG_VIVO_SMARTSHOT -> strings.qfsPkgSmartShot
    FeatureRegistry.PKG_PACKAGE_INSTALLER -> strings.qfsPkgPackageInstaller
    FeatureRegistry.PKG_EXTERNAL_STORAGE -> "External Storage"
    FeatureRegistry.PKG_DOCUMENTSUI -> "Files (DocumentsUI)"
    FeatureRegistry.PKG_GOOGLE_DOCUMENTSUI -> "Files (Google)"
    FeatureRegistry.PKG_BBK_UPDATER -> strings.qfsPkgSystemUpdate
    FeatureRegistry.PKG_VIVO_UPSLIDE -> strings.qfsPkgUpSlide
    FeatureRegistry.PKG_VIVO_RECENTS -> strings.qfsPkgRecents
    FeatureRegistry.PKG_VIVO_MOODCUBE -> "MoodCube"
    FeatureRegistry.PKG_BBK_THEME -> "Themes"
    FeatureRegistry.PKG_GOOGLE_APP -> "Google"
    FeatureRegistry.PKG_VIVO_SPS -> "Vivo SPS"
    FeatureRegistry.PKG_VIVO_DAEMON -> "Vivo Daemon"
    else -> pkg
}

private fun loadInstalledForceStopPackages(context: Context): Set<String> {
    val pm = context.packageManager
    val installed = LinkedHashSet<String>()
    for (pkg in ORDERED_FORCE_STOP_PACKAGES) {
        val exists = runCatching {
            pm.getPackageInfo(pkg, PackageManager.MATCH_SYSTEM_ONLY)
            true
        }.getOrElse {
            runCatching {
                pm.getPackageInfo(pkg, 0)
                true
            }.getOrDefault(false)
        }
        if (exists) installed.add(pkg)
    }
    return installed
}

private fun buildQuickForceStopCatalog(
    installedPackages: Set<String>,
    features: List<FeatureRuntimeState>,
    grantedScopes: Set<String>,
    strings: AppStrings,
): QuickForceStopCatalog {
    val featureTitlesByPkg = LinkedHashMap<String, MutableList<String>>()

    for (runtime in features) {
        if (!runtime.isEnabled) continue
        val f = runtime.feature
        val spec = FeatureScopeCatalog.specFor(f.id, f.targetPackage)
        val rawScopes = LinkedHashSet<String>()
        rawScopes.addAll(spec.requiredScopes)
        for (opt in spec.optionalScopes) {
            val includeOptional = FeatureScopeCatalog.isScopeGranted(opt, grantedScopes) ||
                (f.id == FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP && opt == FeatureRegistry.PKG_VIVO_MUSIC_WIDGET)
            if (includeOptional) rawScopes.add(opt)
        }
        val title = f.titleProvider(strings)
        for (raw in rawScopes) {
            val normalized = normalizeForceStopPackage(raw) ?: continue
            if (normalized !in installedPackages) continue
            val list = featureTitlesByPkg.getOrPut(normalized) { mutableListOf() }
            if (title !in list) list.add(title)
        }
    }

    fun toTarget(pkg: String, titles: List<String>): ForceStopTargetApp {
        val isSysUi = pkg == FeatureRegistry.PKG_SYSTEMUI
        val granted = if (isSysUi) {
            FeatureScopeCatalog.isScopeGranted(FeatureRegistry.PKG_SYSTEMUI, grantedScopes) ||
                FeatureScopeCatalog.isScopeGranted(FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN, grantedScopes)
        } else {
            FeatureScopeCatalog.isScopeGranted(pkg, grantedScopes)
        }
        return ForceStopTargetApp(
            packageName = pkg,
            displayName = friendlyPackageLabel(pkg, strings),
            enabledFeatureTitles = titles,
            isScopeGranted = granted,
            isSystemUi = isSysUi,
            priority = ORDERED_FORCE_STOP_PACKAGES.indexOf(pkg).let { if (it >= 0) it else 999 },
        )
    }

    val active = featureTitlesByPkg.entries
        .map { (pkg, titles) -> toTarget(pkg, titles) }
        .sortedWith(
            compareBy<ForceStopTargetApp> { it.isSystemUi }
                .thenByDescending { it.enabledFeatureTitles.size }
                .thenBy { it.priority },
        )

    val activeSet = featureTitlesByPkg.keys
    val others = ORDERED_FORCE_STOP_PACKAGES
        .filter { it in installedPackages && it !in activeSet }
        .map { pkg -> toTarget(pkg, emptyList()) }

    return QuickForceStopCatalog(
        activeTargets = active,
        otherInstalledTargets = others,
    )
}

@Composable
fun QuickForceStopDialog(
    state: OriginHooksUiState,
    onForceStop: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val installed = remember(context) { loadInstalledForceStopPackages(context) }
    val catalog = remember(installed, state.features, state.grantedScopes, strings) {
        buildQuickForceStopCatalog(installed, state.features, state.grantedScopes, strings)
    }
    val isMaterial = LocalUiStyle.current == AppUiStyle.MATERIAL
    var showOthers by remember(catalog.activeTargets.isEmpty()) {
        mutableStateOf(catalog.activeTargets.isEmpty())
    }
    var stoppedPackages by remember { mutableStateOf(emptySet<String>()) }

    LaunchedEffect(stoppedPackages) {
        if (stoppedPackages.isNotEmpty()) {
            delay(2_200L)
            stoppedPackages = emptySet()
        }
    }

    val activeNonSysUi = catalog.activeNonSystemUi
    val sysUiJustStopped = FeatureRegistry.PKG_SYSTEMUI in stoppedPackages
    val isDark = LocalIsDarkTheme.current
    val warnAmber = if (isDark) Color(0xFFF59E0B) else Color(0xFFB45309)

    fun triggerStop(pkgs: List<String>) {
        onForceStop(pkgs)
        if (state.isSystemScopeGranted) {
            stoppedPackages = stoppedPackages + pkgs
        }
    }

    if (isMaterial) {
        val opaqueBg = if (LocalCustomTextColor.current != null) {
            MaterialTheme.colorScheme.background.copy(alpha = 1f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 1f)
        }
        MaterialAlertDialog(
            onDismissRequest = onDismiss,
            shape = RoundedCornerShape(28.dp),
            containerColor = opaqueBg,
            title = {
                MaterialText(
                    text = strings.qfsDialogTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                QuickForceStopDialogBody(
                    state = state,
                    catalog = catalog,
                    showOthers = showOthers,
                    onToggleOthers = { showOthers = !showOthers },
                    stoppedPackages = stoppedPackages,
                    isMaterial = true,
                    onStopSingle = { triggerStop(listOf(it)) },
                )
            },
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MaterialFilledTonalButton(
                            onClick = { triggerStop(listOf(FeatureRegistry.PKG_SYSTEMUI)) },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp),
                            colors = MaterialButtonDefaults.filledTonalButtonColors(
                                containerColor = warnAmber.copy(alpha = 0.18f),
                                contentColor = warnAmber,
                            ),
                            modifier = Modifier.weight(0.95f, fill = false),
                        ) {
                            MaterialText(
                                text = if (sysUiJustStopped) {
                                    "✓ ${strings.qfsRestartSystemUiShortBtn}"
                                } else {
                                    strings.qfsRestartSystemUiShortBtn
                                },
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (state.isSystemScopeGranted && activeNonSysUi.isNotEmpty()) {
                            MaterialFilledTonalButton(
                                onClick = { triggerStop(activeNonSysUi.map { it.packageName }) },
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1.35f, fill = false),
                            ) {
                                MaterialText(
                                    text = String.format(strings.qfsStopAllBtnFmt, activeNonSysUi.size),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    MaterialTextButton(
                        onClick = onDismiss,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        MaterialText(
                            text = strings.done,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            },
        )
    } else {
        OverlayDialog(
            title = strings.qfsDialogTitle,
            show = true,
            onDismissRequest = onDismiss,
        ) {
            QuickForceStopDialogBody(
                state = state,
                catalog = catalog,
                showOthers = showOthers,
                onToggleOthers = { showOthers = !showOthers },
                stoppedPackages = stoppedPackages,
                isMaterial = false,
                onStopSingle = { triggerStop(listOf(it)) },
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    text = if (sysUiJustStopped) {
                        "✓ ${strings.qfsRestartSystemUiShortBtn}"
                    } else {
                        strings.qfsRestartSystemUiShortBtn
                    },
                    onClick = { triggerStop(listOf(FeatureRegistry.PKG_SYSTEMUI)) },
                    colors = ButtonDefaults.textButtonColors(),
                    modifier = Modifier.weight(1f),
                )
                if (state.isSystemScopeGranted && activeNonSysUi.isNotEmpty()) {
                    TextButton(
                        text = String.format(strings.qfsStopAllBtnFmt, activeNonSysUi.size),
                        onClick = { triggerStop(activeNonSysUi.map { it.packageName }) },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1.35f),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            TextButton(
                text = strings.done,
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun QuickForceStopDialogBody(
    state: OriginHooksUiState,
    catalog: QuickForceStopCatalog,
    showOthers: Boolean,
    onToggleOthers: () -> Unit,
    stoppedPackages: Set<String>,
    isMaterial: Boolean,
    onStopSingle: (String) -> Unit,
) {
    val strings = LocalAppStrings.current
    val warnAmber = Color(0xFFD97706)
    val onSurface = if (isMaterial) MaterialTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurface
    val onVariant = if (isMaterial) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    val rowBg = if (isMaterial) {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
    } else {
        MiuixTheme.colorScheme.surfaceContainerHigh
    }
    val accent = if (isMaterial) MaterialTheme.colorScheme.primary else MiuixTheme.colorScheme.primary

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 420.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!state.isSystemScopeGranted) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(warnAmber.copy(alpha = 0.14f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = AppIcons.Info,
                    contentDescription = null,
                    tint = warnAmber,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = strings.qfsNoSystemScopeHint,
                    fontSize = 12.sp,
                    color = onSurface,
                    lineHeight = 16.sp,
                )
            }
        }

        if (catalog.activeTargets.isNotEmpty()) {
            Text(
                text = strings.qfsActiveSectionTitle,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                modifier = Modifier.padding(top = 2.dp, start = 2.dp),
            )
            catalog.activeTargets.forEach { app ->
                QuickForceStopAppRow(
                    app = app,
                    justStopped = app.packageName in stoppedPackages,
                    rowBg = rowBg,
                    onSurface = onSurface,
                    onVariant = onVariant,
                    accent = accent,
                    onStop = { onStopSingle(app.packageName) },
                )
            }
        } else {
            Text(
                text = strings.qfsNoActiveTargetsHint,
                fontSize = 13.sp,
                color = onVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }

        if (catalog.otherInstalledTargets.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleOthers)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = String.format(strings.qfsOtherSectionFmt, catalog.otherInstalledTargets.size),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = onVariant,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (showOthers) AppIcons.ChevronDown else AppIcons.ChevronRight,
                    contentDescription = null,
                    tint = onVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
            AnimatedVisibility(visible = showOthers) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    catalog.otherInstalledTargets.forEach { app ->
                        QuickForceStopAppRow(
                            app = app,
                            justStopped = app.packageName in stoppedPackages,
                            rowBg = rowBg,
                            onSurface = onSurface,
                            onVariant = onVariant,
                            accent = accent,
                            onStop = { onStopSingle(app.packageName) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickForceStopAppRow(
    app: ForceStopTargetApp,
    justStopped: Boolean,
    rowBg: Color,
    onSurface: Color,
    onVariant: Color,
    accent: Color,
    onStop: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val isDark = LocalIsDarkTheme.current
    val warnAmber = if (isDark) Color(0xFFF59E0B) else Color(0xFFB45309)
    val okGreen = if (isDark) Color(0xFF4ADE80) else Color(0xFF16A34A)
    val pillBg = when {
        justStopped -> okGreen.copy(alpha = 0.18f)
        app.isSystemUi -> warnAmber.copy(alpha = 0.18f)
        else -> accent.copy(alpha = 0.16f)
    }
    val pillFg = when {
        justStopped -> okGreen
        app.isSystemUi -> warnAmber
        else -> accent
    }

    MaterialSurface(
        shape = RoundedCornerShape(14.dp),
        color = rowBg,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = app.displayName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!app.isScopeGranted && app.enabledFeatureTitles.isNotEmpty()) {
                        Text(
                            text = strings.qfsScopeMissingTag,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = warnAmber,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(warnAmber.copy(alpha = 0.14f))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
                Text(
                    text = app.packageName,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = onVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (app.enabledFeatureTitles.isNotEmpty()) {
                    val preview = app.enabledFeatureTitles.take(2).joinToString(" · ")
                    val suffix = if (app.enabledFeatureTitles.size > 2) {
                        " +${app.enabledFeatureTitles.size - 2}"
                    } else {
                        ""
                    }
                    Text(
                        text = if (app.isSystemUi) {
                            "${app.enabledFeatureTitles.size} · $preview$suffix · ${strings.qfsSystemUiReloadNote}"
                        } else {
                            "${app.enabledFeatureTitles.size} · $preview$suffix"
                        },
                        fontSize = 11.sp,
                        color = onVariant.copy(alpha = 0.88f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else if (app.isSystemUi) {
                    Text(
                        text = strings.qfsSystemUiReloadNote,
                        fontSize = 11.sp,
                        color = onVariant.copy(alpha = 0.88f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(pillBg)
                    .border(
                        width = 0.6.dp,
                        color = pillFg.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(10.dp),
                    )
                    .clickable(onClick = onStop)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (justStopped) "✓" else strings.qfsStopSingleBtn,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = pillFg,
                    maxLines = 1,
                )
            }
        }
    }
}
