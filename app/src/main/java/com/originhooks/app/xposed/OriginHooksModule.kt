package com.originhooks.app.xposed

import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.xposed.handlers.AutoBypassChargeHook
import com.originhooks.app.xposed.handlers.AutoEnableShowTouchesBootHook
import com.originhooks.app.xposed.handlers.BlockDomesticPromptsHook
import com.originhooks.app.xposed.handlers.BlockSilentRebootHook
import com.originhooks.app.xposed.handlers.BlockVivoOtaHook
import com.originhooks.app.xposed.handlers.ChatBubblesSystemHook
import com.originhooks.app.xposed.handlers.ChatBubblesSystemUiHook
import com.originhooks.app.xposed.handlers.ClipboardOverlayHook
import com.originhooks.app.xposed.handlers.CompactCallHeadsUpHook
import com.originhooks.app.xposed.handlers.CtsFrameworkHook
import com.originhooks.app.xposed.handlers.CtsGoogleAppHook
import com.originhooks.app.xposed.handlers.CtsSystemUiHomeHook
import com.originhooks.app.xposed.handlers.CtsVivoGestureHook
import com.originhooks.app.xposed.handlers.CustomStatusBarHook
import com.originhooks.app.xposed.handlers.DisableBgNetRestrictHook
import com.originhooks.app.xposed.handlers.DisableFlagSecureHook
import com.originhooks.app.xposed.handlers.FcmFixGmsHook
import com.originhooks.app.xposed.handlers.FcmFixSystemHook
import com.originhooks.app.xposed.handlers.ForceFreeformAllAppsHook
import com.originhooks.app.xposed.handlers.ForceStopBridgeHook
import com.originhooks.app.xposed.handlers.HideDevModeHoodSystemUiHook
import com.originhooks.app.xposed.handlers.HideDevModeNotifSystemHook
import com.originhooks.app.xposed.handlers.IslandAllAppsHook
import com.originhooks.app.xposed.handlers.FlashNotificationHook
import com.originhooks.app.xposed.handlers.RogRealtimeHudHook
import com.originhooks.app.xposed.handlers.IslandSpringAnimHook
import com.originhooks.app.xposed.handlers.KeepLockscreenNotifHook
import com.originhooks.app.xposed.handlers.MusicIslandHook
import com.originhooks.app.xposed.handlers.SysNotifUnlockUiHook
import com.originhooks.app.xposed.handlers.MultiAudioFocusHook
import com.originhooks.app.xposed.handlers.MultiFreeformHook
import com.originhooks.app.xposed.handlers.PerAppHeadsUpBlockHook
import com.originhooks.app.xposed.handlers.RecentsStealthKeepAliveHook
import com.originhooks.app.xposed.handlers.SmartShotShowTouchesHook
import com.originhooks.app.xposed.handlers.StrongAuthTimeoutHook
import com.originhooks.app.xposed.handlers.SystemUiAiToHistoryHook
import com.originhooks.app.xposed.handlers.SystemUiWifiFlowHook
import com.originhooks.app.xposed.handlers.TouchDotSystemHook
import com.originhooks.app.xposed.handlers.UniversalBadgeHook
import com.originhooks.app.xposed.handlers.UniversalBadgeSystemUiHook
import com.originhooks.app.xposed.handlers.UnlockCnGmsHook
import com.originhooks.app.xposed.handlers.UnlockThirdPartyLauncherHook
import com.originhooks.app.xposed.handlers.KeepAccessibilityHook
import com.originhooks.app.xposed.handlers.DisableHdrBoostHook
import com.originhooks.app.xposed.handlers.RandomPinPadHook
import com.originhooks.app.xposed.handlers.VivoPrivacyControlHook
import com.originhooks.app.xposed.workbench.WorkbenchDesktopEntry
import com.originhooks.app.xposed.workbench.WorkbenchGates
import com.originhooks.app.xposed.workbench.WorkbenchLauncherEntryHook
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface

/**
 * Modern libxposed API 102 (minApiVersion=101) entry point for OriginHooks with Hot Reload support.
 */
class OriginHooksModule : XposedModule() {

    @Volatile
    private var remotePrefs: SharedPreferences? = null
    @Volatile
    private var isSystemServerProcess: Boolean = false
    @Volatile
    private var currentProcessName: String = ""
    @Volatile
    private var systemClassLoader: ClassLoader? = null
    @Volatile
    private var loadedPackageName: String? = null
    @Volatile
    private var loadedPackageClassLoader: ClassLoader? = null
    @Volatile
    private var loadedAppInfo: ApplicationInfo? = null

    private var touchDotHook: TouchDotSystemHook? = null
    private var bgNetRestrictHook: DisableBgNetRestrictHook? = null
    private var forceStopHook: ForceStopBridgeHook? = null
    private var hideDevNotifHook: HideDevModeNotifSystemHook? = null
    private var ctsFrameworkHook: CtsFrameworkHook? = null
    private var fcmFixSystemHook: FcmFixSystemHook? = null
    private var launcherUnlockHook: UnlockThirdPartyLauncherHook? = null
    private var domesticPromptsHook: BlockDomesticPromptsHook? = null
    private var aiToHistoryHook: SystemUiAiToHistoryHook? = null
    private var wifiFlowHook: SystemUiWifiFlowHook? = null
    private var clipboardOverlayHook: ClipboardOverlayHook? = null
    private var compactCallBannerHook: CompactCallHeadsUpHook? = null
    private var disableFlagSecureHook: DisableFlagSecureHook? = null
    private var blockSilentRebootHook: BlockSilentRebootHook? = null
    private var ctsVivoGestureHook: CtsVivoGestureHook? = null
    private var multiFreeformHook: MultiFreeformHook? = null
    private var vivoPrivacyControlHook: VivoPrivacyControlHook? = null
    private var perAppHeadsUpBlockHook: PerAppHeadsUpBlockHook? = null
    private var sysNotifUnlockUiHook: SysNotifUnlockUiHook? = null
    private var strongAuthTimeoutHook: StrongAuthTimeoutHook? = null
    private var forceFreeformAllAppsHook: ForceFreeformAllAppsHook? = null
    private var recentsStealthHook: RecentsStealthKeepAliveHook? = null
    private var islandAllAppsHook: IslandAllAppsHook? = null
    private var islandSpringAnimHook: IslandSpringAnimHook? = null
    private var musicIslandHook: MusicIslandHook? = null
    private var universalBadgeHook: UniversalBadgeHook? = null
    private var universalBadgeSysUiHook: UniversalBadgeSystemUiHook? = null
    private var chatBubblesSystemHook: ChatBubblesSystemHook? = null
    private var chatBubblesSystemUiHook: ChatBubblesSystemUiHook? = null
    private var multiAudioFocusHook: MultiAudioFocusHook? = null
    private var keepLockscreenNotifHook: KeepLockscreenNotifHook? = null
    private var customStatusBarHook: CustomStatusBarHook? = null
    private var flashNotifHook: FlashNotificationHook? = null
    private var autoBypassChargeHook: AutoBypassChargeHook? = null
    private var rogHudHook: RogRealtimeHudHook? = null
    private var keepAccessibilityHook: KeepAccessibilityHook? = null
    private var disableHdrBoostHook: DisableHdrBoostHook? = null
    private var randomPinPadHook: RandomPinPadHook? = null

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        touchDotHook?.onRemotePrefsChanged(key)
        bgNetRestrictHook?.onRemotePrefsChanged(key)
        forceStopHook?.onRemotePrefsChanged(key)
        hideDevNotifHook?.onRemotePrefsChanged(key)
        ctsFrameworkHook?.onRemotePrefsChanged(key)
        ctsVivoGestureHook?.onRemotePrefsChanged(key)
        fcmFixSystemHook?.onRemotePrefsChanged(key)
        launcherUnlockHook?.onRemotePrefsChanged(key)
        domesticPromptsHook?.onRemotePrefsChanged(key)
        wifiFlowHook?.onRemotePrefsChanged(key)
        clipboardOverlayHook?.onRemotePrefsChanged(key)
        compactCallBannerHook?.onRemotePrefsChanged(key)
        disableFlagSecureHook?.onRemotePrefsChanged(key)
        blockSilentRebootHook?.onRemotePrefsChanged(key)
        multiFreeformHook?.onRemotePrefsChanged(key)
        vivoPrivacyControlHook?.onRemotePrefsChanged(key)
        perAppHeadsUpBlockHook?.onRemotePrefsChanged(key)
        strongAuthTimeoutHook?.onRemotePrefsChanged(key)
        forceFreeformAllAppsHook?.onRemotePrefsChanged(key)
        recentsStealthHook?.onRemotePrefsChanged(key)
        islandAllAppsHook?.onRemotePrefsChanged(key)
        islandSpringAnimHook?.onRemotePrefsChanged(key)
        musicIslandHook?.onRemotePrefsChanged(key)
        universalBadgeHook?.onRemotePrefsChanged(key)
        universalBadgeSysUiHook?.onRemotePrefsChanged(key)
        chatBubblesSystemHook?.onRemotePrefsChanged(key)
        chatBubblesSystemUiHook?.onRemotePrefsChanged(key)
        multiAudioFocusHook?.onRemotePrefsChanged(key)
        keepLockscreenNotifHook?.onRemotePrefsChanged(key)
        customStatusBarHook?.onRemotePrefsChanged(key)
        flashNotifHook?.onRemotePrefsChanged(key)
        autoBypassChargeHook?.onRemotePrefsChanged(key)
        rogHudHook?.onRemotePrefsChanged(key)
        keepAccessibilityHook?.onRemotePrefsChanged(key)
        disableHdrBoostHook?.onRemotePrefsChanged(key)
        randomPinPadHook?.onRemotePrefsChanged(key)
    }

    private fun ensureRemotePrefs(): SharedPreferences? {
        val cached = remotePrefs
        if (cached != null) return cached
        return runCatching {
            getRemotePreferences(HookPreferences.REMOTE_PREFS_NAME).also {
                remotePrefs = it
            }
        }.getOrNull()
    }

    private fun attachRemotePrefs(registerSystemListener: Boolean) {
        runCatching {
            val prefs = getRemotePreferences(HookPreferences.REMOTE_PREFS_NAME)
            remotePrefs = prefs
            if (registerSystemListener) {
                prefs.registerOnSharedPreferenceChangeListener(prefListener)
            }
        }.onFailure { err ->
            log(Log.ERROR, TAG, "Failed to attach RemotePreferences", err)
        }
    }

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        super.onModuleLoaded(param)
        isSystemServerProcess = param.isSystemServer
        currentProcessName = param.processName
        log(
            Log.INFO,
            TAG,
            "Loaded in process=${param.processName} isSystemServer=${param.isSystemServer} framework=$frameworkName API=$apiVersion",
        )
        val shouldListenPrefs = param.isSystemServer ||
            param.processName == FeatureRegistry.PKG_SYSTEMUI ||
            param.processName.startsWith(FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN) ||
            param.processName == FeatureRegistry.PKG_VIVO_MUSIC_WIDGET ||
            param.processName == FeatureRegistry.PKG_VIVO_SMARTSHOT ||
            param.processName == FeatureRegistry.PKG_VIVO_UPSLIDE ||
            param.processName.startsWith(FeatureRegistry.PKG_VIVO_SPS) ||
            param.processName.startsWith(FeatureRegistry.PKG_VIVO_GAMECUBE)
        attachRemotePrefs(registerSystemListener = shouldListenPrefs)
        if (WorkbenchGates.isWorkbenchProcess(param.isSystemServer, param.processName)) {
            val cl = OriginHooksModule::class.java.classLoader ?: ClassLoader.getSystemClassLoader()
            WorkbenchGates.installCore(this, cl) { ensureRemotePrefs() }
        }
    }

    override fun onSystemServerStarting(param: XposedModuleInterface.SystemServerStartingParam) {
        super.onSystemServerStarting(param)
        isSystemServerProcess = true
        systemClassLoader = param.classLoader
        installSystemServerHooks(param.classLoader, savedState = null)
    }

    override fun onPackageLoaded(param: XposedModuleInterface.PackageLoadedParam) {
        super.onPackageLoaded(param)
        if (!param.isFirstPackage) {
            aiToHistoryHook?.tryHookPluginClassLoader(param.defaultClassLoader)
            sysNotifUnlockUiHook?.installSystemUiPlugin(param.defaultClassLoader)
            islandAllAppsHook?.installPlugin(param.defaultClassLoader)
            islandSpringAnimHook?.install(param.defaultClassLoader)
            return
        }
        loadedPackageName = param.packageName
        loadedPackageClassLoader = param.defaultClassLoader
        loadedAppInfo = param.applicationInfo
        installPackageHooks(
            packageName = param.packageName,
            classLoader = param.defaultClassLoader,
            appInfo = param.applicationInfo,
            processName = currentProcessName.ifEmpty { param.packageName },
            savedState = null,
        )
    }

    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        log(Log.INFO, TAG, "Preparing hot reload (isSystemServer=$isSystemServerProcess pkg=$loadedPackageName)")
        runCatching {
            remotePrefs?.unregisterOnSharedPreferenceChangeListener(prefListener)
        }
        touchDotHook?.cleanupForHotReload()
        ctsFrameworkHook?.cleanupForHotReload()
        customStatusBarHook?.cleanupForHotReload()
        randomPinPadHook?.cleanupForHotReload()

        val saved = HashMap<String, Any>()
        saved["is_system_server"] = isSystemServerProcess
        saved["proc_name"] = currentProcessName
        systemClassLoader?.let { saved["sys_cl"] = it }
        loadedPackageName?.let { saved["pkg_name"] = it }
        loadedPackageClassLoader?.let { saved["pkg_cl"] = it }
        loadedAppInfo?.let { saved["app_info"] = it }
        touchDotHook?.exportState(saved)
        bgNetRestrictHook?.exportState(saved)
        forceStopHook?.exportState(saved)
        hideDevNotifHook?.exportState(saved)
        fcmFixSystemHook?.exportState(saved)
        launcherUnlockHook?.exportState(saved)
        aiToHistoryHook?.exportState(saved)
        wifiFlowHook?.exportState(saved)
        clipboardOverlayHook?.exportState(saved)
        flashNotifHook?.exportState(saved)
        autoBypassChargeHook?.exportState(saved)
        customStatusBarHook?.exportState(saved)
        param.setSavedInstanceState(saved)
        return true
    }

    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        param.oldHookHandles.forEach { handle ->
            runCatching { handle.unhook() }
        }
        val saved = param.savedInstanceState as? Map<*, *>
        val wasSystem = saved?.get("is_system_server") as? Boolean ?: false
        val procName = saved?.get("proc_name") as? String ?: ""
        val sysCl = saved?.get("sys_cl") as? ClassLoader
        val pkgName = saved?.get("pkg_name") as? String
        val pkgCl = saved?.get("pkg_cl") as? ClassLoader
        val appInfo = saved?.get("app_info") as? ApplicationInfo

        isSystemServerProcess = wasSystem
        currentProcessName = procName
        systemClassLoader = sysCl
        loadedPackageName = pkgName
        loadedPackageClassLoader = pkgCl
        loadedAppInfo = appInfo

        val shouldListenPrefs = wasSystem ||
            pkgName == FeatureRegistry.PKG_SYSTEMUI ||
            pkgName == FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN ||
            pkgName == FeatureRegistry.PKG_VIVO_MUSIC_WIDGET ||
            pkgName == FeatureRegistry.PKG_VIVO_SMARTSHOT ||
            pkgName == FeatureRegistry.PKG_VIVO_UPSLIDE ||
            pkgName == FeatureRegistry.PKG_VIVO_SPS ||
            pkgName?.startsWith(FeatureRegistry.PKG_VIVO_GAMECUBE) == true
        attachRemotePrefs(registerSystemListener = shouldListenPrefs)

        if (wasSystem && sysCl != null) {
            installSystemServerHooks(sysCl, saved)
        } else if (pkgName != null) {
            installPackageHooks(pkgName, pkgCl, appInfo, procName.ifEmpty { pkgName }, saved)
        }
        log(Log.INFO, TAG, "Hot reload completed (isSystemServer=$wasSystem pkg=$pkgName API=$apiVersion)")
    }

    private fun installSystemServerHooks(classLoader: ClassLoader, savedState: Map<*, *>?) {
        val hook = TouchDotSystemHook(this) { ensureRemotePrefs() }
        touchDotHook = hook
        hook.install(classLoader)
        if (savedState != null) hook.restoreState(savedState)

        AutoEnableShowTouchesBootHook(this) { ensureRemotePrefs() }.install(classLoader)

        val bgNetHook = DisableBgNetRestrictHook(this) { ensureRemotePrefs() }
        bgNetRestrictHook = bgNetHook
        bgNetHook.install(classLoader)
        if (savedState != null) bgNetHook.restoreState(savedState)

        UnlockCnGmsHook(this) { ensureRemotePrefs() }.install(classLoader)

        val fsHook = ForceStopBridgeHook(this) { ensureRemotePrefs() }
        forceStopHook = fsHook
        fsHook.install(classLoader)
        if (savedState != null) fsHook.restoreState(savedState)

        val devNotifHook = HideDevModeNotifSystemHook(this) { ensureRemotePrefs() }
        hideDevNotifHook = devNotifHook
        devNotifHook.install(classLoader)
        if (savedState != null) devNotifHook.restoreState(savedState)

        val ctsHook = CtsFrameworkHook(this) { ensureRemotePrefs() }
        ctsFrameworkHook = ctsHook
        ctsHook.install(classLoader)

        val fcmHook = FcmFixSystemHook(this) { ensureRemotePrefs() }
        fcmFixSystemHook = fcmHook
        fcmHook.install(classLoader)
        if (savedState != null) fcmHook.restoreState(savedState)

        val launcherHook = UnlockThirdPartyLauncherHook(this) { ensureRemotePrefs() }
        launcherUnlockHook = launcherHook
        launcherHook.install(classLoader)
        if (savedState != null) launcherHook.restoreState(savedState)

        val domHook = BlockDomesticPromptsHook(this) { ensureRemotePrefs() }
        domesticPromptsHook = domHook
        domHook.install(classLoader)

        val flagSecureHook = DisableFlagSecureHook(this) { ensureRemotePrefs() }
        disableFlagSecureHook = flagSecureHook
        flagSecureHook.installSystemServer(classLoader)

        val silentRebootHook = BlockSilentRebootHook(this) { ensureRemotePrefs() }
        blockSilentRebootHook = silentRebootHook
        silentRebootHook.installSystemServer(classLoader)

        val ffHook = MultiFreeformHook(this) { ensureRemotePrefs() }
        multiFreeformHook = ffHook
        ffHook.install(classLoader)

        val privacyHook = VivoPrivacyControlHook(this) { ensureRemotePrefs() }
        vivoPrivacyControlHook = privacyHook
        privacyHook.install(classLoader)

        val saHook = StrongAuthTimeoutHook(this) { ensureRemotePrefs() }
        strongAuthTimeoutHook = saHook
        saHook.install(classLoader)

        val ffAllHook = ForceFreeformAllAppsHook(this) { ensureRemotePrefs() }
        forceFreeformAllAppsHook = ffAllHook
        ffAllHook.install(classLoader)

        val rsHook = RecentsStealthKeepAliveHook(this) { ensureRemotePrefs() }
        recentsStealthHook = rsHook
        rsHook.install(classLoader)

        val badgeHook = UniversalBadgeHook(this) { ensureRemotePrefs() }
        universalBadgeHook = badgeHook
        badgeHook.install(classLoader)

        val bubblesHook = ChatBubblesSystemHook(this) { ensureRemotePrefs() }
        chatBubblesSystemHook = bubblesHook
        bubblesHook.install(classLoader)

        val audioHook = MultiAudioFocusHook(this) { ensureRemotePrefs() }
        multiAudioFocusHook = audioHook
        audioHook.install(classLoader)

        val flashHook = FlashNotificationHook(this) { ensureRemotePrefs() }
        flashNotifHook = flashHook
        flashHook.install(classLoader)
        if (savedState != null) flashHook.restoreState(savedState)

        val bypassHook = AutoBypassChargeHook(this) { ensureRemotePrefs() }
        autoBypassChargeHook = bypassHook
        bypassHook.install(classLoader)
        if (savedState != null) bypassHook.restoreState(savedState)

        val keepA11yHook = KeepAccessibilityHook(this) { ensureRemotePrefs() }
        keepAccessibilityHook = keepA11yHook
        keepA11yHook.install(classLoader)

        val hdrBoostHook = DisableHdrBoostHook(this) { ensureRemotePrefs() }
        disableHdrBoostHook = hdrBoostHook
        hdrBoostHook.install(classLoader)

        WorkbenchGates.installSystemServer(this, classLoader) { ensureRemotePrefs() }
    }

    private fun installPackageHooks(
        packageName: String,
        classLoader: ClassLoader?,
        appInfo: ApplicationInfo?,
        processName: String,
        savedState: Map<*, *>?,
    ) {
        when (packageName) {
            FeatureRegistry.PKG_VIVO_SMARTSHOT -> {
                SmartShotShowTouchesHook(this) { ensureRemotePrefs() }.install()
                classLoader?.let { cl ->
                    val fsHook = DisableFlagSecureHook(this) { ensureRemotePrefs() }
                    disableFlagSecureHook = fsHook
                    fsHook.installCaptureHelper(cl)
                }
            }
            FeatureRegistry.PKG_BBK_UPDATER,
            FeatureRegistry.PKG_VIVO_DAEMON -> {
                BlockVivoOtaHook(this, packageName) { ensureRemotePrefs() }.install()
            }
            FeatureRegistry.PKG_SYSTEMUI -> {
                val cl = classLoader ?: return
                val aiHook = SystemUiAiToHistoryHook(this) { ensureRemotePrefs() }
                aiToHistoryHook = aiHook
                aiHook.install(cl)
                if (savedState != null) aiHook.restoreState(savedState)

                val flowHook = SystemUiWifiFlowHook(this) { ensureRemotePrefs() }
                wifiFlowHook = flowHook
                flowHook.install(cl)
                if (savedState != null) flowHook.restoreState(savedState)

                HideDevModeHoodSystemUiHook(this) { ensureRemotePrefs() }.install(cl)
                CtsSystemUiHomeHook(this) { ensureRemotePrefs() }.install(cl)

                val clipHook = ClipboardOverlayHook(this) { ensureRemotePrefs() }
                clipboardOverlayHook = clipHook
                clipHook.install(cl)
                if (savedState != null) clipHook.restoreState(savedState)

                val callHook = CompactCallHeadsUpHook(this) { ensureRemotePrefs() }
                compactCallBannerHook = callHook
                callHook.install(cl)

                val fsHook = DisableFlagSecureHook(this) { ensureRemotePrefs() }
                disableFlagSecureHook = fsHook
                fsHook.installCaptureHelper(cl)

                val unlockUiHook = SysNotifUnlockUiHook(this) { ensureRemotePrefs() }
                sysNotifUnlockUiHook = unlockUiHook
                unlockUiHook.installSystemUiPlugin(cl)

                val islHook = IslandAllAppsHook(this) { ensureRemotePrefs() }
                islandAllAppsHook = islHook
                islHook.onPluginClassLoaderDiscovered = { pluginCl ->
                    aiToHistoryHook?.tryHookPluginClassLoader(pluginCl)
                    sysNotifUnlockUiHook?.installSystemUiPlugin(pluginCl)
                    islandSpringAnimHook?.install(pluginCl)
                }
                islHook.installPlugin(cl)

                val springHook = IslandSpringAnimHook(this) { ensureRemotePrefs() }
                islandSpringAnimHook = springHook
                springHook.install(cl)

                listenForSystemUiPluginClassLoader()

                val badgeSysUi = UniversalBadgeSystemUiHook(this) { ensureRemotePrefs() }
                universalBadgeSysUiHook = badgeSysUi
                badgeSysUi.install(cl)

                val headsUpHook = PerAppHeadsUpBlockHook(this) { ensureRemotePrefs() }
                perAppHeadsUpBlockHook = headsUpHook
                headsUpHook.install(cl)

                val bubblesUiHook = ChatBubblesSystemUiHook(this) { ensureRemotePrefs() }
                chatBubblesSystemUiHook = bubblesUiHook
                bubblesUiHook.install(cl)

                val lockNotifHook = KeepLockscreenNotifHook(this) { ensureRemotePrefs() }
                keepLockscreenNotifHook = lockNotifHook
                lockNotifHook.install(cl)

                val sbHook = CustomStatusBarHook(this) { ensureRemotePrefs() }
                customStatusBarHook = sbHook
                sbHook.install(cl)
                if (savedState != null) sbHook.restoreState(savedState)

                val pinHook = RandomPinPadHook(this) { ensureRemotePrefs() }
                randomPinPadHook = pinHook
                pinHook.install(cl)

                WorkbenchGates.installCore(this, cl) { ensureRemotePrefs() }
                WorkbenchGates.installUi(this, cl) { ensureRemotePrefs() }
                WorkbenchDesktopEntry.install(this, cl) { ensureRemotePrefs() }
            }
            FeatureRegistry.PKG_VIVO_UPSLIDE -> {
                val cl = classLoader ?: return
                val gestureHook = CtsVivoGestureHook(this) { ensureRemotePrefs() }
                ctsVivoGestureHook = gestureHook
                gestureHook.install(cl)

                val rsHook = RecentsStealthKeepAliveHook(this) { ensureRemotePrefs() }
                recentsStealthHook = rsHook
                rsHook.installUpSlide(cl)

                WorkbenchGates.installCore(this, cl) { ensureRemotePrefs() }
            }
            FeatureRegistry.PKG_BBK_LAUNCHER,
            FeatureRegistry.PKG_AOSP_LAUNCHER -> {
                val cl = classLoader ?: return
                WorkbenchGates.installCore(this, cl) { ensureRemotePrefs() }
                if (WorkbenchGates.isUiProcess(processName)) {
                    WorkbenchGates.installUi(this, cl) { ensureRemotePrefs() }
                    WorkbenchLauncherEntryHook.install(this, cl) { ensureRemotePrefs() }
                }
            }
            FeatureRegistry.PKG_VIVO_RECENTS -> {
                val cl = classLoader ?: return
                WorkbenchGates.installCore(this, cl) { ensureRemotePrefs() }
                if (WorkbenchGates.isUiProcess(processName)) {
                    WorkbenchGates.installUi(this, cl) { ensureRemotePrefs() }
                }
            }
            FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN -> {
                val cl = classLoader ?: return
                val unlockUiHook = SysNotifUnlockUiHook(this) { ensureRemotePrefs() }
                sysNotifUnlockUiHook = unlockUiHook
                unlockUiHook.installSystemUiPlugin(cl)

                val islHook = IslandAllAppsHook(this) { ensureRemotePrefs() }
                islandAllAppsHook = islHook
                islHook.installPlugin(cl)

                val springHook = IslandSpringAnimHook(this) { ensureRemotePrefs() }
                islandSpringAnimHook = springHook
                springHook.install(cl)

                WorkbenchGates.installCore(this, cl) { ensureRemotePrefs() }
            }
            FeatureRegistry.PKG_VIVO_MUSIC_WIDGET -> {
                val cl = classLoader ?: return
                val mHook = MusicIslandHook(this) { ensureRemotePrefs() }
                musicIslandHook = mHook
                mHook.install(cl, appInfo)
            }
            FeatureRegistry.PKG_SETTINGS -> {
                val cl = classLoader ?: return
                SysNotifUnlockUiHook(this) { ensureRemotePrefs() }.installSettingsApp(cl)
                WorkbenchGates.installCore(this, cl) { ensureRemotePrefs() }
                WorkbenchGates.hookSettingsDeviceType(this, cl) { ensureRemotePrefs() }
            }
            FeatureRegistry.PKG_GOOGLE_APP -> {
                val cl = classLoader ?: return
                CtsGoogleAppHook(this) { ensureRemotePrefs() }.install(cl, appInfo, processName)
            }
            FeatureRegistry.PKG_GMS -> {
                val cl = classLoader ?: return
                FcmFixGmsHook(this) { ensureRemotePrefs() }.install(cl, processName)
            }
            FeatureRegistry.PKG_VIVO_SPS -> {
                val cl = classLoader ?: return
                val silentRebootHook = BlockSilentRebootHook(this) { ensureRemotePrefs() }
                blockSilentRebootHook = silentRebootHook
                silentRebootHook.installVivoSps(cl)

                val mHook = MusicIslandHook(this) { ensureRemotePrefs() }
                musicIslandHook = mHook
                listenForMusicWidgetSpsClassLoader(mHook)
            }
            FeatureRegistry.PKG_VIVO_GAMECUBE -> {
                // Skip :daemon process (GameDaemonService) — only hook :assistantui / main UI
                if (processName.endsWith(":daemon")) return
                val cl = classLoader ?: return
                val hudHook = RogRealtimeHudHook(this) { ensureRemotePrefs() }
                rogHudHook = hudHook
                hudHook.install(cl)
            }
        }
    }

    private fun listenForSystemUiPluginClassLoader() {
        runCatching {
            val baseDexCls = Class.forName("dalvik.system.BaseDexClassLoader")
            for (ctor in baseDexCls.declaredConstructors) {
                hook(ctor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val cl = chain.thisObject as? ClassLoader
                        val firstArg = runCatching { chain.getArg(0)?.toString() }.getOrNull().orEmpty()
                        if (cl != null && firstArg.contains("SystemUIPlugin", ignoreCase = true)) {
                            aiToHistoryHook?.tryHookPluginClassLoader(cl)
                            sysNotifUnlockUiHook?.installSystemUiPlugin(cl)
                            islandAllAppsHook?.installPlugin(cl)
                            islandSpringAnimHook?.install(cl)
                        }
                        res
                    }
            }
            log(Log.INFO, TAG, "Listening for SystemUIPlugin ClassLoader (shared)")
        }.onFailure { err ->
            log(Log.WARN, TAG, "Failed to hook BaseDexClassLoader", err)
        }
    }

    private fun listenForMusicWidgetSpsClassLoader(mHook: MusicIslandHook) {
        runCatching {
            val baseDexCls = Class.forName("dalvik.system.BaseDexClassLoader")
            for (ctor in baseDexCls.declaredConstructors) {
                hook(ctor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val cl = chain.thisObject as? ClassLoader
                        val firstArg = runCatching { chain.getArg(0)?.toString() }.getOrNull().orEmpty()
                        if (cl != null && firstArg.contains("musicwidgetmix", ignoreCase = true)) {
                            val dexPath = firstArg.substringBefore(':').takeIf { it.endsWith(".apk") || it.endsWith(".jar") }
                            mHook.installSpsPlugin(cl, dexPath)
                        }
                        res
                    }
            }
            log(Log.INFO, TAG, "Listening for MusicWidgetMix ClassLoader in com.vivo.sps")
        }.onFailure { err ->
            log(Log.WARN, TAG, "Failed to hook BaseDexClassLoader in com.vivo.sps", err)
        }
    }

    companion object {
        private const val TAG = "OriginHooks"
    }
}
