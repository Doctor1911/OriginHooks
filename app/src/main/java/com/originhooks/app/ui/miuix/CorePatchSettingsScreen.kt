package com.originhooks.app.ui.miuix

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import java.util.Locale
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.data.RootShellHelper
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.AppStrings
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.originTopBarColor
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
                    DeveloperVerifierPackageToggle(context = context, strings = strings)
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

private const val PKG_ANDROID_DEV_VERIFIER = "com.google.android.verifier"
private const val VERIFIER_USER_LINE_PREFIX = "VERIFIER_USER:"

private data class DeveloperVerifierState(
    val loading: Boolean = true,
    val installedUsers: List<Int> = emptyList(),
    val enabledUsers: List<Int> = emptyList(),
    val versionName: String? = null,
) {
    val isInstalled: Boolean get() = installedUsers.isNotEmpty()
    val isAllDisabled: Boolean get() = isInstalled && enabledUsers.isEmpty()
}

@Composable
private fun DeveloperVerifierPackageToggle(
    context: Context,
    strings: AppStrings,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(DeveloperVerifierState()) }
    var busy by remember { mutableStateOf(false) }

    fun refreshState() {
        scope.launch {
            state = withContext(Dispatchers.IO) { probeDeveloperVerifierState(context) }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && !busy) {
                refreshState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val summary = buildDeveloperVerifierSummary(state, busy, strings)

    SwitchPreference(
        title = strings.cpDevVerifierAppTitle,
        summary = summary,
        checked = state.isAllDisabled,
        enabled = !state.loading && !busy && state.isInstalled,
        onCheckedChange = { wantDisable ->
            if (busy || !state.isInstalled) return@SwitchPreference
            busy = true
            scope.launch {
                val updated = withContext(Dispatchers.IO) {
                    toggleDeveloperVerifierPackage(context, wantDisable)
                }
                busy = false
                if (updated == null) {
                    Toast.makeText(context, strings.cpDevVerifierAppRootRequired, Toast.LENGTH_SHORT).show()
                } else {
                    state = updated
                }
            }
        },
    )
}

private fun buildDeveloperVerifierSummary(
    state: DeveloperVerifierState,
    busy: Boolean,
    strings: AppStrings,
): String {
    if (busy) return strings.cpDevVerifierAppUpdating
    if (state.loading) return strings.cpDevVerifierAppChecking
    if (!state.isInstalled) return strings.cpDevVerifierAppNotInstalled
    return if (state.isAllDisabled) {
        val usersLabel = formatUserList(state.installedUsers)
        val detail = state.versionName?.let { "$usersLabel • v$it" } ?: usersLabel
        String.format(Locale.getDefault(), strings.cpDevVerifierAppDisabledDesc, detail)
    } else {
        val usersLabel = formatUserList(state.enabledUsers)
        val detail = state.versionName?.let { "$usersLabel • v$it" } ?: usersLabel
        String.format(Locale.getDefault(), strings.cpDevVerifierAppEnabledDesc, detail)
    }
}

private fun formatUserList(users: List<Int>): String {
    val valid = users.filter { it >= 0 }.distinct().sorted()
    if (valid.isEmpty()) return "Work / Other user"
    return valid.joinToString(", ") { "User $it" }
}

@Suppress("DEPRECATION")
private fun probeDeveloperVerifierState(context: Context): DeveloperVerifierState {
    val pmInfo = runCatching {
        context.packageManager.getPackageInfo(
            PKG_ANDROID_DEV_VERIFIER,
            PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES,
        )
    }.getOrNull()
    val versionName = pmInfo?.versionName?.takeIf { it.isNotBlank() }

    if (Shell.isAppGrantedRoot() == true) {
        val result = RootShellHelper.execScript(buildVerifierProbeScript(), timeoutSec = 10L)
        if (result.isSuccess) {
            val parsed = parseVerifierUsers(result.output)
            if (parsed != null) {
                return DeveloperVerifierState(
                    loading = false,
                    installedUsers = parsed.first,
                    enabledUsers = parsed.second,
                    versionName = versionName,
                )
            }
        }
    }

    val appInfo = pmInfo?.applicationInfo
    val installedCurrent = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_INSTALLED) != 0
    return when {
        installedCurrent -> DeveloperVerifierState(
            loading = false,
            installedUsers = listOf(0),
            enabledUsers = if (appInfo?.enabled == true) listOf(0) else emptyList(),
            versionName = versionName,
        )
        pmInfo != null -> DeveloperVerifierState(
            loading = false,
            installedUsers = listOf(-1),
            enabledUsers = listOf(-1),
            versionName = versionName,
        )
        else -> DeveloperVerifierState(loading = false)
    }
}

@Suppress("DEPRECATION")
private fun toggleDeveloperVerifierPackage(
    context: Context,
    disable: Boolean,
): DeveloperVerifierState? {
    val result = RootShellHelper.execScript(buildVerifierToggleScript(disable), timeoutSec = 15L)
    if (!result.isSuccess) return null
    val parsed = parseVerifierUsers(result.output) ?: return null
    val versionName = runCatching {
        context.packageManager.getPackageInfo(
            PKG_ANDROID_DEV_VERIFIER,
            PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES,
        )?.versionName?.takeIf { it.isNotBlank() }
    }.getOrNull()
    return DeveloperVerifierState(
        loading = false,
        installedUsers = parsed.first,
        enabledUsers = parsed.second,
        versionName = versionName,
    )
}

private fun parseVerifierUsers(output: String): Pair<List<Int>, List<Int>>? {
    val installed = mutableListOf<Int>()
    val enabled = mutableListOf<Int>()
    var sawSentinel = false
    for (rawLine in output.lineSequence()) {
        val line = rawLine.trim()
        if (line == "VERIFIER_SCAN_OK") {
            sawSentinel = true
            continue
        }
        if (!line.startsWith(VERIFIER_USER_LINE_PREFIX)) continue
        val parts = line.removePrefix(VERIFIER_USER_LINE_PREFIX).split(':')
        if (parts.size != 2) continue
        val uid = parts[0].toIntOrNull() ?: continue
        installed.add(uid)
        if (parts[1] == "enabled") enabled.add(uid)
    }
    if (!sawSentinel) return null
    return installed to enabled
}

private fun buildVerifierProbeScript(): String = """
    [ "${'$'}(id -u)" -eq 0 ] || exit 13
    PKG="$PKG_ANDROID_DEV_VERIFIER"
    USERS=$(pm list users 2>/dev/null | sed -n 's/.*UserInfo{\([0-9]*\):.*/\1/p')
    [ -z "${'$'}USERS" ] && USERS="0"
    for U in ${'$'}USERS; do
      if pm list packages --user "${'$'}U" "${'$'}PKG" 2>/dev/null | tr -d '\r' | grep -qx "package:${'$'}PKG"; then
        if pm list packages -e --user "${'$'}U" "${'$'}PKG" 2>/dev/null | tr -d '\r' | grep -qx "package:${'$'}PKG"; then
          echo "${VERIFIER_USER_LINE_PREFIX}${'$'}U:enabled"
        else
          echo "${VERIFIER_USER_LINE_PREFIX}${'$'}U:disabled"
        fi
      fi
    done
    echo "VERIFIER_SCAN_OK"
""".trimIndent()

private fun buildVerifierToggleScript(disable: Boolean): String {
    val actionLine = if (disable) {
        """
        pm disable-user --user "${'$'}U" "${'$'}PKG" >/dev/null 2>&1 || true
        am force-stop --user "${'$'}U" "${'$'}PKG" >/dev/null 2>&1 || true
        """.trimIndent()
    } else {
        """pm enable --user "${'$'}U" "${'$'}PKG" >/dev/null 2>&1 || true"""
    }
    return """
        [ "${'$'}(id -u)" -eq 0 ] || exit 13
        PKG="$PKG_ANDROID_DEV_VERIFIER"
        USERS=$(pm list users 2>/dev/null | sed -n 's/.*UserInfo{\([0-9]*\):.*/\1/p')
        [ -z "${'$'}USERS" ] && USERS="0"
        for U in ${'$'}USERS; do
          if pm list packages --user "${'$'}U" "${'$'}PKG" 2>/dev/null | tr -d '\r' | grep -qx "package:${'$'}PKG"; then
            $actionLine
          fi
        done
        for U in ${'$'}USERS; do
          if pm list packages --user "${'$'}U" "${'$'}PKG" 2>/dev/null | tr -d '\r' | grep -qx "package:${'$'}PKG"; then
            if pm list packages -e --user "${'$'}U" "${'$'}PKG" 2>/dev/null | tr -d '\r' | grep -qx "package:${'$'}PKG"; then
              echo "${VERIFIER_USER_LINE_PREFIX}${'$'}U:enabled"
            else
              echo "${VERIFIER_USER_LINE_PREFIX}${'$'}U:disabled"
            fi
          fi
        done
        echo "VERIFIER_SCAN_OK"
    """.trimIndent()
}
