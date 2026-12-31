package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val VDE_SCOPE_GREEN = Color(0xFF2E9E5B)
private val VDE_SCOPE_WARN = Color(0xFFD97706)

@Composable
fun VideoDisplayEnhanceSettingsScreen(
    isFeatureEnabled: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val xposedService = OriginHooksApplication.currentService
    val topBarState = rememberTopAppBarState()
    val scrollBehavior = MiuixScrollBehavior(topBarState)

    val grantedScopes = remember(xposedService) {
        HookPreferences.getGrantedScopes(xposedService)
    }
    val hasSystemScope = grantedScopes.contains("system") || grantedScopes.contains("android")

    var unlockSdr2Hdr by remember {
        mutableStateOf(HookPreferences.isVdeUnlockSdr2HdrEnabled(context, xposedService))
    }
    var unlockNovaMemc by remember {
        mutableStateOf(HookPreferences.isVdeUnlockNovaMemcEnabled(context, xposedService))
    }
    var unlockNovaAisr by remember {
        mutableStateOf(HookPreferences.isVdeUnlockNovaAisrEnabled(context, xposedService))
    }
    var ignoreDanmaku by remember {
        mutableStateOf(HookPreferences.isVdeIgnoreDanmakuEnabled(context, xposedService))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = strings.featVideoDisplayEnhanceTitle,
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featVideoDisplayEnhanceTitle,
                        summary = strings.featVideoDisplayEnhanceDesc,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (hasSystemScope) VDE_SCOPE_GREEN else VDE_SCOPE_WARN),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (hasSystemScope) {
                                "system — ${strings.gcUnlockScopeReady}"
                            } else {
                                "system — ${strings.gcUnlockScopeMissing}"
                            },
                            style = MiuixTheme.textStyles.footnote1,
                            color = if (hasSystemScope) VDE_SCOPE_GREEN else VDE_SCOPE_WARN,
                        )
                    }
                }
            }

            item {
                SmallTitle(text = strings.vdeOptionsSection)
                Spacer(modifier = Modifier.height(6.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.vdeUnlockSdr2HdrTitle,
                        summary = strings.vdeUnlockSdr2HdrDesc,
                        checked = unlockSdr2Hdr,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            unlockSdr2Hdr = checked
                            HookPreferences.setVdeUnlockSdr2HdrEnabled(context, xposedService, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.vdeUnlockNovaMemcTitle,
                        summary = strings.vdeUnlockNovaMemcDesc,
                        checked = unlockNovaMemc,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            unlockNovaMemc = checked
                            HookPreferences.setVdeUnlockNovaMemcEnabled(context, xposedService, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.vdeUnlockNovaAisrTitle,
                        summary = strings.vdeUnlockNovaAisrDesc,
                        checked = unlockNovaAisr,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            unlockNovaAisr = checked
                            HookPreferences.setVdeUnlockNovaAisrEnabled(context, xposedService, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.vdeIgnoreDanmakuTitle,
                        summary = strings.vdeIgnoreDanmakuDesc,
                        checked = ignoreDanmaku,
                        enabled = isFeatureEnabled && unlockNovaMemc,
                        onCheckedChange = { checked ->
                            ignoreDanmaku = checked
                            HookPreferences.setVdeIgnoreDanmakuEnabled(context, xposedService, checked)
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
                            text = strings.vdeNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}
