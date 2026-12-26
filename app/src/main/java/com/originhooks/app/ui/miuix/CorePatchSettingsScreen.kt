package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun CorePatchSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemScopeGranted: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var downgrade by remember { mutableStateOf(HookPreferences.isCpDowngradeEnabled(context, service)) }
    var verification by remember { mutableStateOf(HookPreferences.isCpVerificationEnabled(context, service)) }
    var digest by remember { mutableStateOf(HookPreferences.isCpDigestEnabled(context, service)) }
    var exactSig by remember { mutableStateOf(HookPreferences.isCpExactSigEnabled(context, service)) }
    var usePrevSig by remember { mutableStateOf(HookPreferences.isCpUsePrevSigEnabled(context, service)) }
    var sharedUser by remember { mutableStateOf(HookPreferences.isCpSharedUserEnabled(context, service)) }
    var minSdk by remember { mutableStateOf(HookPreferences.isCpMinSdkEnabled(context, service)) }
    var arscAlign by remember { mutableStateOf(HookPreferences.isCpArscAlignEnabled(context, service)) }
    var disableVerifier by remember { mutableStateOf(HookPreferences.isCpDisableVerifierEnabled(context, service)) }
    var disableDevVerif by remember { mutableStateOf(HookPreferences.isCpDisableDevVerifEnabled(context, service)) }
    var hiddenApiSysApp by remember { mutableStateOf(HookPreferences.isCpHiddenApiSysAppEnabled(context, service)) }
    var disableAdbRestrict by remember {
        mutableStateOf(HookPreferences.isCpDisableAdbRestrictEnabled(context, service))
    }
    var bypassBlocklist by remember {
        mutableStateOf(HookPreferences.isCpBypassBlocklistEnabled(context, service))
    }

    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.featCorePatchTitle,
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
                        title = strings.featCorePatchTitle,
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
                SmallTitle(text = strings.cpSignatureSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.cpDowngradeTitle,
                        summary = strings.cpDowngradeDesc,
                        checked = downgrade,
                        onCheckedChange = { checked ->
                            downgrade = checked
                            HookPreferences.setCpDowngradeEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.cpVerificationTitle,
                        summary = strings.cpVerificationDesc,
                        checked = verification,
                        onCheckedChange = { checked ->
                            verification = checked
                            HookPreferences.setCpVerificationEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.cpDigestTitle,
                        summary = strings.cpDigestDesc,
                        checked = digest,
                        onCheckedChange = { checked ->
                            digest = checked
                            HookPreferences.setCpDigestEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.cpExactSigTitle,
                        summary = strings.cpExactSigDesc,
                        checked = exactSig,
                        onCheckedChange = { checked ->
                            exactSig = checked
                            HookPreferences.setCpExactSigEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.cpUsePrevSigTitle,
                        summary = strings.cpUsePrevSigDesc,
                        checked = usePrevSig,
                        onCheckedChange = { checked ->
                            usePrevSig = checked
                            HookPreferences.setCpUsePrevSigEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.cpSharedUserTitle,
                        summary = strings.cpSharedUserDesc,
                        checked = sharedUser,
                        onCheckedChange = { checked ->
                            sharedUser = checked
                            HookPreferences.setCpSharedUserEnabled(context, service, checked)
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.cpInstallChecksSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.cpMinSdkTitle,
                        summary = strings.cpMinSdkDesc,
                        checked = minSdk,
                        onCheckedChange = { checked ->
                            minSdk = checked
                            HookPreferences.setCpMinSdkEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.cpArscAlignTitle,
                        summary = strings.cpArscAlignDesc,
                        checked = arscAlign,
                        onCheckedChange = { checked ->
                            arscAlign = checked
                            HookPreferences.setCpArscAlignEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.cpDisableVerifierTitle,
                        summary = strings.cpDisableVerifierDesc,
                        checked = disableVerifier,
                        onCheckedChange = { checked ->
                            disableVerifier = checked
                            HookPreferences.setCpDisableVerifierEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.cpDisableDevVerifTitle,
                        summary = strings.cpDisableDevVerifDesc,
                        checked = disableDevVerif,
                        onCheckedChange = { checked ->
                            disableDevVerif = checked
                            HookPreferences.setCpDisableDevVerifEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.cpHiddenApiSysAppTitle,
                        summary = strings.cpHiddenApiSysAppDesc,
                        checked = hiddenApiSysApp,
                        onCheckedChange = { checked ->
                            hiddenApiSysApp = checked
                            HookPreferences.setCpHiddenApiSysAppEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.cpDisableAdbRestrictTitle,
                        summary = strings.cpDisableAdbRestrictDesc,
                        checked = disableAdbRestrict,
                        onCheckedChange = { checked ->
                            disableAdbRestrict = checked
                            HookPreferences.setCpDisableAdbRestrictEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.cpBypassBlocklistTitle,
                        summary = strings.cpBypassBlocklistDesc,
                        checked = bypassBlocklist,
                        onCheckedChange = { checked ->
                            bypassBlocklist = checked
                            HookPreferences.setCpBypassBlocklistEnabled(context, service, checked)
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.cpNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}
