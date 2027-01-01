package com.originhooks.app.ui.miuix

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextOverflow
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
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.adaptive.TextField
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.originTopBarColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val ACTION_WINDOW_OVERLAY = "com.android.launcher3.WINDOW_OVERLAY"
private const val PKG_VIVO_HIBOARD = "com.vivo.hiboard"

private val GF_SCOPE_GREEN = Color(0xFF2E9E5B)
private val GF_SCOPE_WARN = Color(0xFFD97706)

private data class FeedProviderCandidate(
    val packageName: String,
    val label: String,
    val installed: Boolean,
    val hasOverlayService: Boolean,
    val isDefaultGoogle: Boolean,
)

private enum class CustomPackageStatus {
    EMPTY,
    VALID_SERVICE,
    INSTALLED_NO_SERVICE,
    NOT_INSTALLED,
}

private fun scanOverlayProviders(context: Context, defaultGoogleLabel: String): List<FeedProviderCandidate> {
    val pm = context.packageManager
    val flags = PackageManager.GET_META_DATA
    val discovered = LinkedHashMap<String, FeedProviderCandidate>()

    val googlePkg = FeatureRegistry.PKG_GOOGLE_APP
    val googleInstalled = runCatching { pm.getApplicationInfo(googlePkg, 0) }.isSuccess
    val googleHasService = hasWindowOverlayService(pm, googlePkg)
    discovered[googlePkg] = FeedProviderCandidate(
        packageName = googlePkg,
        label = defaultGoogleLabel,
        installed = googleInstalled,
        hasOverlayService = googleHasService,
        isDefaultGoogle = true,
    )

    val queries = listOf(
        Intent(ACTION_WINDOW_OVERLAY).setData(Uri.parse("app://${FeatureRegistry.PKG_BBK_LAUNCHER}:0")),
        Intent(ACTION_WINDOW_OVERLAY),
    )
    for (query in queries) {
        val matches = runCatching {
            @Suppress("DEPRECATION")
            pm.queryIntentServices(query, flags)
        }.getOrDefault(emptyList())
        for (ri in matches) {
            val svc = ri.serviceInfo ?: continue
            if (!svc.exported) continue
            val pkg = svc.packageName ?: continue
            if (pkg == PKG_VIVO_HIBOARD || pkg == context.packageName) continue
            if (pkg == googlePkg) {
                val cur = discovered[googlePkg]
                if (cur != null && !cur.hasOverlayService) {
                    discovered[googlePkg] = cur.copy(installed = true, hasOverlayService = true)
                }
                continue
            }
            if (discovered.containsKey(pkg)) continue
            val appLabel = runCatching {
                val appInfo = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(appInfo).toString().trim()
            }.getOrNull().orEmpty().ifEmpty { pkg }
            discovered[pkg] = FeedProviderCandidate(
                packageName = pkg,
                label = appLabel,
                installed = true,
                hasOverlayService = true,
                isDefaultGoogle = false,
            )
        }
    }

    return discovered.values.toList()
}

private fun hasWindowOverlayService(pm: PackageManager, pkg: String): Boolean {
    if (pkg.isBlank()) return false
    val withUri = Intent(ACTION_WINDOW_OVERLAY)
        .setPackage(pkg)
        .setData(Uri.parse("app://${FeatureRegistry.PKG_BBK_LAUNCHER}:0"))
    val noUri = Intent(ACTION_WINDOW_OVERLAY).setPackage(pkg)
    val foundWithUri = runCatching {
        @Suppress("DEPRECATION")
        pm.resolveService(withUri, 0)?.serviceInfo?.exported == true
    }.getOrDefault(false)
    if (foundWithUri) return true
    return runCatching {
        @Suppress("DEPRECATION")
        pm.resolveService(noUri, 0)?.serviceInfo?.exported == true
    }.getOrDefault(false)
}

private fun inspectCustomPackage(context: Context, pkg: String): CustomPackageStatus {
    val clean = pkg.trim()
    if (clean.isEmpty()) return CustomPackageStatus.EMPTY
    val pm = context.packageManager
    val installed = runCatching { pm.getApplicationInfo(clean, 0) }.isSuccess
    if (!installed) return CustomPackageStatus.NOT_INSTALLED
    return if (hasWindowOverlayService(pm, clean)) {
        CustomPackageStatus.VALID_SERVICE
    } else {
        CustomPackageStatus.INSTALLED_NO_SERVICE
    }
}

@Composable
fun GoogleFeedSettingsScreen(
    isFeatureEnabled: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onForceStop: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val xposedService = OriginHooksApplication.currentService
    val topBarState = rememberTopAppBarState()
    val scrollBehavior = MiuixScrollBehavior(topBarState)

    val scopeGranted = remember(xposedService) {
        HookPreferences.getGrantedScopes(xposedService).contains(FeatureRegistry.PKG_BBK_LAUNCHER)
    }

    var savedProvider by remember {
        mutableStateOf(HookPreferences.getGoogleFeedProvider(context, xposedService))
    }
    var customInput by remember { mutableStateOf(savedProvider) }
    var scanNonce by remember { mutableIntStateOf(0) }
    var providers by remember { mutableStateOf<List<FeedProviderCandidate>>(emptyList()) }

    val activePackage = savedProvider.ifEmpty { FeatureRegistry.PKG_GOOGLE_APP }
    val customStatus = remember(customInput, scanNonce) {
        inspectCustomPackage(context, customInput)
    }

    LaunchedEffect(scanNonce, strings.googleFeedProviderDefaultLabel) {
        providers = withContext(Dispatchers.IO) {
            scanOverlayProviders(context, strings.googleFeedProviderDefaultLabel)
        }
    }

    fun selectProvider(pkg: String) {
        val normalized = if (pkg == FeatureRegistry.PKG_GOOGLE_APP) "" else pkg.trim()
        savedProvider = normalized
        customInput = normalized
        HookPreferences.setGoogleFeedProvider(context, xposedService, normalized)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = strings.featGoogleFeedTitle,
                color = originTopBarColor(),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = AppIcons.Back,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { scanNonce++ }) {
                        Icon(
                            imageVector = AppIcons.Refresh,
                            contentDescription = strings.googleFeedRescanBtn,
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 28.dp,
                start = 12.dp,
                end = 12.dp,
            ),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featGoogleFeedTitle,
                        summary = strings.featGoogleFeedDesc,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (scopeGranted) GF_SCOPE_GREEN else GF_SCOPE_WARN),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (scopeGranted) {
                                    "${strings.googleFeedScopeReady} • ${FeatureRegistry.PKG_BBK_LAUNCHER}"
                                } else {
                                    strings.googleFeedScopeMissing
                                },
                                style = MiuixTheme.textStyles.body2,
                                color = if (scopeGranted) GF_SCOPE_GREEN else GF_SCOPE_WARN,
                            )
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = strings.googleFeedProviderSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    providers.forEachIndexed { idx, candidate ->
                        if (idx > 0) HorizontalDivider()
                        val selected = activePackage == candidate.packageName
                        ProviderRow(
                            candidate = candidate,
                            selected = selected,
                            readyLabel = strings.googleFeedReadyBadge,
                            notInstalledLabel = strings.googleFeedNotInstalledBadge,
                            onClick = { selectProvider(candidate.packageName) },
                        )
                    }

                    val hasThirdParty = providers.any { !it.isDefaultGoogle }
                    if (!hasThirdParty) {
                        HorizontalDivider()
                        Text(
                            text = strings.googleFeedNoThirdPartyFound,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = strings.googleFeedCustomSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TextField(
                            value = customInput,
                            onValueChange = { customInput = it },
                            label = strings.googleFeedCustomLabel,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (customInput.isBlank()) {
                            Text(
                                text = strings.googleFeedCustomPlaceholder,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        } else {
                            val (statusText, statusColor) = when (customStatus) {
                                CustomPackageStatus.VALID_SERVICE ->
                                    strings.googleFeedCustomValid to GF_SCOPE_GREEN
                                CustomPackageStatus.INSTALLED_NO_SERVICE ->
                                    strings.googleFeedCustomNoService to GF_SCOPE_WARN
                                CustomPackageStatus.NOT_INSTALLED ->
                                    strings.googleFeedCustomNotInstalled to GF_SCOPE_WARN
                                CustomPackageStatus.EMPTY ->
                                    "" to MiuixTheme.colorScheme.onSurfaceVariantSummary
                            }
                            if (statusText.isNotEmpty()) {
                                Text(
                                    text = statusText,
                                    style = MiuixTheme.textStyles.body2,
                                    color = statusColor,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            TextButton(
                                text = strings.googleFeedApplyBtn,
                                onClick = { selectProvider(customInput) },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = strings.googleFeedResetBtn,
                                onClick = { selectProvider(FeatureRegistry.PKG_GOOGLE_APP) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = strings.googleFeedNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        TextButton(
                            text = strings.googleFeedRestartLauncherBtn,
                            onClick = { onForceStop(listOf(FeatureRegistry.PKG_BBK_LAUNCHER)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderRow(
    candidate: FeedProviderCandidate,
    selected: Boolean,
    readyLabel: String,
    notInstalledLabel: String,
    onClick: () -> Unit,
) {
    val badgeColor = if (candidate.hasOverlayService) GF_SCOPE_GREEN else GF_SCOPE_WARN
    val badgeText = if (candidate.hasOverlayService) readyLabel else notInstalledLabel
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(
                    if (selected) MiuixTheme.colorScheme.primary else Color.Transparent,
                )
                .border(
                    width = 1.5.dp,
                    color = if (selected) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                    },
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MiuixTheme.colorScheme.onPrimary),
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = candidate.label,
                style = MiuixTheme.textStyles.body1,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = candidate.packageName,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(badgeColor.copy(alpha = 0.14f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(
                text = badgeText,
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Medium,
                color = badgeColor,
                maxLines = 1,
            )
        }
    }
}
