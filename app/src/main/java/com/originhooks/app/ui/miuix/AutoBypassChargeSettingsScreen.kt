package com.originhooks.app.ui.miuix

import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.xposed.handlers.AutoBypassChargeHook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private data class BypassNodeGrantResult(
    val success: Boolean,
    val message: String,
)

@Composable
fun AutoBypassChargeSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemScopeGranted: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scope = rememberCoroutineScope()
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var targetPercent by remember { mutableIntStateOf(HookPreferences.getBypassTargetPercent(context, service)) }
    var resumeDelta by remember { mutableIntStateOf(HookPreferences.getBypassResumeDelta(context, service)) }
    var cutoffMode by remember { mutableStateOf(HookPreferences.getBypassCutoffMode(context, service)) }
    var grantingNode by remember { mutableStateOf(false) }
    var nodeGrantState by remember { mutableStateOf<Boolean?>(null) }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = strings.bypassEditorTitle,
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
            // Status & Hardware Node Permission
            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BypassStatusRow(
                        label = strings.privacyStateLabel,
                        value = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        color = if (isFeatureEnabled) Color(0xFF2E9E5B) else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BypassStatusRow(
                        label = FeatureRegistry.PKG_SYSTEM,
                        value = if (isSystemScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemScopeGranted) Color(0xFF2E9E5B) else Color(0xFFD97706),
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BypassStatusRow(
                        label = strings.bypassNodeStatusLabel,
                        value = when (nodeGrantState) {
                            true -> strings.bypassNodeReady
                            false -> strings.bypassNodeFailed
                            null -> strings.bypassNodeUnchecked
                        },
                        color = when (nodeGrantState) {
                            true -> Color(0xFF2E9E5B)
                            false -> Color(0xFFDC2626)
                            null -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Box(modifier = Modifier.padding(14.dp)) {
                        TextButton(
                            text = if (grantingNode) strings.bypassGrantingBtn else strings.bypassGrantBtn,
                            enabled = !grantingNode,
                            onClick = {
                                grantingNode = true
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        grantDisableChargePermissionViaSu()
                                    }
                                    grantingNode = false
                                    nodeGrantState = res.success
                                    Toast.makeText(
                                        context,
                                        if (res.success) strings.bypassGrantSuccess else "${strings.bypassGrantFailed}: ${res.message}",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Target % & Resume Delta
            item {
                SmallTitle(text = strings.bypassConfigSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = strings.bypassTargetTitle,
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "$targetPercent%",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = strings.bypassTargetDesc,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Slider(
                            value = targetPercent.toFloat(),
                            onValueChange = { raw ->
                                val next = raw.roundToInt().coerceIn(20, 100)
                                if (next != targetPercent) {
                                    targetPercent = next
                                    HookPreferences.setBypassTargetPercent(context, service, next)
                                }
                            },
                            valueRange = 20f..100f,
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    val resumeAt = (targetPercent - resumeDelta).coerceAtLeast(15)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = strings.bypassResumeTitle,
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "$resumeAt% (-$resumeDelta%)",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = strings.bypassResumeDesc,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Slider(
                            value = resumeDelta.toFloat(),
                            onValueChange = { raw ->
                                val next = raw.roundToInt().coerceIn(1, 10)
                                if (next != resumeDelta) {
                                    resumeDelta = next
                                    HookPreferences.setBypassResumeDelta(context, service, next)
                                }
                            },
                            valueRange = 1f..10f,
                            steps = 8,
                        )
                    }
                }
            }

            // Cutoff Mode Selector
            item {
                SmallTitle(text = strings.bypassModeTitle)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BypassModeOptionRow(
                        title = strings.bypassModeDirectDriveTitle,
                        summary = strings.bypassModeDirectDriveDesc,
                        selected = cutoffMode == HookPreferences.BYPASS_MODE_DIRECT_DRIVE,
                        onClick = {
                            cutoffMode = HookPreferences.BYPASS_MODE_DIRECT_DRIVE
                            HookPreferences.setBypassCutoffMode(context, service, HookPreferences.BYPASS_MODE_DIRECT_DRIVE)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BypassModeOptionRow(
                        title = strings.bypassModeInputSuspendTitle,
                        summary = strings.bypassModeInputSuspendDesc,
                        selected = cutoffMode == HookPreferences.BYPASS_MODE_INPUT_SUSPEND,
                        onClick = {
                            cutoffMode = HookPreferences.BYPASS_MODE_INPUT_SUSPEND
                            HookPreferences.setBypassCutoffMode(context, service, HookPreferences.BYPASS_MODE_INPUT_SUSPEND)
                        },
                    )
                }
            }

            // Note
            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.bypassDetailNote,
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
private fun BypassStatusRow(
    label: String,
    value: String,
    color: Color,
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
            color = color,
        )
    }
}

/**
 * Grants `system:system 0664` on `/sys/class/cms_class/disable_charge` (which already carries the
 * `debugfs_fuelsummary` SELinux label writable by `system_server`) and installs a tiny boot script
 * in `/data/adb/service.d/originhooks_direct_drive.sh` so permissions persist across soft-reboots.
 * Strictly zero recursive deletes (`rm -rf`).
 */
@Composable
private fun BypassModeOptionRow(
    title: String,
    summary: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = summary,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        if (selected) {
            Icon(
                imageVector = AppIcons.Check,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
            )
        }
    }
}

private fun grantDisableChargePermissionViaSu(): BypassNodeGrantResult {
    val node = AutoBypassChargeHook.NODE_DISABLE_CHARGE
    val keepChgSoc = AutoBypassChargeHook.NODE_KEEP_CHG_SOC
    val suspendNodes = AutoBypassChargeHook.INPUT_SUSPEND_NODES.joinToString(" ")
    return runCatching {
        val script = """
            NODE='$node'
            KEEP_SOC='$keepChgSoc'
            GRANTED=0
            for N in "${'$'}NODE" "${'$'}KEEP_SOC" $suspendNodes; do
                if [ -e "${'$'}N" ]; then
                    chown system:system "${'$'}N" 2>/dev/null && chmod 0664 "${'$'}N" 2>/dev/null && GRANTED=1
                fi
            done
            if [ "${'$'}GRANTED" -eq 0 ]; then
                echo "No bypass/input_suspend node found"
                exit 2
            fi
            mkdir -p /data/adb/service.d
            cat > /data/adb/service.d/originhooks_direct_drive.sh << 'EOF'
#!/system/bin/sh
for N in /sys/class/cms_class/disable_charge /sys/class/cms_class/keep_chg_soc /sys/class/qcom-battery/input_suspend /sys/class/power_supply/battery/input_suspend /sys/class/cms_class/input_suspend /sys/class/power_supply/usb/input_suspend; do
  [ -e "${'$'}N" ] && chown system:system "${'$'}N" 2>/dev/null && chmod 0664 "${'$'}N" 2>/dev/null
done
EOF
            chmod 0755 /data/adb/service.d/originhooks_direct_drive.sh
            echo "OK"
        """.trimIndent()
        val proc = ProcessBuilder("su", "-c", script)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader().readText().trim()
        val exit = proc.waitFor()
        BypassNodeGrantResult(
            success = exit == 0,
            message = output.ifBlank { if (exit == 0) "OK" else "exit $exit" },
        )
    }.getOrElse { err ->
        BypassNodeGrantResult(success = false, message = err.message ?: "su error")
    }
}
