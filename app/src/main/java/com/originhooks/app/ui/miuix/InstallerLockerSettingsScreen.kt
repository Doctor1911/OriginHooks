package com.originhooks.app.ui.miuix

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.originTopBarColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class InstallerActivityCandidate(
    val packageName: String,
    val activityName: String,
    val label: String,
    val icon: ImageBitmap?,
    val hasMultipleActivities: Boolean,
) {
    val shortActivityName: String
        get() = activityName.substringAfterLast('.')
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun InstallerLockerSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemScopeGranted: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var targetPkg by remember { mutableStateOf(HookPreferences.getIlTargetPackage(context, service)) }
    var targetActivity by remember { mutableStateOf(HookPreferences.getIlTargetActivity(context, service)) }
    var forceComponent by remember { mutableStateOf(HookPreferences.isIlForceComponentEnabled(context, service)) }
    var interceptSession by remember { mutableStateOf(HookPreferences.isIlInterceptSessionEnabled(context, service)) }
    var interceptUninstall by remember {
        mutableStateOf(HookPreferences.isIlInterceptUninstallEnabled(context, service))
    }
    var fixUriPerm by remember { mutableStateOf(HookPreferences.isIlFixUriPermissionEnabled(context, service)) }
    var candidates by remember { mutableStateOf<List<InstallerActivityCandidate>>(emptyList()) }

    LaunchedEffect(Unit) {
        candidates = withContext(Dispatchers.IO) {
            loadInstallerActivityCandidates(context.packageManager)
        }
    }

    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.featInstallerLockerTitle,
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
            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featInstallerLockerTitle,
                        summary = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = "system",
                        value = if (isSystemScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemScopeGranted) activeGreen else warnAmber,
                    )
                }
            }

            item {
                SmallTitle(text = strings.ilTargetSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    // System Default option (clears locked installer)
                    val isDefaultSelected = targetPkg.isEmpty()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {
                                    targetPkg = ""
                                    targetActivity = ""
                                    forceComponent = false
                                    HookPreferences.setIlTargetPackage(context, service, "")
                                    HookPreferences.setIlTargetActivity(context, service, "")
                                    HookPreferences.setIlForceComponentEnabled(context, service, false)
                                },
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.ilSystemDefaultTitle,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = if (isDefaultSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isDefaultSelected) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = strings.ilSystemDefaultDesc,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (isDefaultSelected) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "✓",
                                style = MiuixTheme.textStyles.title4,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                    }

                    if (candidates.isEmpty()) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BasicComponent {
                            Text(
                                text = strings.ilNoInstallersFound,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    } else {
                        candidates.forEach { item ->
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            val isSelected = targetPkg == item.packageName &&
                                (targetActivity.isEmpty() || targetActivity == item.activityName)
                            val isForced = isSelected && forceComponent && targetActivity == item.activityName
                            val subtitle = buildString {
                                append(item.packageName)
                                if (item.hasMultipleActivities) {
                                    append(" • .")
                                    append(item.shortActivityName)
                                }
                                if (isForced) {
                                    append(" • Force")
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = {
                                            // Auto-enable Force Component when picking a specific Activity
                                            // from a multi-activity app (e.g. AppManager's "Cài đặt" vs Scanner).
                                            val autoForce = item.hasMultipleActivities
                                            targetPkg = item.packageName
                                            targetActivity = item.activityName
                                            forceComponent = autoForce
                                            HookPreferences.setIlTargetPackage(context, service, item.packageName)
                                            HookPreferences.setIlTargetActivity(context, service, item.activityName)
                                            HookPreferences.setIlForceComponentEnabled(context, service, autoForce)
                                        },
                                        onLongClick = {
                                            val nextForce = if (isSelected) !forceComponent else true
                                            targetPkg = item.packageName
                                            targetActivity = item.activityName
                                            forceComponent = nextForce
                                            HookPreferences.setIlTargetPackage(context, service, item.packageName)
                                            HookPreferences.setIlTargetActivity(context, service, item.activityName)
                                            HookPreferences.setIlForceComponentEnabled(context, service, nextForce)
                                        },
                                    )
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (item.icon != null) {
                                    Image(
                                        bitmap = item.icon,
                                        contentDescription = item.label,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(9.dp)),
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.label,
                                        style = MiuixTheme.textStyles.body1,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isSelected) {
                                            MiuixTheme.colorScheme.primary
                                        } else {
                                            MiuixTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = subtitle,
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (isSelected) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isForced) "★" else "✓",
                                        style = MiuixTheme.textStyles.title4,
                                        fontWeight = FontWeight.Bold,
                                        color = MiuixTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                SmallTitle(text = strings.ilOptionsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.ilInterceptSessionTitle,
                        summary = strings.ilInterceptSessionDesc,
                        checked = interceptSession,
                        onCheckedChange = { checked ->
                            interceptSession = checked
                            HookPreferences.setIlInterceptSessionEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.ilInterceptUninstallTitle,
                        summary = strings.ilInterceptUninstallDesc,
                        checked = interceptUninstall,
                        onCheckedChange = { checked ->
                            interceptUninstall = checked
                            HookPreferences.setIlInterceptUninstallEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.ilForceComponentTitle,
                        summary = if (forceComponent && targetActivity.isNotEmpty()) {
                            targetActivity.substringAfterLast('.')
                        } else {
                            strings.ilForceComponentDesc
                        },
                        checked = forceComponent,
                        onCheckedChange = { checked ->
                            forceComponent = checked
                            HookPreferences.setIlForceComponentEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.ilFixUriPermTitle,
                        summary = strings.ilFixUriPermDesc,
                        checked = fixUriPerm,
                        onCheckedChange = { checked ->
                            fixUriPerm = checked
                            HookPreferences.setIlFixUriPermissionEnabled(context, service, checked)
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.ilNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
private fun loadInstallerActivityCandidates(pm: PackageManager): List<InstallerActivityCandidate> {
    val probeUri = Uri.parse("content://originhooks.probe/sample.apk")
    val mime = "application/vnd.android.package-archive"
    val intents = listOf(
        Intent(Intent.ACTION_VIEW).setDataAndType(probeUri, mime),
        Intent(Intent.ACTION_INSTALL_PACKAGE).setDataAndType(probeUri, mime),
        Intent("android.content.pm.action.CONFIRM_INSTALL"),
    )

    // Keep EVERY exported APK-handling Activity separately (e.g. AppManager exposes "Cài đặt",
    // "Trình quét", "Trình xem Manifest", etc. as distinct Activities under the same package).
    data class RawEntry(
        val pkg: String,
        val act: String,
        val label: String,
        val icon: ImageBitmap?,
    )

    val byComponent = LinkedHashMap<Pair<String, String>, RawEntry>()
    val countByPkg = HashMap<String, Int>()

    for (intent in intents) {
        val resolved = runCatching {
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        }.getOrDefault(emptyList())
        for (ri in resolved) {
            val ai = ri.activityInfo ?: continue
            if (!ai.enabled) continue
            val key = ai.packageName to ai.name
            if (byComponent.containsKey(key)) continue
            val label = runCatching {
                ri.loadLabel(pm).toString().takeIf { it.isNotBlank() }
            }.getOrNull() ?: ai.name.substringAfterLast('.')
            val icon = runCatching {
                ri.loadIcon(pm).toBitmap(96, 96).asImageBitmap()
            }.getOrNull()
            byComponent[key] = RawEntry(ai.packageName, ai.name, label, icon)
            countByPkg[ai.packageName] = (countByPkg[ai.packageName] ?: 0) + 1
        }
    }

    return byComponent.values.map { raw ->
        InstallerActivityCandidate(
            packageName = raw.pkg,
            activityName = raw.act,
            label = raw.label,
            icon = raw.icon,
            hasMultipleActivities = (countByPkg[raw.pkg] ?: 1) > 1,
        )
    }.sortedWith(
        compareBy<InstallerActivityCandidate> { it.label.lowercase() }
            .thenBy { it.packageName.lowercase() },
    )
}
