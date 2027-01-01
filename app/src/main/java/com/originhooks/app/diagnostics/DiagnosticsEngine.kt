package com.originhooks.app.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.originhooks.app.BuildConfig
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.data.RootShellHelper
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppStrings
import com.originhooks.app.xposed.handlers.AutoBypassChargeHook
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

object DiagnosticsEngine {

    private const val FILE_PROVIDER_AUTHORITY = "io.github.doctor1911.originhooks.fileprovider"
    private const val PROBE_MAX_WAIT_MS = 1_400L
    private const val PROBE_POLL_STEP_MS = 100L
    private const val ROOT_CMD_TIMEOUT_SEC = 10L

    private val EPHEMERAL_SYNC_IGNORE_KEYS = setOf(
        HookPreferences.KEY_FORCE_STOP_REQUEST,
        HookPreferences.KEY_DIAG_PROBE_REQUEST,
        HookPreferences.KEY_CTS_TRIGGER_REQUEST,
        HookPreferences.KEY_FCM_RECONNECT_REQUEST,
        HookPreferences.KEY_PRIVACY_ACTION_REQUEST,
        HookPreferences.KEY_FLASH_NOTIF_TEST_REQUEST,
        HookPreferences.KEY_BYPASS_NODE_RECHECK_TS,
    )

    suspend fun runDiagnostics(
        context: Context,
        service: XposedService?,
        strings: AppStrings,
        includeRootLogs: Boolean,
        inspectFeatureIds: Set<String> = emptySet(),
        userNote: String = "",
    ): DiagnosticsReport = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()

        // Layer 1: Environment, ROM, Target APK versions, LSPosed & RemotePrefs sync audit
        val env = collectEnvironmentInfo(context, service)

        // Layer 2: Live Hook Probe across active hooked processes (zero root required)
        // + merge verified per-boot passive check-ins for frozen/exited on-demand apps.
        val liveSnapshots = runLiveProbe(service, env.grantedScopes, inspectFeatureIds)
        val cachedCheckins = if (service != null) DiagCheckinStore.loadValidCheckins(context) else emptyList()
        val liveKeys = liveSnapshots.map { "${it.packageName}|${it.processName}" }.toSet()
        val liveFeatureIdsByPkg = liveSnapshots
            .groupBy { it.packageName }
            .mapValues { (_, snaps) -> snaps.flatMap { it.features.keys }.toSet() }
        val filteredCached = cachedCheckins.filter { cached ->
            val key = "${cached.packageName}|${cached.processName}"
            if (key in liveKeys) return@filter false
            val liveFeaturesForPkg = liveFeatureIdsByPkg[cached.packageName]
            if (liveFeaturesForPkg != null && cached.features.keys.all { it in liveFeaturesForPkg }) {
                return@filter false
            }
            true
        }
        val processSnapshots = (liveSnapshots + filteredCached)
            .sortedWith(
                compareByDescending<ProcessDiagSnapshot> { it.isSystemServer }
                    .thenBy { it.fromCacheAtMs != null }
                    .thenBy { it.packageName }
                    .thenBy { it.processName },
            )

        // Layer 3: Optional read-only Root deep scan (PIDs, KSU modules, logcat, LSPosed logs)
        val rootLogs = if (includeRootLogs) {
            collectRootDeepLogs()
        } else {
            RootDeepLogResult(
                requested = false,
                rootGranted = false,
                runningTargetPids = emptyMap(),
                ksuModules = emptyList(),
                logcatLines = emptyList(),
                lsposedLogLines = emptyList(),
                lsposedLogFile = null,
                note = null,
            )
        }

        // Evaluate environment checks
        val envChecks = buildEnvChecks(env, processSnapshots, rootLogs, strings)

        // Evaluate all 38 features + extra KSU Hide Jailbreak hook
        val featureItems = evaluateFeatures(
            context = context,
            service = service,
            env = env,
            snapshots = processSnapshots,
            rootLogs = rootLogs,
            strings = strings,
        )

        val endMs = System.currentTimeMillis()
        DiagnosticsReport(
            generatedAtMs = endMs,
            durationMs = (endMs - startMs).coerceAtLeast(1L),
            env = env,
            envChecks = envChecks,
            featureItems = featureItems,
            processSnapshots = processSnapshots,
            rootLogs = rootLogs,
            userReportedFeatureIds = inspectFeatureIds,
            userNote = userNote.trim(),
        )
    }

    private fun collectEnvironmentInfo(
        context: Context,
        service: XposedService?,
    ): EnvironmentDiagInfo {
        val grantedScopes = HookPreferences.getGrantedScopes(service)
        val remotePrefs = HookPreferences.getRemotePrefs(service)
        val localPrefs = HookPreferences.getLocalMirrorPrefs(context)

        val localMap = runCatching { localPrefs.all }.getOrDefault(emptyMap())
        val remoteMap = runCatching { remotePrefs?.all }.getOrNull() ?: emptyMap()
        val mismatchKeys = mutableListOf<String>()
        if (remotePrefs != null) {
            val allKeys = (localMap.keys + remoteMap.keys).filter { it !in EPHEMERAL_SYNC_IGNORE_KEYS }
            for (k in allKeys) {
                val lv = localMap[k]
                val rv = remoteMap[k]
                if (lv != rv) {
                    mismatchKeys.add(k)
                }
            }
        }

        val originOsVer = readSystemProp("ro.vivo.os.build.display.id")
            .ifBlank {
                listOf(readSystemProp("ro.vivo.os.name"), readSystemProp("ro.vivo.os.version"))
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
            }
            .ifBlank { "OriginOS" }

        val buildDisplay = readSystemProp("ro.build.display.id").ifBlank { Build.DISPLAY }
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "unknown" }

        val fwName = runCatching { service?.frameworkName.orEmpty() }.getOrDefault("")
        val fwVer = runCatching { service?.frameworkVersion.orEmpty() }.getOrDefault("")
        val apiVer = runCatching { service?.apiVersion ?: 0 }.getOrDefault(0)

        val pm = context.packageManager
        val targetApps = FeatureScopeCatalog.TARGET_INSPECT_PACKAGES.map { pkg ->
            inspectPackageVersion(pm, pkg)
        }

        return EnvironmentDiagInfo(
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            manufacturer = Build.MANUFACTURER,
            brand = Build.BRAND,
            model = Build.MODEL,
            device = Build.DEVICE,
            androidVersion = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            originOsVersion = originOsVer,
            buildDisplay = buildDisplay,
            abi = abi,
            isLsposedActive = service != null,
            frameworkName = fwName,
            frameworkVersion = fwVer,
            apiVersion = apiVer,
            grantedScopes = grantedScopes,
            remotePrefsSyncOk = service != null && mismatchKeys.isEmpty(),
            remoteKeyCount = remoteMap.size,
            localKeyCount = localMap.size,
            mismatchKeys = mismatchKeys.sorted(),
            targetApps = targetApps,
        )
    }

    private suspend fun runLiveProbe(
        service: XposedService?,
        grantedScopes: Set<String>,
        inspectFeatureIds: Set<String>,
    ): List<ProcessDiagSnapshot> {
        if (service == null) return emptyList()
        val nonce = UUID.randomUUID().toString().replace("-", "").take(16)
        DiagnosticsProbeSession.begin(nonce, ttlMs = 6_000L)
        val dispatched = HookPreferences.dispatchDiagnosticProbe(service, nonce, inspectFeatureIds)
        if (!dispatched) {
            return DiagnosticsProbeSession.end()
        }

        val expectedCoreScopes = FeatureScopeCatalog.ALWAYS_RUNNING_SCOPES.filter {
            FeatureScopeCatalog.isScopeGranted(it, grantedScopes)
        }

        var waited = 0L
        var settledExtraMs = 0L
        while (waited < PROBE_MAX_WAIT_MS) {
            delay(PROBE_POLL_STEP_MS)
            waited += PROBE_POLL_STEP_MS
            val coreReady = expectedCoreScopes.isNotEmpty() &&
                expectedCoreScopes.all { DiagnosticsProbeSession.hasResponded(it) }
            if (coreReady) {
                settledExtraMs += PROBE_POLL_STEP_MS
                // Allow secondary running processes (Launcher, UpSlide, GameCube, SPS...) ~400ms to reply too
                if (settledExtraMs >= 400L) break
            }
        }
        return DiagnosticsProbeSession.end()
    }

    private fun collectRootDeepLogs(): RootDeepLogResult {
        val pkgsToCheck = (FeatureScopeCatalog.TARGET_INSPECT_PACKAGES + FeatureScopeCatalog.KSU_MANAGER_PACKAGES)
            .distinct()
            .joinToString(" ")

        // Strictly read-only diagnostic command: zero writes, zero deletes.
        val script = buildString {
            append("echo '===ID==='; id -u 2>/dev/null; ")
            append("echo '===PIDS==='; for p in $pkgsToCheck; do pids=\$(pidof \"\$p\" 2>/dev/null); [ -n \"\$pids\" ] && echo \"\$p=\$pids\"; done; ")
            append("echo '===MODULES==='; ")
            append("for d in /data/adb/modules/*; do [ -f \"\$d/module.prop\" ] || continue; ")
            append("dis=''; [ -f \"\$d/disable\" ] && dis=' [disabled]'; ")
            append("mid=\$(grep -m1 '^id=' \"\$d/module.prop\" 2>/dev/null | cut -d= -f2- | tr -d '\\r'); ")
            append("mver=\$(grep -m1 '^version=' \"\$d/module.prop\" 2>/dev/null | cut -d= -f2- | tr -d '\\r'); ")
            append("fname=\${d##*/}; echo \"\${mid:-\$fname} (\${mver:-?})\$dis\"; done; ")
            append("echo '===BYPASS_NODES==='; ")
            append("for n in /sys/class/cms_class/disable_charge /sys/class/cms_class/keep_chg_soc /sys/class/qcom-battery/input_suspend /sys/class/power_supply/battery/input_suspend /sys/class/cms_class/input_suspend /sys/class/power_supply/usb/input_suspend; do ")
            append("[ -e \"\$n\" ] && ls -ld \"\$n\" 2>/dev/null; done; ")
            append("echo '===LSPD_FILE==='; ")
            append("lf=\$(ls -t /data/adb/lspd/log/modules_*.log /data/adb/lspd/log.old/modules_*.log 2>/dev/null | head -n 1); echo \"\$lf\"; ")
            append("echo '===LSPD_LOG==='; ")
            append("[ -r \"\$lf\" ] && grep -iE 'OriginHooks|originhooks' \"\$lf\" 2>/dev/null | tail -n 300; ")
            append("echo '===LOGCAT==='; ")
            append("logcat -d -t 6000 -v time 2>/dev/null | grep -iE 'OriginHooks|originhooks|XposedModule|LSPosed-Bridge' | tail -n 160")
        }

        return runCatching {
            val execResult = RootShellHelper.execScript(
                script = script,
                timeoutSec = ROOT_CMD_TIMEOUT_SEC,
                maxChars = 220_000,
            )
            val finished = !execResult.timedOut
            val output = execResult.output
            val sections = parseRootSections(output)
            val uidLine = sections["ID"]?.firstOrNull()?.trim().orEmpty()
            val rootGranted = uidLine == "0"
            if (!rootGranted) {
                return RootDeepLogResult(
                    requested = true,
                    rootGranted = false,
                    runningTargetPids = emptyMap(),
                    ksuModules = emptyList(),
                    logcatLines = emptyList(),
                    lsposedLogLines = emptyList(),
                    lsposedLogFile = null,
                    note = if (!finished) "su timeout" else "su denied or unavailable",
                )
            }

            val runningPids = LinkedHashMap<String, List<Int>>()
            for (line in sections["PIDS"].orEmpty()) {
                val idx = line.indexOf('=')
                if (idx <= 0) continue
                val pkg = line.substring(0, idx).trim()
                val pids = line.substring(idx + 1).trim()
                    .split(' ')
                    .mapNotNull { it.toIntOrNull() }
                if (pids.isNotEmpty()) {
                    runningPids[pkg] = pids
                }
            }

            val modules = sections["MODULES"].orEmpty()
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            val logcat = sections["LOGCAT"].orEmpty()
                .map { redactSensitiveLine(it) }
                .filter { it.isNotBlank() }

            val lspdFile = sections["LSPD_FILE"]?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            val lspdLogs = sections["LSPD_LOG"].orEmpty()
                .map { redactSensitiveLine(it) }
                .filter { it.isNotBlank() }
            val bypassNodes = sections["BYPASS_NODES"].orEmpty()
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            RootDeepLogResult(
                requested = true,
                rootGranted = true,
                runningTargetPids = runningPids,
                ksuModules = modules,
                logcatLines = logcat,
                lsposedLogLines = lspdLogs,
                lsposedLogFile = lspdFile,
                bypassNodesLs = bypassNodes,
                note = if (!finished) "partial (timeout)" else null,
            )
        }.getOrElse { err ->
            RootDeepLogResult(
                requested = true,
                rootGranted = false,
                runningTargetPids = emptyMap(),
                ksuModules = emptyList(),
                logcatLines = emptyList(),
                lsposedLogLines = emptyList(),
                lsposedLogFile = null,
                note = err.message ?: err.javaClass.simpleName,
            )
        }
    }

    private fun parseRootSections(raw: String): Map<String, List<String>> {
        val result = LinkedHashMap<String, MutableList<String>>()
        var current: String? = null
        for (line in raw.lineSequence()) {
            if (line.startsWith("===") && line.endsWith("===") && line.length > 6) {
                current = line.substring(3, line.length - 3)
                result.putIfAbsent(current, mutableListOf())
            } else if (current != null) {
                result[current]?.add(line)
            }
        }
        return result
    }

    private fun buildEnvChecks(
        env: EnvironmentDiagInfo,
        snapshots: List<ProcessDiagSnapshot>,
        rootLogs: RootDeepLogResult,
        strings: AppStrings,
    ): List<EnvCheckRow> {
        val rows = mutableListOf<EnvCheckRow>()

        // 1. LSPosed service binding
        rows += if (env.isLsposedActive) {
            EnvCheckRow(
                title = strings.diagCheckLsposedTitle,
                detail = "${env.frameworkName.ifBlank { "LSPosed" }} ${env.frameworkVersion} (API ${env.apiVersion}) • ${env.grantedScopes.size} scopes",
                severity = DiagSeverity.PASS,
            )
        } else {
            EnvCheckRow(
                title = strings.diagCheckLsposedTitle,
                detail = strings.diagCheckLsposedInactive,
                severity = DiagSeverity.FAIL,
            )
        }

        // 2. RemotePreferences sync
        rows += when {
            !env.isLsposedActive -> EnvCheckRow(
                title = strings.diagCheckPrefsSyncTitle,
                detail = strings.diagCheckPrefsNoService,
                severity = DiagSeverity.FAIL,
            )
            env.remotePrefsSyncOk -> EnvCheckRow(
                title = strings.diagCheckPrefsSyncTitle,
                detail = "${strings.diagCheckPrefsSynced} (${env.remoteKeyCount} keys)",
                severity = DiagSeverity.PASS,
            )
            else -> EnvCheckRow(
                title = strings.diagCheckPrefsSyncTitle,
                detail = "${strings.diagCheckPrefsMismatchPrefix} (${env.mismatchKeys.size}): ${env.mismatchKeys.take(4).joinToString(", ")}",
                severity = DiagSeverity.WARN,
            )
        }

        // 3. Live Probe response count
        val coreExpected = FeatureScopeCatalog.ALWAYS_RUNNING_SCOPES.filter {
            FeatureScopeCatalog.isScopeGranted(it, env.grantedScopes)
        }
        val missingCore = coreExpected.filter { scope ->
            snapshots.none { FeatureScopeCatalog.matchesSnapshot(scope, it) }
        }
        val procNames = snapshots.map { if (it.isSystemServer) "system_server" else it.processName }.distinct()
        rows += when {
            !env.isLsposedActive -> EnvCheckRow(
                title = strings.diagCheckProbeTitle,
                detail = strings.diagCheckLsposedInactive,
                severity = DiagSeverity.FAIL,
            )
            missingCore.isNotEmpty() -> EnvCheckRow(
                title = strings.diagCheckProbeTitle,
                detail = "${strings.diagCheckProbeCoreMissing}: ${missingCore.joinToString(", ")} (${snapshots.size} ${strings.diagCheckProbeRespondedUnit})",
                severity = DiagSeverity.FAIL,
            )
            snapshots.isEmpty() -> EnvCheckRow(
                title = strings.diagCheckProbeTitle,
                detail = strings.diagCheckProbeNone,
                severity = DiagSeverity.WARN,
            )
            else -> EnvCheckRow(
                title = strings.diagCheckProbeTitle,
                detail = "${snapshots.size} ${strings.diagCheckProbeRespondedUnit}: ${procNames.take(5).joinToString(", ")}${if (procNames.size > 5) "…" else ""}",
                severity = DiagSeverity.PASS,
            )
        }

        // 4. Root deep logs status (only shown if user toggled it on)
        if (rootLogs.requested) {
            rows += if (rootLogs.rootGranted) {
                EnvCheckRow(
                    title = strings.diagCheckRootLogsTitle,
                    detail = "logcat: ${rootLogs.logcatLines.size} • LSPosed: ${rootLogs.lsposedLogLines.size} • modules: ${rootLogs.ksuModules.size}",
                    severity = DiagSeverity.PASS,
                )
            } else {
                EnvCheckRow(
                    title = strings.diagCheckRootLogsTitle,
                    detail = "${strings.diagCheckRootDenied}${rootLogs.note?.let { " ($it)" }.orEmpty()}",
                    severity = DiagSeverity.WARN,
                )
            }
        }

        return rows
    }

    private fun evaluateFeatures(
        context: Context,
        service: XposedService?,
        env: EnvironmentDiagInfo,
        snapshots: List<ProcessDiagSnapshot>,
        rootLogs: RootDeepLogResult,
        strings: AppStrings,
    ): List<FeatureDiagItem> {
        val remotePrefs = HookPreferences.getRemotePrefs(service)
        val localPrefs = HookPreferences.getLocalMirrorPrefs(context)
        val pm = context.packageManager

        val items = mutableListOf<FeatureDiagItem>()

        for (feature in FeatureRegistry.features) {
            val key = HookPreferences.featureEnabledKey(feature.id)
            val savedEnabled = HookPreferences.readFeatureSavedEnabled(
                feature.id,
                feature.defaultEnabled,
                key,
                remotePrefs,
                localPrefs,
            )
            val spec = FeatureScopeCatalog.specFor(feature.id, feature.targetPackage)
            items += evaluateSingleFeature(
                context = context,
                featureId = feature.id,
                title = feature.titleProvider(strings),
                enabled = savedEnabled,
                spec = spec,
                env = env,
                snapshots = snapshots,
                rootLogs = rootLogs,
                strings = strings,
                anyRequiredScopeSufficient =
                    feature.id == FeatureRegistry.FEATURE_ISLAND_AOD_MUSIC,
            )
        }

        // Also include Built-in Extra Hook: KSU Hide Jailbreak
        val ksuEnabled = HookPreferences.isExtraKsuHideJailbreakEnabled(context, service)
        val installedKsuManagers = FeatureScopeCatalog.KSU_MANAGER_PACKAGES.filter { pkg ->
            runCatching { pm.getPackageInfo(pkg, 0); true }.getOrDefault(false)
        }
        val ksuSpec = FeatureScopeSpec(
            requiredScopes = if (installedKsuManagers.isNotEmpty()) installedKsuManagers else emptyList(),
            optionalScopes = emptyList(),
        )
        items += evaluateSingleFeature(
            context = context,
            featureId = HookPreferences.KEY_EXTRA_KSU_HIDE_JAILBREAK,
            title = strings.extrasKsuHideTitle,
            enabled = ksuEnabled,
            spec = ksuSpec,
            env = env,
            snapshots = snapshots,
            rootLogs = rootLogs,
            strings = strings,
            anyRequiredScopeSufficient = true,
        )

        return items.sortedWith(
            compareByDescending<FeatureDiagItem> { it.enabled }
                .thenBy {
                    when (it.severity) {
                        DiagSeverity.FAIL -> 0
                        DiagSeverity.WARN -> 1
                        DiagSeverity.IDLE -> 2
                        DiagSeverity.PASS -> 3
                    }
                }
                .thenBy { it.title },
        )
    }

    private fun evaluateSingleFeature(
        context: Context,
        featureId: String,
        title: String,
        enabled: Boolean,
        spec: FeatureScopeSpec,
        env: EnvironmentDiagInfo,
        snapshots: List<ProcessDiagSnapshot>,
        rootLogs: RootDeepLogResult,
        strings: AppStrings,
        anyRequiredScopeSufficient: Boolean = false,
    ): FeatureDiagItem {
        val allScopes = (spec.requiredScopes + spec.optionalScopes).distinct()
        val missingRequired = if (anyRequiredScopeSufficient && spec.requiredScopes.isNotEmpty()) {
            val anyGranted = spec.requiredScopes.any { FeatureScopeCatalog.isScopeGranted(it, env.grantedScopes) }
            if (anyGranted) emptyList() else spec.requiredScopes
        } else {
            spec.requiredScopes.filterNot { FeatureScopeCatalog.isScopeGranted(it, env.grantedScopes) }
        }
        val missingOptional = spec.optionalScopes.filterNot { FeatureScopeCatalog.isScopeGranted(it, env.grantedScopes) }

        // Freestyle Control Center and iOS 26 Control Center share a single FreestyleControlCenterHook
        // instance; whichever installs second inherits the already-attached hooks cleanly.
        val sharedHookFallbackId = when (featureId) {
            FeatureRegistry.FEATURE_IOS26_CONTROL_CENTER -> FeatureRegistry.FEATURE_FREESTYLE_CONTROL_CENTER
            FeatureRegistry.FEATURE_FREESTYLE_CONTROL_CENTER -> FeatureRegistry.FEATURE_IOS26_CONTROL_CENTER
            else -> null
        }
        val matchingSnaps = snapshots.filter { snap ->
            allScopes.any { scope -> FeatureScopeCatalog.matchesSnapshot(scope, snap) } ||
                snap.features.containsKey(featureId) ||
                (sharedHookFallbackId != null && snap.features.containsKey(sharedHookFallbackId))
        }
        val featureRecs = matchingSnaps.mapNotNull { snap ->
            val direct = snap.features[featureId]
            if (direct != null && direct.hooksInstalled > 0) {
                direct
            } else if (sharedHookFallbackId != null) {
                snap.features[sharedHookFallbackId] ?: direct
            } else {
                direct
            }
        }
        val hooksInstalled = featureRecs.sumOf { it.hooksInstalled }
        val mergedHookHits = LinkedHashMap<String, Int>()
        for (rec in featureRecs) {
            val procPrefix = if (rec.packageName == "android") "system" else rec.packageName
            for ((hookName, hits) in rec.hookHits) {
                val displayKey = if (featureRecs.size > 1) "[$procPrefix] $hookName" else hookName
                mergedHookHits[displayKey] = (mergedHookHits[displayKey] ?: 0) + hits
            }
        }
        val totalHits = featureRecs.sumOf { it.totalHits }
        val classInspections = mergeClassInspections(
            matchingSnaps.flatMap { snap ->
                snap.inspections[featureId].orEmpty().ifEmpty {
                    if (sharedHookFallbackId != null) snap.inspections[sharedHookFallbackId].orEmpty() else emptyList()
                }
            },
        )
        val warnings = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val infos = mutableListOf<String>()

        for (rec in featureRecs) {
            val procPrefix = if (rec.packageName == "android") "system" else rec.packageName
            rec.warnings.forEach { warnings += "[$procPrefix] $it" }
            rec.errors.forEach { errors += "[$procPrefix] $it" }
            rec.infos.forEach { infos += "[$procPrefix] $it" }
        }

        // Feature-specific extra runtime checks
        if (enabled) {
            appendFeaturePrerequisiteChecks(context, featureId, rootLogs, warnings, infos)
        }

        val respondingProcs = matchingSnaps.map {
            if (it.isSystemServer) "system_server" else it.processName
        }.distinct()

        val forceStopPkgs = spec.requiredScopes.filter {
            it != FeatureRegistry.PKG_SYSTEM && it != "android"
        }

        fun buildItem(
            severity: DiagSeverity,
            summary: String,
            itemEnabled: Boolean = enabled,
            itemHooks: Int = hooksInstalled,
            itemResponding: List<String> = respondingProcs,
        ) = FeatureDiagItem(
            featureId = featureId,
            title = title,
            enabled = itemEnabled,
            severity = severity,
            summary = summary,
            hooksInstalled = itemHooks,
            totalHits = totalHits,
            hookHits = mergedHookHits,
            classInspections = classInspections,
            targetProcesses = allScopes,
            respondingProcesses = itemResponding,
            missingRequiredScopes = missingRequired,
            missingOptionalScopes = missingOptional,
            warnings = warnings,
            errors = errors,
            infos = infos,
            forceStopPackages = forceStopPkgs,
        )

        if (!enabled) {
            return buildItem(DiagSeverity.IDLE, strings.diagFeatureDisabled, itemEnabled = false)
        }

        if (!env.isLsposedActive) {
            return buildItem(DiagSeverity.FAIL, strings.diagCheckLsposedInactive, itemHooks = 0, itemResponding = emptyList())
        }

        if (missingRequired.isNotEmpty()) {
            return buildItem(DiagSeverity.FAIL, "${strings.diagMissingScopePrefix}: ${missingRequired.joinToString(", ")}")
        }

        // Check whether required target processes actually responded to the live probe
        val requiredUnresponsive = spec.requiredScopes.filter { scope ->
            FeatureScopeCatalog.isScopeGranted(scope, env.grantedScopes) &&
                snapshots.none { FeatureScopeCatalog.matchesSnapshot(scope, it) }
        }
        val anyRequiredResponded = spec.requiredScopes.any { scope ->
            snapshots.any { FeatureScopeCatalog.matchesSnapshot(scope, it) }
        }
        val effectiveUnresponsive = if (anyRequiredScopeSufficient && anyRequiredResponded) {
            emptyList()
        } else {
            requiredUnresponsive
        }

        if (effectiveUnresponsive.isNotEmpty()) {
            // Check LSPosed/logcat history (when Root Deep Scan is enabled) before reporting IDLE/FAIL
            val logEvidence = findLspLogEvidence(featureId, rootLogs)
            if (logEvidence != null) {
                if (logEvidence.isError) {
                    errors += "[LSPosed log] ${logEvidence.line}"
                    return buildItem(
                        DiagSeverity.FAIL,
                        "${errors.size} ${strings.diagErrorsUnit}: ${logEvidence.line.take(90)}",
                    )
                } else {
                    infos += "[LSPosed log] ${logEvidence.line}"
                    return buildItem(
                        if (warnings.isNotEmpty()) DiagSeverity.WARN else DiagSeverity.PASS,
                        strings.diagConfirmedLspLog,
                    )
                }
            }

            val hasAlwaysRunningMissing = effectiveUnresponsive.any { it in FeatureScopeCatalog.ALWAYS_RUNNING_SCOPES }
            val confirmedRunningViaRoot = rootLogs.rootGranted && effectiveUnresponsive.any { pkg ->
                rootLogs.runningTargetPids[pkg]?.isNotEmpty() == true
            }
            val severity = if (hasAlwaysRunningMissing || confirmedRunningViaRoot) DiagSeverity.FAIL else DiagSeverity.IDLE
            val summary = when {
                hasAlwaysRunningMissing -> "${strings.diagCoreProcNotHooked}: ${effectiveUnresponsive.joinToString(", ")}"
                confirmedRunningViaRoot -> "${strings.diagAppRunningNotHooked}: ${effectiveUnresponsive.joinToString(", ")}"
                else -> "${strings.diagTargetNotRunning}: ${effectiveUnresponsive.joinToString(", ")}"
            }
            return buildItem(severity, summary)
        }

        if (errors.isNotEmpty()) {
            return buildItem(
                DiagSeverity.FAIL,
                "${errors.size} ${strings.diagErrorsUnit}: ${errors.first().take(90)}",
            )
        }

        if (hooksInstalled == 0 && featureRecs.isNotEmpty()) {
            return buildItem(DiagSeverity.WARN, strings.diagZeroHooksWarn, itemHooks = 0)
        }

        // Only real hook warnings escalate to WARN; missing optional scopes (e.g. GMS for FCMFix)
        // stay informational inside details/report so healthy features cleanly report PASS.
        if (warnings.isNotEmpty()) {
            val warnParts = mutableListOf<String>()
            if (hooksInstalled > 0) warnParts += "$hooksInstalled hooks"
            warnParts += "${warnings.size} ${strings.diagWarningsUnit}"
            return buildItem(DiagSeverity.WARN, warnParts.joinToString(" • "))
        }

        val cachedTs = matchingSnaps.mapNotNull { it.fromCacheAtMs }.maxOrNull()
        val cachedSuffix = if (cachedTs != null && matchingSnaps.all { it.fromCacheAtMs != null }) {
            val hhmm = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(cachedTs))
            " • ${strings.diagConfirmedCachedPrefix} $hhmm"
        } else {
            ""
        }

        val hitsSuffix = if (hooksInstalled > 0) " (${totalHits} hits)" else ""
        return buildItem(
            DiagSeverity.PASS,
            (if (hooksInstalled > 0) "$hooksInstalled hooks OK$hitsSuffix" else strings.diagStatusPass) + cachedSuffix,
        )
    }

    private data class LspLogEvidence(val line: String, val isError: Boolean)

    private fun findLspLogEvidence(featureId: String, rootLogs: RootDeepLogResult): LspLogEvidence? {
        if (!rootLogs.rootGranted) return null
        val tags = FeatureScopeCatalog.logTagsFor(featureId)
        if (tags.isEmpty()) return null
        val combined = rootLogs.lsposedLogLines + rootLogs.logcatLines
        if (combined.isEmpty()) return null

        val matching = combined.filter { line -> tags.any { tag -> line.contains(tag) } }
        if (matching.isEmpty()) return null

        val errLine = matching.lastOrNull { line ->
            line.contains(" E/") || line.contains(" E ") || line.contains("Exception", ignoreCase = true) ||
                line.contains("Failed", ignoreCase = true)
        }
        if (errLine != null) return LspLogEvidence(errLine.take(220), isError = true)

        val okLine = matching.lastOrNull { line ->
            line.contains("Hooked", ignoreCase = true) ||
                line.contains("Installed", ignoreCase = true) ||
                line.contains("Loaded", ignoreCase = true) ||
                line.contains("Patched", ignoreCase = true) ||
                line.contains("Observing", ignoreCase = true)
        } ?: matching.last()
        return LspLogEvidence(okLine.take(220), isError = false)
    }

    private fun appendFeaturePrerequisiteChecks(
        context: Context,
        featureId: String,
        rootLogs: RootDeepLogResult,
        warnings: MutableList<String>,
        infos: MutableList<String>,
    ) {
        when (featureId) {
            FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE -> {
                val nodeState = runCatching {
                    Settings.Global.getString(context.contentResolver, AutoBypassChargeHook.SETTING_NODE_STATE)
                }.getOrNull().orEmpty()
                when (nodeState) {
                    AutoBypassChargeHook.STATE_READY -> {
                        infos += "Bypass node state (system_server): ready"
                    }
                    AutoBypassChargeHook.STATE_PARTIAL -> {
                        infos += "Bypass node state (system_server): partial"
                    }
                    AutoBypassChargeHook.STATE_DENIED -> {
                        warnings += "Bypass node permission denied in system_server (tap Grant Permission in Bypass Charge settings)"
                    }
                    AutoBypassChargeHook.STATE_UNSUPPORTED -> {
                        warnings += "Kernel reports no supported bypass charge node"
                    }
                }
                if (rootLogs.rootGranted) {
                    if (rootLogs.bypassNodesLs.isNotEmpty()) {
                        if (nodeState != AutoBypassChargeHook.STATE_READY && nodeState != AutoBypassChargeHook.STATE_PARTIAL) {
                            val writable = rootLogs.bypassNodesLs.any { line ->
                                val perm = line.substringBefore(' ')
                                (perm.length >= 9 && perm[8] == 'w') ||
                                    (line.contains(" system ") && perm.length >= 6 && (perm[2] == 'w' || perm[5] == 'w'))
                            }
                            if (!writable) {
                                warnings += "Sysfs bypass node is not writable by system_server (tap Grant Permission in Bypass Charge settings)"
                            }
                        }
                        rootLogs.bypassNodesLs.forEach { infos += "sysfs: $it" }
                    } else if (nodeState.isEmpty()) {
                        warnings += "No known vivo/qcom sysfs bypass charge node found (/sys/class/cms_class/disable_charge)"
                    }
                }
            }
            FeatureRegistry.FEATURE_KEEP_ACCESSIBILITY -> {
                val activeA11y = runCatching {
                    Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                }.getOrNull().orEmpty()
                val count = activeA11y.split(':').count { it.isNotBlank() }
                infos += "Currently active accessibility services: $count"
            }
        }
    }

    fun defaultReportFileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "OriginHooks_diag_$stamp.txt"
    }

    fun formatShortSummary(report: DiagnosticsReport): String = buildString {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(report.generatedAtMs))
        appendLine("OriginHooks Diagnostic Summary ($ts)")
        appendLine("App: v${report.env.appVersionName} (${report.env.appVersionCode})")
        appendLine("Device: ${report.env.manufacturer} ${report.env.model} (${report.env.device}) • ${report.env.originOsVersion} • Android ${report.env.androidVersion} (API ${report.env.sdkInt})")
        appendLine("LSPosed: ${if (report.env.isLsposedActive) "${report.env.frameworkName} ${report.env.frameworkVersion} API ${report.env.apiVersion}" else "INACTIVE"}")
        appendLine("Result: PASS=${report.passCount} | WARN=${report.warnCount} | IDLE=${report.idleCount} | FAIL=${report.failCount}")
        if (report.userNote.isNotBlank() || report.userReportedFeatureIds.isNotEmpty()) {
            appendLine("\nUser Reported Issue:")
            if (report.userNote.isNotBlank()) appendLine("Note: ${report.userNote}")
            val marked = report.featureItems.filter { it.featureId in report.userReportedFeatureIds }
            for (m in marked) {
                appendLine("- [USER_MARKED] ${m.title} (${m.featureId}): ${m.summary} | hooks=${m.hooksInstalled}, hits=${m.totalHits}")
            }
        }
        val issues = report.enabledItems.filter { it.severity == DiagSeverity.FAIL || it.severity == DiagSeverity.WARN }
        if (issues.isNotEmpty()) {
            appendLine("\nIssues (${issues.size}):")
            for (item in issues) {
                appendLine("- [${item.severity}] ${item.title} (${item.featureId}): ${item.summary}")
                item.errors.take(2).forEach { appendLine("    ERR: $it") }
                item.warnings.take(2).forEach { appendLine("    WARN: $it") }
            }
        }
    }

    fun formatFullReportText(report: DiagnosticsReport): String = buildString {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date(report.generatedAtMs))
        appendLine("============================================================")
        appendLine("  ORIGINHOOKS DIAGNOSTIC REPORT")
        appendLine("============================================================")
        appendLine("Generated : $ts (${report.durationMs} ms)")
        appendLine("App       : OriginHooks v${report.env.appVersionName} (code ${report.env.appVersionCode})")
        appendLine("Summary   : PASS=${report.passCount} | WARN=${report.warnCount} | IDLE=${report.idleCount} | FAIL=${report.failCount} (enabled=${report.enabledItems.size}/${report.featureItems.size})")
        appendLine()

        if (report.userNote.isNotBlank() || report.userReportedFeatureIds.isNotEmpty()) {
            appendLine("--- [0] USER REPORTED ISSUE ---")
            if (report.userNote.isNotBlank()) {
                appendLine("User Note : ${report.userNote}")
            }
            val marked = report.featureItems.filter { it.featureId in report.userReportedFeatureIds }
            if (marked.isNotEmpty()) {
                appendLine("Marked Broken Features (${marked.size}):")
                for (m in marked) {
                    appendLine("* ${m.title} (${m.featureId}) -> [${m.severity}] ${m.summary} (hooks=${m.hooksInstalled}, totalHits=${m.totalHits})")
                    if (m.hookHits.isNotEmpty()) {
                        m.hookHits.entries.sortedBy { it.key }.forEach { (h, c) ->
                            val zeroFlag = if (c == 0) "  <-- NEVER INVOKED" else ""
                            appendLine("    hook: $h [hits=$c]$zeroFlag")
                        }
                    }
                    m.errors.forEach { appendLine("    ERR : $it") }
                    m.warnings.forEach { appendLine("    WARN: $it") }
                }
            }
            appendLine()
        }

        appendLine("--- [1] DEVICE & ROM ---")
        appendLine("Brand/Model : ${report.env.manufacturer} / ${report.env.brand} / ${report.env.model} (${report.env.device})")
        appendLine("OriginOS    : ${report.env.originOsVersion}")
        appendLine("Android     : ${report.env.androidVersion} (API ${report.env.sdkInt}) • ABI: ${report.env.abi}")
        appendLine("Build       : ${report.env.buildDisplay}")
        appendLine()

        appendLine("--- [2] LSPOSED & PREFERENCES ---")
        appendLine("Active      : ${report.env.isLsposedActive}")
        if (report.env.isLsposedActive) {
            appendLine("Framework   : ${report.env.frameworkName} ${report.env.frameworkVersion} (API ${report.env.apiVersion})")
        }
        appendLine("Scopes (${report.env.grantedScopes.size}): ${report.env.grantedScopes.sorted().joinToString(", ")}")
        appendLine("Prefs Sync  : ok=${report.env.remotePrefsSyncOk} (remote=${report.env.remoteKeyCount}, local=${report.env.localKeyCount})")
        if (report.env.mismatchKeys.isNotEmpty()) {
            appendLine("MismatchKeys: ${report.env.mismatchKeys.joinToString(", ")}")
        }
        appendLine()

        appendLine("--- [3] ENVIRONMENT CHECKS ---")
        for (c in report.envChecks) {
            appendLine("[${c.severity}] ${c.title}: ${c.detail}")
        }
        appendLine()

        appendLine("--- [4] TARGET SYSTEM APPS ---")
        for (app in report.env.targetApps) {
            val status = if (app.installed) "v${app.versionName} (${app.versionCode})" else "NOT INSTALLED"
            appendLine("- ${app.packageName}: $status")
        }
        appendLine()

        appendLine("--- [5] ENABLED FEATURES DIAGNOSTICS (${report.enabledItems.size}) ---")
        if (report.enabledItems.isEmpty()) {
            appendLine("(No features currently enabled)")
        } else {
            for (item in report.enabledItems) {
                val markedTag = if (item.featureId in report.userReportedFeatureIds) " [USER_MARKED]" else ""
                appendLine("[${item.severity}]$markedTag ${item.title} (${item.featureId})")
                appendLine("  Summary   : ${item.summary}")
                appendLine("  Hooks     : ${item.hooksInstalled} (totalHits=${item.totalHits}) | Responding: ${item.respondingProcesses.ifEmpty { listOf("none") }.joinToString(", ")}")
                if (item.hookHits.isNotEmpty()) {
                    val hookSummary = item.hookHits.entries
                        .sortedBy { it.key }
                        .joinToString(", ") { (name, hits) -> "$name=$hits" }
                    appendLine("  HookHits  : $hookSummary")
                }
                if (item.missingRequiredScopes.isNotEmpty()) {
                    appendLine("  MissingReq: ${item.missingRequiredScopes.joinToString(", ")}")
                }
                if (item.missingOptionalScopes.isNotEmpty()) {
                    appendLine("  MissingOpt: ${item.missingOptionalScopes.joinToString(", ")}")
                }
                item.errors.forEach { appendLine("  ERROR     : $it") }
                item.warnings.forEach { appendLine("  WARN      : $it") }
                item.infos.forEach { appendLine("  INFO      : $it") }
            }
        }
        appendLine()

        appendLine("--- [6] LIVE PROCESS SNAPSHOTS (${report.processSnapshots.size}) ---")
        if (report.processSnapshots.isEmpty()) {
            appendLine("(No hooked processes responded to live probe)")
        } else {
            for (snap in report.processSnapshots) {
                val srcTag = if (snap.fromCacheAtMs != null) " [cached]" else " [live]"
                appendLine("* ${snap.processName}$srcTag (pkg=${snap.packageName}, pid=${snap.pid}, sys=${snap.isSystemServer}, uptime=${snap.uptimeSec}s, hotReloads=${snap.hotReloadCount}, prefsKeys=${snap.remotePrefsKeyCount})")
                snap.moduleErrors.forEach { appendLine("  MOD_ERR : $it") }
                snap.moduleWarnings.forEach { appendLine("  MOD_WARN: $it") }
                val totalHooks = snap.features.values.sumOf { it.hooksInstalled }
                val errFeatures = snap.features.values.filter { it.errors.isNotEmpty() }
                appendLine("  Features: ${snap.features.size} tracked, $totalHooks total hooks, ${errFeatures.size} with errors")
                for (f in errFeatures) {
                    f.errors.forEach { appendLine("    [${f.featureId}] ERR: $it") }
                }
            }
        }
        appendLine()

        appendLine("--- [7] ROOT DEEP SCAN ---")
        if (!report.rootLogs.requested) {
            appendLine("(Skipped — Root Deep Scan toggle OFF)")
        } else if (!report.rootLogs.rootGranted) {
            appendLine("Root unavailable/denied: ${report.rootLogs.note ?: "unknown"}")
        } else {
            appendLine("Root granted: true${report.rootLogs.note?.let { " ($it)" }.orEmpty()}")
            appendLine("Running target PIDs (${report.rootLogs.runningTargetPids.size}):")
            for ((pkg, pids) in report.rootLogs.runningTargetPids) {
                appendLine("  $pkg: ${pids.joinToString(", ")}")
            }
            if (report.rootLogs.ksuModules.isNotEmpty()) {
                appendLine("Magisk/KSU Modules (${report.rootLogs.ksuModules.size}):")
                report.rootLogs.ksuModules.forEach { appendLine("  - $it") }
            }
            appendLine()
            appendLine("--- [7a] LOGCAT (OriginHooks/LSPosed, ${report.rootLogs.logcatLines.size} lines) ---")
            if (report.rootLogs.logcatLines.isEmpty()) {
                appendLine("(empty)")
            } else {
                report.rootLogs.logcatLines.forEach { appendLine(it) }
            }
            appendLine()
            appendLine("--- [7b] LSPOSED MODULE LOG (${report.rootLogs.lsposedLogFile ?: "not found"}, ${report.rootLogs.lsposedLogLines.size} lines) ---")
            if (report.rootLogs.lsposedLogLines.isEmpty()) {
                appendLine("(empty)")
            } else {
                report.rootLogs.lsposedLogLines.forEach { appendLine(it) }
            }
        }
        appendLine()

        val allInspections = collectRelevantInspections(report)
        if (allInspections.isNotEmpty()) {
            appendLine("--- [8] CLASS REFLECTION INSPECTOR (CROSS-ROM / OS5 SIGNATURES) ---")
            for ((fid, entries) in allInspections) {
                appendLine("## Feature: $fid (${entries.size} classes inspected)")
                for ((d, checkedProcs) in entries) {
                    if (!d.found) {
                        val outerHint = d.outerFound?.let { " (outerFound=$it)" }.orEmpty()
                        val procHint = if (checkedProcs.isNotEmpty()) " [checked in: ${checkedProcs.sorted().joinToString(", ")}]" else ""
                        appendLine("  [NOT_FOUND] ${d.className}$outerHint$procHint")
                    } else {
                        appendLine("  [FOUND] ${d.className} extends ${d.superClass} (methods=${d.totalMethods}, fields=${d.totalFields})")
                        if (d.methods.isNotEmpty()) {
                            appendLine("    Methods (${d.methods.size}/${d.totalMethods}):")
                            d.methods.forEach { appendLine("      - $it") }
                        }
                        if (d.fields.isNotEmpty()) {
                            appendLine("    Fields (${d.fields.size}/${d.totalFields}):")
                            d.fields.forEach { appendLine("      - $it") }
                        }
                    }
                }
            }
            appendLine()
        }
        appendLine("============================================================")
    }

    /**
     * Merges Reflection dumps across processes, always preferring `[FOUND]` over `[NOT_FOUND]`
     * and keeping the richer signature dump if found in multiple ClassLoaders.
     */
    private fun mergeClassInspections(dumps: List<ClassInspectionDump>): List<ClassInspectionDump> {
        val merged = LinkedHashMap<String, ClassInspectionDump>()
        for (d in dumps) {
            val prev = merged[d.className]
            if (prev == null ||
                (!prev.found && d.found) ||
                (prev.found && d.found && (d.totalMethods + d.totalFields) > (prev.totalMethods + prev.totalFields))
            ) {
                merged[d.className] = d
            }
        }
        return merged.values.toList()
    }

    /**
     * Collects deduplicated Reflection inspections ONLY for features explicitly marked by the user
     * or whose aggregated cross-process status is not `PASS` (`FAIL` / `WARN` / `IDLE`).
     * This prevents secondary processes of a healthy `PASS` feature from polluting section [8]
     * with misleading `[NOT_FOUND]` entries for classes that live in another process.
     */
    fun collectRelevantInspections(
        report: DiagnosticsReport,
    ): Map<String, List<Pair<ClassInspectionDump, Set<String>>>> {
        val severityByFeature = report.featureItems.associate { it.featureId to it.severity }
        val relevant = LinkedHashMap<String, LinkedHashMap<String, Pair<ClassInspectionDump, MutableSet<String>>>>()

        for (snap in report.processSnapshots) {
            val procLabel = if (snap.isSystemServer) "system_server" else snap.processName
            for ((fid, dumps) in snap.inspections) {
                val isMarked = fid in report.userReportedFeatureIds
                val sev = severityByFeature[fid]
                val isGloballyHealthy = sev == DiagSeverity.PASS
                if (!isMarked && isGloballyHealthy) continue

                val byClass = relevant.getOrPut(fid) { LinkedHashMap() }
                for (d in dumps) {
                    val existing = byClass[d.className]
                    if (existing == null) {
                        byClass[d.className] = d to linkedSetOf(procLabel)
                    } else {
                        val (prev, procs) = existing
                        procs.add(procLabel)
                        if ((!prev.found && d.found) ||
                            (prev.found && d.found && (d.totalMethods + d.totalFields) > (prev.totalMethods + prev.totalFields))
                        ) {
                            byClass[d.className] = d to procs
                        }
                    }
                }
            }
        }
        return relevant.mapValues { (_, byClass) -> byClass.values.toList() }
    }

    private const val DIAG_CACHE_TTL_MS = 60L * 60L * 1000L

    fun cleanupStaleCachedReports(context: Context) {
        val dir = File(context.cacheDir, "diagnostics")
        if (!dir.isDirectory) return
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { file ->
            if (
                file.isFile &&
                file.name.startsWith("OriginHooks_diag_") &&
                now - file.lastModified() > DIAG_CACHE_TTL_MS
            ) {
                try {
                    file.delete()
                } catch (_: Throwable) {
                    // Best-effort cache cleanup.
                }
            }
        }
    }

    fun writeShareableReportUri(context: Context, report: DiagnosticsReport): Result<Uri> = runCatching {
        val dir = File(context.cacheDir, "diagnostics").apply { mkdirs() }
        // Clean older cached report files safely (non-recursive)
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.name.startsWith("OriginHooks_diag_")) {
                runCatching { f.delete() }
            }
        }
        val outFile = File(dir, defaultReportFileName())
        outFile.writeText(formatFullReportText(report), Charsets.UTF_8)
        FileProvider.getUriForFile(context, FILE_PROVIDER_AUTHORITY, outFile)
    }

    fun exportReportToUri(context: Context, uri: Uri, report: DiagnosticsReport): Result<Unit> = runCatching {
        val text = formatFullReportText(report)
        val os = context.contentResolver.openOutputStream(uri, "wt")
            ?: error("Cannot open output stream")
        os.use {
            it.write(text.toByteArray(Charsets.UTF_8))
            it.flush()
        }
    }

    fun shareReportFile(context: Context, report: DiagnosticsReport, chooserTitle: String): Result<Unit> = runCatching {
        val uri = writeShareableReportUri(context, report).getOrThrow()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "OriginHooks v${report.env.appVersionName} Diagnostic Report")
            putExtra(Intent.EXTRA_TEXT, formatShortSummary(report))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun copySummaryToClipboard(context: Context, report: DiagnosticsReport) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("OriginHooks Diagnostics", formatShortSummary(report)))
    }

    private fun inspectPackageVersion(pm: PackageManager, pkg: String): TargetAppVersion {
        return runCatching {
            val info = pm.getPackageInfo(pkg, 0)
            val vName = info.versionName.orEmpty().ifBlank { "?" }
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            TargetAppVersion(pkg, true, vName, vCode)
        }.getOrDefault(TargetAppVersion(pkg, false, "", 0L))
    }

    private fun readSystemProp(key: String): String = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val method = cls.getMethod("get", String::class.java, String::class.java)
        (method.invoke(null, key, "") as? String).orEmpty().trim()
    }.getOrDefault("")

    private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val PROBE_NONCE_REGEX = Regex("diag_probe_request[^\\s]*")

    private fun redactSensitiveLine(line: String): String {
        var out = line
        out = EMAIL_REGEX.replace(out, "<redacted-email>")
        out = PROBE_NONCE_REGEX.replace(out, "diag_probe_request=<redacted>")
        return out
    }
}
