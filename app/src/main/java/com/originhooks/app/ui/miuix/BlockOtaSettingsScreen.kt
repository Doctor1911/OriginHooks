package com.originhooks.app.ui.miuix

import android.annotation.SuppressLint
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.xposed.handlers.BlockVivoOtaHook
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
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.ui.adaptive.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import com.originhooks.app.ui.adaptive.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun BlockOtaSettingsScreen(
    isDaemonScopeGranted: Boolean,
    blockSpaceNotif: Boolean,
    blockDeviceNotif: Boolean,
    onToggleBlockSpaceNotif: (Boolean) -> Unit,
    onToggleBlockDeviceNotif: (Boolean) -> Unit,
    onForceStop: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    BackHandler(onBack = onBack)

    val realVersion = remember { readSystemProp(BlockVivoOtaHook.PROP_INCREMENTAL_VERSION) }
    val forgedVersion = remember(realVersion) {
        BlockVivoOtaHook.transformOtaVersion(realVersion) ?: "—"
    }
    val alreadySpoofedBySystemProp = realVersion.endsWith(".999")

    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.otaEditorTitle,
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
                    text = strings.actionForceStopOta,
                    onClick = {
                        val targets = buildList {
                            add(FeatureRegistry.PKG_BBK_UPDATER)
                            if ((blockSpaceNotif || blockDeviceNotif) && isDaemonScopeGranted) {
                                add(FeatureRegistry.PKG_VIVO_DAEMON)
                            }
                        }
                        onForceStop(targets)
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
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
                SmallTitle(text = strings.otaVersionSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    OtaPropRow(
                        label = strings.otaRealVersionLabel,
                        value = realVersion.ifEmpty { "—" },
                        valueColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    OtaPropRow(
                        label = strings.otaForgedVersionLabel,
                        value = forgedVersion,
                        valueColor = activeGreen,
                    )
                    if (alreadySpoofedBySystemProp) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BasicComponent {
                            Text(
                                text = strings.otaLegacyModuleDetectedNote,
                                style = MiuixTheme.textStyles.footnote1,
                                fontWeight = FontWeight.Medium,
                                color = warnAmber,
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = strings.otaExtraNotifSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.otaBlockSpaceNotifTitle,
                        summary = strings.otaBlockSpaceNotifDesc,
                        checked = blockSpaceNotif,
                        onCheckedChange = onToggleBlockSpaceNotif,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.otaBlockDeviceNotifTitle,
                        summary = strings.otaBlockDeviceNotifDesc,
                        checked = blockDeviceNotif,
                        onCheckedChange = onToggleBlockDeviceNotif,
                    )
                    if ((blockSpaceNotif || blockDeviceNotif) && !isDaemonScopeGranted) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = strings.otaDaemonScopeHint,
                                style = MiuixTheme.textStyles.footnote1,
                                fontWeight = FontWeight.Medium,
                                color = warnAmber,
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.otaApplyNote,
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
private fun OtaPropRow(
    label: String,
    value: String,
    valueColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body1,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
        )
    }
}

@SuppressLint("PrivateApi", "BlockedPrivateApi")
private fun readSystemProp(key: String): String = runCatching {
    val cls = Class.forName("android.os.SystemProperties")
    val get = cls.getDeclaredMethod("get", String::class.java, String::class.java)
    (get.invoke(null, key, "") as? String).orEmpty()
}.getOrDefault("")
