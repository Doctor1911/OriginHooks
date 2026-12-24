package com.originhooks.app.ui.miuix

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.MutatePriority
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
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
import com.originhooks.app.ui.AppStrings
import com.originhooks.app.ui.LocalAppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.adaptive.TextField
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.ui.adaptive.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import com.originhooks.app.ui.adaptive.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class SimpleAppEntry(
    val packageName: String,
    val label: String,
    val launchable: Boolean,
)

private data class ActivityOption(
    val className: String,
    val shortName: String,
    val label: String,
)

private val sbDtAppIconCache = LruCache<String, ImageBitmap>(120)

@Composable
fun StatusBarDoubleTapSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemUiScopeGranted: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var leftAction by remember { mutableStateOf(HookPreferences.getSbDoubleTapLeftAction(context, service)) }
    var rightAction by remember { mutableStateOf(HookPreferences.getSbDoubleTapRightAction(context, service)) }
    var leftTarget by remember { mutableStateOf(HookPreferences.getSbDoubleTapLeftTarget(context, service)) }
    var rightTarget by remember { mutableStateOf(HookPreferences.getSbDoubleTapRightTarget(context, service)) }
    var hapticEnabled by remember { mutableStateOf(HookPreferences.isSbDoubleTapHaptic(context, service)) }

    // Sub-screen picker state: null = main screen, true = editing left, false = editing right
    var pickerForLeft by remember { mutableStateOf<Boolean?>(null) }

    val editingLeft = pickerForLeft
    if (editingLeft != null) {
        AppAndActivityPickerSubScreen(
            context = context,
            strings = strings,
            initialTarget = if (editingLeft) leftTarget else rightTarget,
            onDismiss = { pickerForLeft = null },
            onSelect = { target ->
                if (editingLeft) {
                    leftTarget = target
                    HookPreferences.setSbDoubleTapLeftTarget(context, service, target)
                    if (leftAction != HookPreferences.SB_DT_ACTION_LAUNCH_ACTIVITY) {
                        leftAction = HookPreferences.SB_DT_ACTION_LAUNCH_ACTIVITY
                        HookPreferences.setSbDoubleTapLeftAction(context, service, leftAction)
                    }
                } else {
                    rightTarget = target
                    HookPreferences.setSbDoubleTapRightTarget(context, service, target)
                    if (rightAction != HookPreferences.SB_DT_ACTION_LAUNCH_ACTIVITY) {
                        rightAction = HookPreferences.SB_DT_ACTION_LAUNCH_ACTIVITY
                        HookPreferences.setSbDoubleTapRightAction(context, service, rightAction)
                    }
                }
                pickerForLeft = null
            },
        )
        return
    }

    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.sbDtEditorTitle,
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
                    SimpleStatusRow(
                        label = strings.sbDtEditorTitle,
                        value = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        color = if (isFeatureEnabled) activeGreen else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = strings.systemUiScopeLabel,
                        value = if (isSystemUiScopeGranted) strings.systemUiScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemUiScopeGranted) activeGreen else warnAmber,
                    )
                }
            }

            // Left Half (0% - 50%)
            item {
                SmallTitle(text = strings.sbDtLeftSection)
                ActionPickerCard(
                    selectedAction = leftAction,
                    selectedTarget = leftTarget,
                    strings = strings,
                    onSelectAction = { act ->
                        leftAction = act
                        HookPreferences.setSbDoubleTapLeftAction(context, service, act)
                        if (act == HookPreferences.SB_DT_ACTION_LAUNCH_ACTIVITY && leftTarget.isBlank()) {
                            pickerForLeft = true
                        }
                    },
                    onPickTarget = { pickerForLeft = true },
                )
            }

            // Right Half (50% - 100%)
            item {
                SmallTitle(text = strings.sbDtRightSection)
                ActionPickerCard(
                    selectedAction = rightAction,
                    selectedTarget = rightTarget,
                    strings = strings,
                    onSelectAction = { act ->
                        rightAction = act
                        HookPreferences.setSbDoubleTapRightAction(context, service, act)
                        if (act == HookPreferences.SB_DT_ACTION_LAUNCH_ACTIVITY && rightTarget.isBlank()) {
                            pickerForLeft = false
                        }
                    },
                    onPickTarget = { pickerForLeft = false },
                )
            }

            // Haptic toggle + Note
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.sbDtHapticTitle,
                        summary = strings.sbDtHapticDesc,
                        checked = hapticEnabled,
                        onCheckedChange = { checked ->
                            hapticEnabled = checked
                            HookPreferences.setSbDoubleTapHaptic(context, service, checked)
                        },
                    )
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Text(
                            text = strings.sbDtNote,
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
private fun ActionPickerCard(
    selectedAction: String,
    selectedTarget: String,
    strings: AppStrings,
    onSelectAction: (String) -> Unit,
    onPickTarget: () -> Unit,
) {
    val options = listOf(
        HookPreferences.SB_DT_ACTION_NONE to strings.sbDtActionNone,
        HookPreferences.SB_DT_ACTION_SLEEP to strings.sbDtActionSleep,
        HookPreferences.SB_DT_ACTION_SCREENSHOT to strings.sbDtActionScreenshot,
        HookPreferences.SB_DT_ACTION_SCREEN_RECORD to strings.sbDtActionScreenRecord,
        HookPreferences.SB_DT_ACTION_FLASHLIGHT to strings.sbDtActionFlashlight,
        HookPreferences.SB_DT_ACTION_LAUNCH_ACTIVITY to strings.sbDtActionLaunchActivity,
    )

    Card(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { idx, (key, label) ->
            if (idx > 0) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            }
            val selected = selectedAction == key
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectAction(key) }
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Icon(
                        imageVector = AppIcons.Check,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.primary,
                    )
                }
            }
        }

        if (selectedAction == HookPreferences.SB_DT_ACTION_LAUNCH_ACTIVITY) {
            val context = LocalContext.current
            val displayTarget = remember(selectedTarget) {
                formatCustomTargetDisplay(context, selectedTarget)
            }
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPickTarget() }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.sbDtTargetLabel,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = displayTarget.ifBlank { strings.sbDtTargetNotSet },
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.Medium,
                        color = if (selectedTarget.isBlank()) Color(0xFFD97706) else MiuixTheme.colorScheme.primary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                TextButton(
                    text = strings.sbDtPickTargetBtn,
                    onClick = onPickTarget,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}

/**
 * Formats a stored custom launch target ("pkg" or "pkg/className") into a readable label
 * showing the human-readable Activity/App name alongside the component identifier.
 */
internal fun formatCustomTargetDisplay(context: Context, rawTarget: String): String {
    val trimmed = rawTarget.trim()
    if (trimmed.isEmpty()) return ""
    val pm = context.packageManager
    val slash = trimmed.indexOf('/')
    return if (slash > 0) {
        val pkg = trimmed.substring(0, slash).trim()
        val rawCls = trimmed.substring(slash + 1).trim()
        val fullCls = if (rawCls.startsWith(".")) pkg + rawCls else rawCls
        val appLabel = runCatching {
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg).ifBlank { pkg }
        val actLabel = runCatching {
            pm.getActivityInfo(ComponentName(pkg, fullCls), 0).loadLabel(pm).toString()
        }.getOrDefault("").trim()
        if (actLabel.isNotBlank() && actLabel != appLabel) {
            "$actLabel ($appLabel)\n$trimmed"
        } else {
            val shortName = fullCls.substringAfterLast('.')
            "$appLabel • $shortName\n$trimmed"
        }
    } else {
        val appLabel = runCatching {
            pm.getApplicationLabel(pm.getApplicationInfo(trimmed, 0)).toString()
        }.getOrDefault(trimmed).ifBlank { trimmed }
        if (appLabel != trimmed) "$appLabel ($trimmed)" else trimmed
    }
}

/**
 * Dedicated full-screen pure-Miuix App & Exported Activity Picker sub-screen.
 * Step 1: pick an installed app (or enter pkg/Activity manually).
 * Step 2: pick "Launch default app" or any exported Activity of that app.
 */
@Composable
internal fun AppAndActivityPickerSubScreen(
    context: Context,
    strings: AppStrings,
    initialTarget: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<SimpleAppEntry>>(emptyList()) }
    var loadingApps by remember { mutableStateOf(true) }
    var selectedApp by remember { mutableStateOf<SimpleAppEntry?>(null) }
    var activities by remember { mutableStateOf<List<ActivityOption>>(emptyList()) }
    var loadingActivities by remember { mutableStateOf(false) }
    var manualInput by remember { mutableStateOf(initialTarget) }
    val appsListState = rememberLazyListState()
    val scrollBehavior = key(selectedApp?.packageName) {
        MiuixScrollBehavior(rememberTopAppBarState())
    }

    BackHandler {
        if (selectedApp != null) {
            selectedApp = null
            searchQuery = ""
        } else {
            onDismiss()
        }
    }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launchablePkgs = runCatching {
                val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                pm.queryIntentActivities(mainIntent, 0)
                    .mapNotNull { it.activityInfo?.packageName }
                    .toHashSet()
            }.getOrDefault(emptySet())

            pm.getInstalledApplications(PackageManager.MATCH_ALL)
                .mapNotNull { info ->
                    val pkg = info.packageName ?: return@mapNotNull null
                    val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(pkg)
                    SimpleAppEntry(
                        packageName = pkg,
                        label = label.ifBlank { pkg },
                        launchable = pkg in launchablePkgs,
                    )
                }
                .sortedWith(
                    compareByDescending<SimpleAppEntry> { it.launchable }
                        .thenBy { it.label.lowercase() },
                )
        }
        loadingApps = false
    }

    LaunchedEffect(selectedApp) {
        // Cancel any lingering scroll/fling when switching between app list and activity list
        try {
            appsListState.scroll(MutatePriority.PreventUserInput) {}
        } catch (_: Throwable) {
        }
        val app = selectedApp ?: return@LaunchedEffect
        loadingActivities = true
        activities = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            runCatching {
                @Suppress("DEPRECATION")
                val pi = pm.getPackageInfo(app.packageName, PackageManager.GET_ACTIVITIES)
                pi.activities.orEmpty()
                    .filter { it.enabled && it.exported }
                    .map { ai ->
                        val cls = ai.name.orEmpty()
                        val shortName = if (cls.startsWith(app.packageName)) {
                            cls.removePrefix(app.packageName)
                        } else {
                            cls.substringAfterLast('.')
                        }
                        val lbl = runCatching { ai.loadLabel(pm).toString() }.getOrDefault("")
                        ActivityOption(cls, shortName, lbl)
                    }
                    .distinctBy { it.className }
                    .sortedWith(
                        compareByDescending<ActivityOption> {
                            it.label.isNotBlank() && it.label != app.label
                        }
                            .thenBy { opt ->
                                val title = if (opt.label.isNotBlank() && opt.label != app.label) {
                                    opt.label
                                } else {
                                    opt.shortName
                                }
                                title.lowercase()
                            }
                            .thenBy { it.shortName.lowercase() },
                    )
            }.getOrDefault(emptyList())
        }
        loadingActivities = false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = selectedApp?.label ?: strings.sbDtPickAppTitle,
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (selectedApp != null) {
                                selectedApp = null
                                searchQuery = ""
                            } else {
                                onDismiss()
                            }
                        },
                    ) {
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
        val listContentPadding = PaddingValues(
            top = innerPadding.calculateTopPadding() + 10.dp,
            bottom = innerPadding.calculateBottomPadding() + 24.dp,
            start = 12.dp,
            end = 12.dp,
        )

        val app = selectedApp
        if (app == null) {
            LazyColumn(
                state = appsListState,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding = listContentPadding,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "sb_dt_search") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        SbDtSearchBar(
                            query = searchQuery,
                            hint = strings.sbDtSearchHint,
                            onQueryChange = { searchQuery = it },
                        )
                    }
                }

                // Manual pkg/Activity entry for advanced users
                item(key = "sb_dt_manual") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextField(
                                value = manualInput,
                                onValueChange = { manualInput = it },
                                label = "pkg/Activity",
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = strings.sbSaveBtn,
                                enabled = manualInput.isNotBlank(),
                                onClick = { onSelect(manualInput.trim()) },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                    }
                }

                val q = searchQuery.trim().lowercase()
                val filtered = if (q.isEmpty()) {
                    apps
                } else {
                    apps.filter {
                        it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
                    }
                }

                if (loadingApps) {
                    item(key = "sb_dt_loading") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            BasicComponent {
                                Text(
                                    text = strings.sbDtLoadingApps,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                } else if (filtered.isEmpty()) {
                    item(key = "sb_dt_empty") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            BasicComponent {
                                Text(
                                    text = strings.fcmNoAppsFound,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                } else {
                    items(filtered, key = { it.packageName }) { item ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedApp = item
                                        searchQuery = ""
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SbDtAppIcon(packageName = item.packageName)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.label,
                                        style = MiuixTheme.textStyles.body1,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = item.packageName,
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = AppIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        } else {
            key(app.packageName) {
                val activitiesListState = rememberLazyListState()
                LazyColumn(
                    state = activitiesListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    contentPadding = listContentPadding,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "sb_dt_search") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            SbDtSearchBar(
                                query = searchQuery,
                                hint = strings.sbDtSearchHint,
                                onQueryChange = { searchQuery = it },
                            )
                        }
                    }

                    // Option 0: Launch default app launcher activity
                    item(key = "sb_dt_default_app") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(app.packageName) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SbDtAppIcon(packageName = app.packageName)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = strings.sbDtLaunchDefaultApp,
                                        style = MiuixTheme.textStyles.body1,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.primary,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = app.packageName,
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    val q = searchQuery.trim().lowercase()
                    val filteredActs = if (q.isEmpty()) {
                        activities
                    } else {
                        activities.filter {
                            it.shortName.lowercase().contains(q) ||
                                it.className.lowercase().contains(q) ||
                                it.label.lowercase().contains(q)
                        }
                    }

                    if (loadingActivities) {
                        item(key = "sb_dt_acts_loading") {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                BasicComponent {
                                    Text(
                                        text = strings.sbDtLoadingApps,
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        }
                    } else {
                        items(filteredActs, key = { it.className }) { act ->
                            val hasDistinctLabel = act.label.isNotBlank() && act.label != app.label
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSelect("${app.packageName}/${act.className}") }
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                ) {
                                    Text(
                                        text = if (hasDistinctLabel) act.label else act.shortName,
                                        style = MiuixTheme.textStyles.body1,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = act.className,
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SbDtSearchBar(
    query: String,
    hint: String,
    onQueryChange: (String) -> Unit,
) {
    val strings = LocalAppStrings.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .border(
                width = 1.dp,
                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                shape = RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = AppIcons.Search,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = hint,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MiuixTheme.textStyles.body2.copy(
                    color = MiuixTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onQueryChange("") }
                    .padding(4.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Close,
                    contentDescription = strings.cancel,
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun SbDtAppIcon(packageName: String) {
    val context = LocalContext.current
    val bmp by produceState<ImageBitmap?>(
        initialValue = sbDtAppIconCache.get(packageName),
        key1 = packageName,
    ) {
        if (value == null) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    context.packageManager.getApplicationIcon(packageName)
                        .toBitmap(96, 96)
                        .asImageBitmap()
                }.getOrNull()
            }
            if (loaded != null) {
                sbDtAppIconCache.put(packageName, loaded)
                value = loaded
            }
        }
    }
    if (bmp != null) {
        Image(
            bitmap = bmp!!,
            contentDescription = null,
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp)),
        )
    } else {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
        )
    }
}
