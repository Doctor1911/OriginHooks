package com.originhooks.app.diagnostics

import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry

enum class DiagSeverity {
    PASS,
    IDLE,
    WARN,
    FAIL,
}

data class FeatureScopeSpec(
    val requiredScopes: List<String>,
    val optionalScopes: List<String> = emptyList(),
)

data class TargetAppVersion(
    val packageName: String,
    val installed: Boolean,
    val versionName: String,
    val versionCode: Long,
)

data class EnvCheckRow(
    val title: String,
    val detail: String,
    val severity: DiagSeverity,
)

data class ClassInspectionDump(
    val className: String,
    val found: Boolean,
    val outerFound: Boolean? = null,
    val superClass: String = "",
    val totalMethods: Int = 0,
    val methods: List<String> = emptyList(),
    val totalFields: Int = 0,
    val fields: List<String> = emptyList(),
)

data class FeatureProcessSnapshot(
    val featureId: String,
    val processName: String,
    val packageName: String,
    val installStarted: Boolean,
    val installFinished: Boolean,
    val hooksInstalled: Int,
    val totalHits: Long,
    val hookHits: Map<String, Int>,
    val warnings: List<String>,
    val errors: List<String>,
    val infos: List<String>,
)

data class ProcessDiagSnapshot(
    val processName: String,
    val packageName: String,
    val isSystemServer: Boolean,
    val pid: Int,
    val uptimeSec: Long,
    val hotReloadCount: Int,
    val frameworkName: String,
    val apiVersion: Int,
    val remotePrefsKeyCount: Int,
    val moduleWarnings: List<String>,
    val moduleErrors: List<String>,
    val features: Map<String, FeatureProcessSnapshot>,
    val inspections: Map<String, List<ClassInspectionDump>> = emptyMap(),
    val fromCacheAtMs: Long? = null,
)

data class FeatureDiagItem(
    val featureId: String,
    val title: String,
    val enabled: Boolean,
    val severity: DiagSeverity,
    val summary: String,
    val hooksInstalled: Int,
    val totalHits: Long = 0L,
    val hookHits: Map<String, Int> = emptyMap(),
    val classInspections: List<ClassInspectionDump> = emptyList(),
    val targetProcesses: List<String>,
    val respondingProcesses: List<String>,
    val missingRequiredScopes: List<String>,
    val missingOptionalScopes: List<String>,
    val warnings: List<String>,
    val errors: List<String>,
    val infos: List<String>,
    val forceStopPackages: List<String>,
)

data class RootDeepLogResult(
    val requested: Boolean,
    val rootGranted: Boolean,
    val runningTargetPids: Map<String, List<Int>>,
    val ksuModules: List<String>,
    val logcatLines: List<String>,
    val lsposedLogLines: List<String>,
    val lsposedLogFile: String?,
    val bypassNodesLs: List<String> = emptyList(),
    val note: String?,
)

data class EnvironmentDiagInfo(
    val appVersionName: String,
    val appVersionCode: Int,
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val androidVersion: String,
    val sdkInt: Int,
    val originOsVersion: String,
    val buildDisplay: String,
    val abi: String,
    val isLsposedActive: Boolean,
    val frameworkName: String,
    val frameworkVersion: String,
    val apiVersion: Int,
    val grantedScopes: Set<String>,
    val remotePrefsSyncOk: Boolean,
    val remoteKeyCount: Int,
    val localKeyCount: Int,
    val mismatchKeys: List<String>,
    val targetApps: List<TargetAppVersion>,
)

data class DiagnosticsReport(
    val generatedAtMs: Long,
    val durationMs: Long,
    val env: EnvironmentDiagInfo,
    val envChecks: List<EnvCheckRow>,
    val featureItems: List<FeatureDiagItem>,
    val processSnapshots: List<ProcessDiagSnapshot>,
    val rootLogs: RootDeepLogResult,
    val userReportedFeatureIds: Set<String> = emptySet(),
    val userNote: String = "",
) {
    val enabledItems: List<FeatureDiagItem> get() = featureItems.filter { it.enabled }
    val passCount: Int get() = enabledItems.count { it.severity == DiagSeverity.PASS }
    val idleCount: Int get() = enabledItems.count { it.severity == DiagSeverity.IDLE }
    val warnCount: Int get() = enabledItems.count { it.severity == DiagSeverity.WARN }
    val failCount: Int get() = enabledItems.count { it.severity == DiagSeverity.FAIL }
}

object FeatureScopeCatalog {
    val ALWAYS_RUNNING_SCOPES = setOf(
        FeatureRegistry.PKG_SYSTEM,
        FeatureRegistry.PKG_SYSTEMUI,
    )

    val KSU_MANAGER_PACKAGES = listOf(
        "me.yuki.fina",
        "me.weishu.kernelsu",
        "com.rifsxd.ksunext",
        "com.shirkneko.sukisu",
        "com.sukisu.nova",
        "org.bakasu.bakasu",
        "org.rouyashiki.yukisu",
        "com.resukisu.resukisu",
        "com.twj.wksu",
    )

    val TARGET_INSPECT_PACKAGES = listOf(
        FeatureRegistry.PKG_SYSTEMUI,
        FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN,
        FeatureRegistry.PKG_VIVO_GAMECUBE,
        FeatureRegistry.PKG_VIVO_GAMEWATCH,
        FeatureRegistry.PKG_VIVO_CAMERA,
        FeatureRegistry.PKG_PACKAGE_INSTALLER,
        FeatureRegistry.PKG_VIVO_MUSIC_WIDGET,
        FeatureRegistry.PKG_VIVO_UPSLIDE,
        FeatureRegistry.PKG_VIVO_SPS,
        FeatureRegistry.PKG_BBK_LAUNCHER,
        FeatureRegistry.PKG_VIVO_RECENTS,
        FeatureRegistry.PKG_VIVO_SMARTSHOT,
        FeatureRegistry.PKG_BBK_UPDATER,
        FeatureRegistry.PKG_SETTINGS,
        FeatureRegistry.PKG_GMS,
        FeatureRegistry.PKG_GOOGLE_APP,
    )

    fun specFor(featureId: String, primaryPackage: String): FeatureScopeSpec = when (featureId) {
        FeatureRegistry.FEATURE_SMARTSHOT_KEEP_SHOW_TOUCHES -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_VIVO_SMARTSHOT),
            optionalScopes = listOf(FeatureRegistry.PKG_SYSTEM),
        )
        FeatureRegistry.FEATURE_BLOCK_VIVO_OTA -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_BBK_UPDATER),
            optionalScopes = listOf(FeatureRegistry.PKG_VIVO_DAEMON),
        )
        FeatureRegistry.FEATURE_SYSTEMUI_AI_TO_HISTORY -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEMUI),
            optionalScopes = listOf(FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN),
        )
        FeatureRegistry.FEATURE_HIDE_DEV_MODE_NOTIF -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEM),
            optionalScopes = listOf(
                FeatureRegistry.PKG_SYSTEMUI,
                FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN,
                FeatureRegistry.PKG_SETTINGS,
            ),
        )
        FeatureRegistry.FEATURE_CIRCLE_TO_SEARCH -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEM),
            optionalScopes = listOf(
                FeatureRegistry.PKG_SYSTEMUI,
                FeatureRegistry.PKG_VIVO_UPSLIDE,
                FeatureRegistry.PKG_GOOGLE_APP,
            ),
        )
        FeatureRegistry.FEATURE_FCM_FIX -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEM),
            optionalScopes = listOf(FeatureRegistry.PKG_GMS),
        )
        FeatureRegistry.FEATURE_ATOM_WORKBENCH -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEM, FeatureRegistry.PKG_SYSTEMUI),
            optionalScopes = listOf(
                FeatureRegistry.PKG_BBK_LAUNCHER,
                FeatureRegistry.PKG_VIVO_UPSLIDE,
                FeatureRegistry.PKG_VIVO_RECENTS,
                FeatureRegistry.PKG_SETTINGS,
            ),
        )
        FeatureRegistry.FEATURE_DISABLE_FLAG_SECURE -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEM),
            optionalScopes = listOf(FeatureRegistry.PKG_SYSTEMUI, FeatureRegistry.PKG_VIVO_SMARTSHOT),
        )
        FeatureRegistry.FEATURE_BLOCK_SILENT_REBOOT -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEM),
            optionalScopes = listOf(FeatureRegistry.PKG_VIVO_SPS),
        )
        FeatureRegistry.FEATURE_RECENTS_STEALTH -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEM),
            optionalScopes = listOf(FeatureRegistry.PKG_VIVO_UPSLIDE),
        )
        FeatureRegistry.FEATURE_ISLAND_ALL_APPS -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEMUI),
            optionalScopes = listOf(
                FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN,
                FeatureRegistry.PKG_VIVO_MUSIC_WIDGET,
                FeatureRegistry.PKG_VIVO_SPS,
                FeatureRegistry.PKG_BBK_LAUNCHER,
            ),
        )
        FeatureRegistry.FEATURE_UNIVERSAL_BADGE -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEM),
            optionalScopes = listOf(FeatureRegistry.PKG_SYSTEMUI),
        )
        FeatureRegistry.FEATURE_SYSTEM_FONT -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEM),
            optionalScopes = listOf(FeatureRegistry.PKG_SYSTEMUI),
        )
        FeatureRegistry.FEATURE_POWER_MENU_PLUS,
        FeatureRegistry.FEATURE_ISLAND_LSPOSED_NOTIF -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEM, FeatureRegistry.PKG_SYSTEMUI),
            optionalScopes = listOf(FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN),
        )
        FeatureRegistry.FEATURE_MUSIC_COVER_FLIP -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_VIVO_MUSIC_WIDGET),
            optionalScopes = listOf(
                FeatureRegistry.PKG_VIVO_SPS,
                FeatureRegistry.PKG_SYSTEMUI,
                FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN,
            ),
        )
        FeatureRegistry.FEATURE_KEYGUARD_ELASTIC_BOUNCER -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEMUI),
        )
        FeatureRegistry.FEATURE_GAMECUBE_UNLOCK -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_VIVO_GAMECUBE),
            optionalScopes = listOf(FeatureRegistry.PKG_SYSTEM, FeatureRegistry.PKG_VIVO_GAMEWATCH),
        )
        FeatureRegistry.FEATURE_EXTINGUISH_SCREEN_OFF -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEM),
            optionalScopes = listOf(FeatureRegistry.PKG_SYSTEMUI, FeatureRegistry.PKG_VIVO_GAMECUBE),
        )
        FeatureRegistry.FEATURE_ISLAND_SYSTEM_EVENTS,
        FeatureRegistry.FEATURE_ISLAND_LOCK,
        FeatureRegistry.FEATURE_YANDEX_MAPS_ISLAND -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEMUI),
            optionalScopes = listOf(FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN),
        )
        FeatureRegistry.FEATURE_ISLAND_AOD_MUSIC -> FeatureScopeSpec(
            requiredScopes = listOf(
                FeatureRegistry.PKG_VIVO_NIGHTPEARL,
                FeatureRegistry.PKG_SYSTEMUI,
                FeatureRegistry.PKG_VIVO_AOD,
            ),
            optionalScopes = listOf(
                FeatureRegistry.PKG_VIVO_SPS,
                FeatureRegistry.PKG_VIVO_MUSIC_WIDGET,
            ),
        )
        FeatureRegistry.FEATURE_CUSTOM_FINGERPRINT_ICON -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_VIVO_FINGERPRINTUI),
            optionalScopes = listOf(FeatureRegistry.PKG_SYSTEMUI),
        )
        FeatureRegistry.FEATURE_ISLAND_GLOW -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEMUI),
            optionalScopes = listOf(FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN),
        )
        FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEMUI),
            optionalScopes = listOf(FeatureRegistry.PKG_VIVO_MUSIC_WIDGET),
        )
        FeatureRegistry.FEATURE_LAUNCHER_HIDE_HOME_PILL -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_BBK_LAUNCHER, FeatureRegistry.PKG_VIVO_UPSLIDE),
        )
        FeatureRegistry.FEATURE_LAUNCHER_ICON_SIZE,
        FeatureRegistry.FEATURE_LAUNCHER_SHAKE_PHYSICS,
        FeatureRegistry.FEATURE_LAUNCHER_PIXEL_HOME -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_BBK_LAUNCHER),
        )
        FeatureRegistry.FEATURE_RECENTS_RAM_INFO -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_BBK_LAUNCHER),
            optionalScopes = listOf(FeatureRegistry.PKG_VIVO_RECENTS),
        )
        FeatureRegistry.FEATURE_GOOGLE_FEED -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_BBK_LAUNCHER),
            optionalScopes = listOf(FeatureRegistry.PKG_GOOGLE_APP),
        )
        FeatureRegistry.FEATURE_WINDOW_STYLE_EFFECTS -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_BBK_LAUNCHER, FeatureRegistry.PKG_SYSTEMUI),
            optionalScopes = listOf(FeatureRegistry.PKG_VIVO_MOODCUBE),
        )
        FeatureRegistry.FEATURE_CENTERED_NOTIF_CLOCK,
        FeatureRegistry.FEATURE_FREESTYLE_CONTROL_CENTER,
        FeatureRegistry.FEATURE_IOS26_CONTROL_CENTER,
        FeatureRegistry.FEATURE_CC_MEDIA_ART_FILL -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEMUI),
            optionalScopes = listOf(FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN),
        )
        FeatureRegistry.FEATURE_MATERIAL_NOTIFICATIONS,
        FeatureRegistry.FEATURE_AOSP_VOLUME_BAR -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEMUI),
        )
        FeatureRegistry.FEATURE_POP_OUT_BUTTONS -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEM, FeatureRegistry.PKG_SYSTEMUI),
        )
        FeatureRegistry.FEATURE_LOW_BATTERY_UNLOCK -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEMUI),
            optionalScopes = listOf(
                FeatureRegistry.PKG_VIVO_CAMERA,
                FeatureRegistry.PKG_VIVO_DAEMON,
                FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN,
                FeatureRegistry.PKG_BBK_LAUNCHER,
            ),
        )
        FeatureRegistry.FEATURE_UPSLIDE_EARLY_BACK_FIX -> FeatureScopeSpec(
            requiredScopes = listOf(
                FeatureRegistry.PKG_SYSTEM,
                FeatureRegistry.PKG_VIVO_UPSLIDE,
                FeatureRegistry.PKG_SYSTEMUI,
            ),
        )
        FeatureRegistry.FEATURE_NO_STORAGE_RESTRICT -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEM),
            optionalScopes = listOf(
                FeatureRegistry.PKG_EXTERNAL_STORAGE,
                FeatureRegistry.PKG_DOCUMENTSUI,
                FeatureRegistry.PKG_GOOGLE_DOCUMENTSUI,
            ),
        )
        FeatureRegistry.FEATURE_REFRESH_RATE_LOCK -> FeatureScopeSpec(
            requiredScopes = listOf(FeatureRegistry.PKG_SYSTEM),
        )
        FeatureRegistry.FEATURE_LOCKSCREEN_CLOCK_TEMPLATES -> FeatureScopeSpec(
            requiredScopes = listOf(
                FeatureRegistry.PKG_SYSTEMUI,
                FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN,
                FeatureRegistry.PKG_BBK_THEME,
            ),
        )
        HookPreferences.KEY_EXTRA_KSU_HIDE_JAILBREAK -> FeatureScopeSpec(
            requiredScopes = emptyList(),
            optionalScopes = KSU_MANAGER_PACKAGES,
        )
        else -> FeatureScopeSpec(requiredScopes = listOf(primaryPackage))
    }

    fun logTagsFor(featureId: String): List<String> = when (featureId) {
        FeatureRegistry.FEATURE_SMARTSHOT_KEEP_SHOW_TOUCHES -> listOf("OriginHooks/SmartShot")
        FeatureRegistry.FEATURE_BLOCK_VIVO_OTA -> listOf("OriginHooks/BlockOta")
        FeatureRegistry.FEATURE_CLEAN_PACKAGE_INSTALLER -> listOf("OriginHooks/CleanPkgInst")
        FeatureRegistry.FEATURE_SYSTEM_FONT -> listOf("OriginHooks/SystemFont")
        FeatureRegistry.FEATURE_CRT_SCREEN_OFF -> listOf("OriginHooks/CrtScreenOff")
        FeatureRegistry.FEATURE_LAUNCHER_GENIE_ANIM -> listOf("OriginHooks/LauncherGenie")
        FeatureRegistry.FEATURE_LAUNCHER_ICON_SIZE -> listOf("OriginHooks/LauncherIconSize")
        FeatureRegistry.FEATURE_LAUNCHER_HIDE_HOME_PILL -> listOf("OriginHooks/HomePill")
        FeatureRegistry.FEATURE_LAUNCHER_SHAKE_PHYSICS -> listOf("OriginHooks/ShakePhysics")
        FeatureRegistry.FEATURE_LAUNCHER_PIXEL_HOME -> listOf("OriginHooks/PixelHome")
        FeatureRegistry.FEATURE_GOOGLE_FEED -> listOf("OriginHooks/GoogleFeed")
        FeatureRegistry.FEATURE_CENTERED_NOTIF_CLOCK -> listOf("OriginHooks/CenteredNotifClock")
        FeatureRegistry.FEATURE_MATERIAL_NOTIFICATIONS -> listOf("OriginHooks/MaterialNotif")
        FeatureRegistry.FEATURE_AOSP_VOLUME_BAR -> listOf("OriginHooks/VolumeStyle")
        FeatureRegistry.FEATURE_POP_OUT_BUTTONS -> listOf("OriginHooks/PopOutButtons")
        FeatureRegistry.FEATURE_FREESTYLE_CONTROL_CENTER,
        FeatureRegistry.FEATURE_IOS26_CONTROL_CENTER -> listOf("OriginHooks/FreestyleCC")
        FeatureRegistry.FEATURE_CC_MEDIA_ART_FILL -> listOf("OriginHooks/CcMediaFill")
        FeatureRegistry.FEATURE_CORE_PATCH -> listOf("OriginHooks/CorePatch")
        FeatureRegistry.FEATURE_INSTALLER_LOCKER -> listOf("OriginHooks/InstallerLocker")
        FeatureRegistry.FEATURE_ROG_REALTIME_HUD -> listOf("OriginHooks/RogHud")
        FeatureRegistry.FEATURE_GAMECUBE_UNLOCK -> listOf(
            "OriginHooks/GameCubeUnlock",
            "OriginHooks/GpuPanel",
            "OriginHooks/MonsterPlus",
            "OriginHooks/VaaMemc",
            "OriginHooks/TouchRate",
            "OriginHooks/GameWatchMemc",
            "OriginHooks/SystemGameUnlock",
            "OriginHooks/FiCustom",
            "OriginHooks/SrCustom",
        )
        FeatureRegistry.FEATURE_GAMECUBE_PANEL_TEMPS -> listOf("OriginHooks/GameCubeTemps")
        FeatureRegistry.FEATURE_GAMECUBE_PERF_STATS -> listOf("OriginHooks/GameCubePerfStats")
        FeatureRegistry.FEATURE_POWER_MENU_PLUS -> listOf("OriginHooks/PowerMenu", "OriginHooks/AospPowerMenu")
        FeatureRegistry.FEATURE_ISLAND_LSPOSED_NOTIF -> listOf("OriginHooks/LsposedIsland")
        FeatureRegistry.FEATURE_NOTIF_GAP_FIX -> listOf("OriginHooks/NotifGapFix")
        FeatureRegistry.FEATURE_MUSIC_COVER_FLIP -> listOf("OriginHooks/MusicCoverFlip")
        FeatureRegistry.FEATURE_KEYGUARD_ELASTIC_BOUNCER -> listOf("OriginHooks/KeyguardElastic")
        FeatureRegistry.FEATURE_SETTINGS_HOME_ENTRY -> listOf("OriginHooks/SettingsEntry")
        FeatureRegistry.FEATURE_DUAL_SIM_SIGNAL_STACK -> listOf("OriginHooks/SignalStack")
        FeatureRegistry.FEATURE_EXTINGUISH_SCREEN_OFF -> listOf("OriginHooks/Extinguish", "OriginHooks/ExtinguishUi", "OriginHooks/ExtinguishGC")
        FeatureRegistry.FEATURE_ISLAND_SYSTEM_EVENTS -> listOf("OriginHooks/IslandSysEvents")
        FeatureRegistry.FEATURE_ISLAND_LOCK -> listOf("OriginHooks/LockIsland")
        FeatureRegistry.FEATURE_YANDEX_MAPS_ISLAND -> listOf("OriginHooks/IslandAllApps")
        FeatureRegistry.FEATURE_ISLAND_AOD_MUSIC -> listOf("OriginHooks/AodMusic", "OriginHooks/NightPearlAod")
        FeatureRegistry.FEATURE_CUSTOM_FINGERPRINT_ICON -> listOf("OriginHooks/FpIcon")
        FeatureRegistry.FEATURE_ISLAND_GLOW -> listOf("OriginHooks/IslandGlow")
        FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP -> listOf("OriginHooks/LyricStrip", "OriginHooks/PlayerLyrics")
        HookPreferences.KEY_EXTRA_KSU_HIDE_JAILBREAK -> listOf("OriginHooks/KsuHideJailbreak")
        FeatureRegistry.FEATURE_ISLAND_ALL_APPS -> listOf("OriginHooks/IslandAllApps", "OriginHooks/MusicIsland", "OriginHooks/IslandSpring", "OriginHooks/IslandLauncher")
        FeatureRegistry.FEATURE_CIRCLE_TO_SEARCH -> listOf("OriginHooks/CtsFramework", "OriginHooks/CtsSystemUiHome", "OriginHooks/CtsVivoGesture", "OriginHooks/CtsGoogle")
        FeatureRegistry.FEATURE_FCM_FIX -> listOf("OriginHooks/FcmSystem", "OriginHooks/FcmGms")
        FeatureRegistry.FEATURE_LOW_BATTERY_UNLOCK -> listOf("OriginHooks/LowBattery")
        FeatureRegistry.FEATURE_VIDEO_DISPLAY_ENHANCE -> listOf("OriginHooks/VideoDisplayEnhance")
        FeatureRegistry.FEATURE_UPSLIDE_EARLY_BACK_FIX -> listOf(
            "OriginHooks/UpslideEarlyBack",
            "OriginHooks/UpslideEarlyBackSysUi",
            "OriginHooks/UpslideEarlyBackSysServer",
        )
        FeatureRegistry.FEATURE_NO_STORAGE_RESTRICT -> listOf("OriginHooks/NoStorageRestrict")
        FeatureRegistry.FEATURE_REFRESH_RATE_LOCK -> listOf("OriginHooks/RefreshRateLock")
        FeatureRegistry.FEATURE_LOCKSCREEN_CLOCK_TEMPLATES -> listOf("OriginHooks/ClockTemplates")
        else -> emptyList()
    }

    fun isScopeGranted(scope: String, grantedScopes: Set<String>): Boolean {
        return if (scope == FeatureRegistry.PKG_SYSTEM || scope == "android") {
            grantedScopes.contains("system") || grantedScopes.contains("android")
        } else {
            grantedScopes.contains(scope)
        }
    }

    fun matchesSnapshot(scope: String, snap: ProcessDiagSnapshot): Boolean {
        return when {
            scope == FeatureRegistry.PKG_SYSTEM || scope == "android" ->
                snap.isSystemServer || snap.packageName == "android" || snap.processName == "system_server"
            scope == FeatureRegistry.PKG_VIVO_GAMECUBE ->
                (snap.packageName == scope || snap.processName == scope || snap.processName.startsWith("$scope:")) &&
                    !snap.processName.endsWith(":daemon")
            scope == FeatureRegistry.PKG_VIVO_FINGERPRINTUI ->
                snap.packageName == scope ||
                    snap.processName == scope ||
                    snap.processName == FeatureRegistry.PROC_VIVO_BIOMETRICS ||
                    snap.processName.startsWith("$scope:")
            else ->
                snap.packageName == scope || snap.processName == scope || snap.processName.startsWith("$scope:")
        }
    }
}
