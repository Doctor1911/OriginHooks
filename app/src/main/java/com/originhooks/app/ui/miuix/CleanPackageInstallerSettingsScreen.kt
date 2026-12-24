package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.ui.adaptive.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import com.originhooks.app.ui.adaptive.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun CleanPackageInstallerSettingsScreen(
    isFeatureEnabled: Boolean,
    isPackageInstallerScopeGranted: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var useAospFlow by remember {
        mutableStateOf(HookPreferences.isPkgInstUseAosp(context, service))
    }
    var blockSuperGuard by remember {
        mutableStateOf(HookPreferences.isPkgInstBlockSuperGuard(context, service))
    }

    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.pkgInstEditorTitle,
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
                bottom = innerPadding.calculateBottomPadding() + 20.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SimpleStatusRow(
                        label = strings.pkgInstEditorTitle,
                        value = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        color = if (isFeatureEnabled) activeGreen else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = FeatureRegistry.PKG_PACKAGE_INSTALLER,
                        value = if (isPackageInstallerScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isPackageInstallerScopeGranted) activeGreen else warnAmber,
                    )
                }
            }

            item {
                SmallTitle(text = strings.pkgInstConfigSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.pkgInstUseAospTitle,
                        summary = strings.pkgInstUseAospDesc,
                        checked = useAospFlow,
                        onCheckedChange = { checked ->
                            useAospFlow = checked
                            HookPreferences.setPkgInstUseAosp(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.pkgInstBlockGuardTitle,
                        summary = strings.pkgInstBlockGuardDesc,
                        checked = blockSuperGuard,
                        onCheckedChange = { checked ->
                            blockSuperGuard = checked
                            HookPreferences.setPkgInstBlockSuperGuard(context, service, checked)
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
                            text = strings.pkgInstNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}
