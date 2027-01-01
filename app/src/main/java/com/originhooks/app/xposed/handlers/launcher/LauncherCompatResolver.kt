package com.originhooks.app.xposed.handlers.launcher

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.util.Log
import android.view.View
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindClass
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.ClassMatcher
import org.luckypray.dexkit.query.matchers.MethodMatcher

/**
 * Resolves `com.bbk.launcher2` class, method & field layouts dynamically across
 * OriginOS 5 (API 35), OriginOS 6 (`716`/`717`/`771`/future, API 36), and
 * OriginOS 7 (API 37+), using a single cached DexKit pass with static fallbacks.
 *
 * Also provides Hot-Reload-safe helpers to inspect live `Activity` instances and
 * `WindowManagerGlobal` root views, plus safe resource entry lookups.
 */
internal object LauncherCompatResolver {

    data class Names(
        val itemIcon: String,
        val appIcon: String,
        val componentIcon: String,
        val iconDrawable: String,
        val iconInfo: String,
        val iconInfoHelpers: List<String>,
        val rasterizers: List<String>,
    )

    data class IconTargets(
        val rasterizerClasses: List<String>,
        val dynamicIconClasses: List<String>,
        val resolvedViaDexKit: Boolean,
    )

    data class WorkProfileTargets(
        val loadManagerClass: String,
        val loaderTaskClass: String?,
        val loadAppItemMethod: String?,
        val readDbItemListMethod: String?,
        val workMapField: String?,
        val personalMapField: String?,
        val userIdHelperClass: String?,
        val userIdMethod: String?,
        val resolvedViaDexKit: Boolean,
    )

    private val OS5 = Names(
        itemIcon = "com.bbk.launcher2.ui.icon.ItemIcon",
        appIcon = "com.bbk.launcher2.ui.icon.AppIcon",
        componentIcon = "com.bbk.launcher2.ui.icon.ComponentIcon",
        iconDrawable = "",
        iconInfo = "",
        iconInfoHelpers = emptyList(),
        rasterizers = listOf(
            "com.bbk.launcher2.data.iconcache.IconManager",
        ),
    )

    private val OS6 = Names(
        itemIcon = "com.bbk.launcher2.launcherIcon.ui.icon.ItemIcon",
        appIcon = "com.bbk.launcher2.launcherIcon.ui.icon.AppIcon",
        componentIcon = "com.bbk.launcher2.launcherIcon.ui.icon.ComponentIcon",
        iconDrawable = "o7.i0",
        iconInfo = "h.k",
        iconInfoHelpers = listOf("z0.b", "z0.g"),
        rasterizers = listOf(
            "a9.a",
            "l6.a",
            "x8.a",
            "y8.a",
            "z8.a",
            "w8.a",
            "com.bbk.launcher2.launcherIcon.LauncherIconImpl",
            "com.bbk.launcher2.launcherIcon.data.iconcache.IconManager",
        ),
    )

    private val OS6_771 = Names(
        itemIcon = "com.bbk.launcher2.launcherIcon.ui.icon.ItemIcon",
        appIcon = "com.bbk.launcher2.launcherIcon.ui.icon.AppIcon",
        componentIcon = "com.bbk.launcher2.launcherIcon.ui.icon.ComponentIcon",
        iconDrawable = "k7.i0",
        iconInfo = "f.k",
        iconInfoHelpers = listOf("v0.b", "v0.g", "v0.e", "v0.d"),
        rasterizers = listOf(
            "a9.a",
            "l6.a",
            "x8.a",
            "y8.a",
            "z8.a",
            "w8.a",
            "com.bbk.launcher2.launcherIcon.LauncherIconImpl",
            "com.bbk.launcher2.launcherIcon.data.iconcache.IconManager",
        ),
    )

    private val OS7 = Names(
        itemIcon = "com.bbk.launcher2.icon.ItemIcon",
        appIcon = "com.bbk.launcher2.icon.AppIcon",
        componentIcon = "com.bbk.launcher2.icon.ComponentIcon",
        iconDrawable = "com.bbk.launcher2.launcherCommon.util.q0",
        iconInfo = "j.l",
        iconInfoHelpers = listOf("e1.b", "e1.g", "e1.i"),
        rasterizers = listOf(
            "h4.a",
            "y7.b",
            "v3.a",
            "com.bbk.launcher2.icon.LauncherIconImpl",
            "com.bbk.launcher2.icon.data.iconcache.IconManager",
        ),
    )

    val componentGetters: List<String> = listOf("L4", "X0", "N2", "getComponentName", "getTargetComponent")

    val iconViewClasses: Set<String> = setOf(
        // OriginOS 5
        OS5.itemIcon,
        OS5.appIcon,
        OS5.componentIcon,
        "com.bbk.launcher2.ui.icon.ShortcutIcon",
        "com.bbk.launcher2.ui.originfolder.OriginFolderIcon",
        // OriginOS 6 / 6.771
        OS6.itemIcon,
        OS6.appIcon,
        OS6.componentIcon,
        // OriginOS 7
        OS7.itemIcon,
        OS7.appIcon,
        OS7.componentIcon,
        "com.bbk.launcher2.icon.ShortcutIcon",
        "com.bbk.launcher2.folder.OriginFolderIcon",
    )

    @Volatile private var resolved: Names? = null
    @Volatile private var cachedApkPath: String? = null
    @Volatile private var dexKitAttempted: Boolean = false
    @Volatile private var cachedIconTargets: IconTargets? = null
    @Volatile private var cachedWorkProfileTargets: WorkProfileTargets? = null

    val isOriginOs7: Boolean
        get() = Build.VERSION.SDK_INT >= 37

    fun primeApkPath(apkPath: String?) {
        if (!apkPath.isNullOrBlank()) {
            cachedApkPath = apkPath
        }
    }

    fun names(classLoader: ClassLoader): Names {
        resolved?.let { return it }
        val candidates = when {
            isOriginOs7 -> listOf(OS7, OS6_771, OS6, OS5)
            Build.VERSION.SDK_INT <= 35 -> listOf(OS5, OS6, OS6_771, OS7)
            else -> listOf(OS6_771, OS6, OS7, OS5)
        }
        val exact = candidates.firstOrNull { c ->
            classExists(classLoader, c.itemIcon) &&
                (c.iconDrawable.isEmpty() || classExists(classLoader, c.iconDrawable))
        }
        val picked = exact
            ?: candidates.firstOrNull { classExists(classLoader, it.itemIcon) }
            ?: candidates.first()
        resolved = picked
        return picked
    }

    fun resolveIconTargets(classLoader: ClassLoader): IconTargets {
        ensureDexKitResolved(classLoader)
        return cachedIconTargets ?: IconTargets(
            rasterizerClasses = names(classLoader).rasterizers,
            dynamicIconClasses = DEFAULT_DYNAMIC_ICON_CLASSES,
            resolvedViaDexKit = false,
        )
    }

    fun resolveWorkProfileTargets(classLoader: ClassLoader): WorkProfileTargets {
        ensureDexKitResolved(classLoader)
        return cachedWorkProfileTargets ?: fallbackWorkProfileTargets()
    }

    fun resetCache() {
        resolved = null
        dexKitAttempted = false
        cachedIconTargets = null
        cachedWorkProfileTargets = null
    }

    private fun ensureDexKitResolved(classLoader: ClassLoader) {
        if (dexKitAttempted) return
        synchronized(this) {
            if (dexKitAttempted) return
            dexKitAttempted = true
            val libLoaded = runCatching { System.loadLibrary("dexkit") }.isSuccess
            if (!libLoaded) return
            val apkPath = cachedApkPath ?: currentApplication()?.applicationInfo?.sourceDir
            val bridge = openDexKitBridge(classLoader, apkPath) ?: return
            runCatching {
                bridge.use { b ->
                    cachedIconTargets = scanIconTargets(b, classLoader)
                    cachedWorkProfileTargets = scanWorkProfileTargets(b)
                }
            }.onFailure { err ->
                Log.w(TAG, "DexKit launcher scan failed: ${err.message}")
            }
        }
    }

    private fun openDexKitBridge(cl: ClassLoader, apkPath: String?): DexKitBridge? {
        if (!apkPath.isNullOrBlank()) {
            runCatching { return DexKitBridge.create(apkPath) }
        }
        runCatching {
            val baseDexCls = Class.forName("dalvik.system.BaseDexClassLoader")
            if (baseDexCls.isInstance(cl)) {
                return DexKitBridge.create(cl, true)
            }
        }
        return null
    }

    private fun scanWorkProfileTargets(bridge: DexKitBridge): WorkProfileTargets? {
        val mgrCls = "com.bbk.launcher2.data.loading.LauncherLoadManager"
        val loadAppItem = runCatching {
            bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .paramCount(4)
                        .usingStrings("loadAppItem, title= "),
                ),
            ).firstOrNull { m ->
                m.declaredClassName.startsWith("$mgrCls$") &&
                    m.paramTypeNames.getOrNull(1) == "java.util.concurrent.ConcurrentHashMap"
            }
        }.getOrNull() ?: return null

        val fallback = fallbackWorkProfileTargets()
        val loaderTaskCls = loadAppItem.declaredClassName
        val readDbItemList = runCatching {
            bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .declaredClass(loaderTaskCls)
                        .paramTypes("int", "boolean", "boolean", "boolean")
                        .returnType("java.util.ArrayList")
                        .usingStrings("readDbItemList_getUser"),
                ),
            ).firstOrNull() ?: bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .declaredClass(loaderTaskCls)
                        .paramTypes("int", "boolean", "boolean", "boolean")
                        .returnType("java.util.ArrayList")
                        .usingStrings("cts user does not exist, error item:"),
                ),
            ).firstOrNull()
        }.getOrNull()

        val readCtsMethod = runCatching {
            bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .declaredClass(mgrCls)
                        .usingStrings("readCtsSystemAppItem"),
                ),
            ).firstOrNull()
        }.getOrNull()
        val workMapField = runCatching { readCtsMethod?.usingFields }.getOrNull()
            ?.firstOrNull {
                it.field.declaredClassName == mgrCls &&
                    it.field.typeName == "java.util.concurrent.ConcurrentHashMap"
            }
            ?.field?.name
            ?: fallback.workMapField

        val startLoadMethod = runCatching {
            bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .usingStrings(", mSystemAppItems.size = "),
                ),
            ).firstOrNull()
        }.getOrNull()
        val personalMapField = runCatching { startLoadMethod?.usingFields }.getOrNull()
            ?.firstOrNull {
                it.field.declaredClassName == mgrCls &&
                    it.field.typeName == "java.util.concurrent.ConcurrentHashMap" &&
                    it.field.name != workMapField
            }
            ?.field?.name
            ?: runCatching { readDbItemList?.usingFields }.getOrNull()
                ?.firstOrNull {
                    it.field.declaredClassName == mgrCls &&
                        it.field.typeName == "java.util.concurrent.ConcurrentHashMap" &&
                        it.field.name != workMapField
                }
                ?.field?.name
            ?: fallback.personalMapField

        val userIdMethodData = runCatching {
            bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .paramCount(1)
                        .paramTypes("android.os.UserHandle")
                        .returnType("int")
                        .usingStrings("UserHandlerReflection", "getIdentifier"),
                ),
            ).firstOrNull()
        }.getOrNull()

        return WorkProfileTargets(
            loadManagerClass = mgrCls,
            loaderTaskClass = loaderTaskCls,
            loadAppItemMethod = loadAppItem.name,
            readDbItemListMethod = readDbItemList?.name ?: fallback.readDbItemListMethod,
            workMapField = workMapField,
            personalMapField = personalMapField,
            userIdHelperClass = userIdMethodData?.declaredClassName ?: fallback.userIdHelperClass,
            userIdMethod = userIdMethodData?.name ?: fallback.userIdMethod,
            resolvedViaDexKit = true,
        )
    }

    private fun fallbackWorkProfileTargets(): WorkProfileTargets = WorkProfileTargets(
        loadManagerClass = "com.bbk.launcher2.data.loading.LauncherLoadManager",
        loaderTaskClass = "com.bbk.launcher2.data.loading.LauncherLoadManager\$u",
        loadAppItemMethod = "e0",
        readDbItemListMethod = "r0",
        workMapField = "D",
        personalMapField = "x",
        userIdHelperClass = "od.i",
        userIdMethod = "a",
        resolvedViaDexKit = false,
    )

    private fun scanIconTargets(bridge: DexKitBridge, classLoader: ClassLoader): IconTargets {
        val rasterizers = LinkedHashSet<String>()
        val dynamicIcons = LinkedHashSet<String>()

        runCatching {
            val found = bridge.findClass(
                FindClass.create().matcher(
                    ClassMatcher.create().usingStrings("IconProcessUtil"),
                ),
            )
            for (cd in found) {
                rasterizers.add(cd.name)
            }
        }

        val implNames = listOf(
            "com.bbk.launcher2.launcherIcon.LauncherIconImpl",
            "com.bbk.launcher2.icon.LauncherIconImpl",
        )
        for (impl in implNames) {
            if (!classExists(classLoader, impl)) continue
            rasterizers.add(impl)
            runCatching {
                val methods = bridge.findMethod(
                    FindMethod.create().matcher(
                        MethodMatcher.create()
                            .declaredClass(impl)
                            .returnType(Bitmap::class.java),
                    ),
                )
                for (md in methods) {
                    val invokes = runCatching { md.invokes }.getOrNull().orEmpty()
                    for (inv in invokes) {
                        if (inv.returnTypeName == "android.graphics.Bitmap" &&
                            !inv.declaredClassName.startsWith("android.") &&
                            !inv.declaredClassName.startsWith("java.")
                        ) {
                            rasterizers.add(inv.declaredClassName)
                        }
                    }
                }
            }
        }

        for (c in names(classLoader).rasterizers) {
            if (classExists(classLoader, c)) rasterizers.add(c)
        }

        for (c in DEFAULT_DYNAMIC_ICON_CLASSES) {
            if (classExists(classLoader, c)) dynamicIcons.add(c)
        }
        runCatching {
            val found = bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .returnType(Bitmap::class.java)
                        .paramTypes(Context::class.java),
                ),
            )
            for (md in found) {
                if (md.declaredClassName.contains("dynamicicon", ignoreCase = true)) {
                    dynamicIcons.add(md.declaredClassName)
                }
            }
        }

        return IconTargets(
            rasterizerClasses = rasterizers.toList(),
            dynamicIconClasses = dynamicIcons.toList(),
            resolvedViaDexKit = true,
        )
    }

    fun classExists(classLoader: ClassLoader, name: String): Boolean =
        runCatching { Class.forName(name, false, classLoader) }.isSuccess

    /**
     * Safely reads a View's resource entry name without triggering native AssetManager
     * `Invalid resource ID 0x000000xx` error spam for dynamically generated View IDs.
     */
    fun safeResEntryName(view: View): String {
        val id = view.id
        if (id == View.NO_ID) return ""
        val pkgId = id ushr 24
        if (pkgId < 0x01 || (pkgId != 0x01 && pkgId < 0x7f)) return ""
        return runCatching { view.resources.getResourceEntryName(id) }.getOrDefault("")
    }

    fun isLauncherIconView(view: View): Boolean {
        var cls: Class<*>? = view.javaClass
        while (cls != null && cls != Any::class.java) {
            if (iconViewClasses.contains(cls.name)) return true
            cls = cls.superclass
        }
        return false
    }

    fun isWorkspaceLauncherIcon(view: View): Boolean {
        if (!isLauncherIconView(view)) return false
        val selfName = view.javaClass.name
        // Never scale mini-icons inside folders (handled by LauncherGridHook.fitFolderContainer).
        if (selfName.contains("OriginFolderClick", ignoreCase = true) ||
            selfName.contains("ContainerForIconInFolder", ignoreCase = true)
        ) {
            return false
        }
        // Walk the FULL ancestor chain before returning true: open folders nest ItemIcon inside
        // ShortcutAndWidgetContainer -> OriginFolderCellLayout/FolderCellLayout -> OriginFolder.
        // Returning early on ShortcutAndWidgetContainer would misclassify open-folder icons as
        // workspace icons and shrink their labels when home icon scale > 100%.
        var sawWorkspaceContainer = false
        var parent: Any? = view.parent
        for (i in 0 until 14) {
            val v = parent as? View ?: break
            val clsName = v.javaClass.name
            if (clsName.contains("Folder", ignoreCase = true) ||
                clsName.contains("AllWidget", ignoreCase = true) ||
                clsName.contains("AllApp", ignoreCase = true) ||
                clsName.contains("Drawer", ignoreCase = true) ||
                clsName.contains("Preview", ignoreCase = true)
            ) {
                return false
            }
            if (clsName.contains("CellLayout", ignoreCase = true) ||
                clsName.contains("ShortcutAndWidget", ignoreCase = true) ||
                clsName.contains("Workspace", ignoreCase = true) ||
                clsName.contains("Hotseat", ignoreCase = true)
            ) {
                sawWorkspaceContainer = true
            }
            parent = v.parent
        }
        return sawWorkspaceContainer
    }

    /**
     * Returns true for app icons (`ItemIcon` / `AppIcon` TextViews) inside an **open** folder
     * (`OriginFolder` / `Folder`), strictly excluding closed-folder mini-preview icons
     * (`OriginFolderIcon` / `ContainerForIconInFolder`), app drawer, and widget pickers.
     */
    fun isOpenFolderLauncherIcon(view: View): Boolean {
        if (view !is android.widget.TextView) return false
        if (!isLauncherIconView(view)) return false
        val selfName = view.javaClass.name
        if (selfName.contains("FolderIcon", ignoreCase = true) ||
            selfName.contains("OriginFolderClick", ignoreCase = true) ||
            selfName.contains("ContainerForIconInFolder", ignoreCase = true)
        ) {
            return false
        }
        var sawOpenFolder = false
        var parent: Any? = view.parent
        for (i in 0 until 14) {
            val v = parent as? View ?: break
            val clsName = v.javaClass.name
            if (clsName.contains("FolderIcon", ignoreCase = true) ||
                clsName.contains("ContainerForIconInFolder", ignoreCase = true) ||
                clsName.contains("ContainerForPreviewInFolder", ignoreCase = true) ||
                clsName.contains("FolderPreview", ignoreCase = true) ||
                clsName.contains("AllWidget", ignoreCase = true) ||
                clsName.contains("AllApp", ignoreCase = true) ||
                clsName.contains("Drawer", ignoreCase = true) ||
                clsName.contains("Preview", ignoreCase = true)
            ) {
                return false
            }
            if (clsName.contains("FolderCellLayout", ignoreCase = true) ||
                clsName.contains("FolderPagedView", ignoreCase = true) ||
                clsName.contains("OriginFolderContainer", ignoreCase = true) ||
                clsName.contains("OriginFolderMain", ignoreCase = true) ||
                clsName.endsWith(".OriginFolder") ||
                clsName.endsWith(".Folder")
            ) {
                sawOpenFolder = true
            }
            parent = v.parent
        }
        return sawOpenFolder
    }

    fun isWorkspaceWidgetHostView(view: View): Boolean {
        var matchedClass = false
        var cls: Class<*>? = view.javaClass
        while (cls != null && cls != Any::class.java) {
            val name = cls.name
            if (name.endsWith("LauncherAppWidgetHostView") ||
                name.endsWith("LauncherQuickCardHostView") ||
                name.endsWith("LauncherCardHostRootView") ||
                name.endsWith("StackWidgetsContainer")
            ) {
                matchedClass = true
                break
            }
            cls = cls.superclass
        }
        if (!matchedClass) return false
        var sawWorkspaceContainer = false
        var parent: Any? = view.parent
        for (i in 0 until 14) {
            val v = parent as? View ?: break
            val clsName = v.javaClass.name
            if (clsName.contains("Folder", ignoreCase = true) ||
                clsName.contains("AllWidget", ignoreCase = true) ||
                clsName.contains("Drawer", ignoreCase = true) ||
                clsName.contains("Preview", ignoreCase = true) ||
                clsName.contains("ContainerForIconInFolder", ignoreCase = true) ||
                clsName.endsWith("StackWidgetsContainer") ||
                clsName.endsWith("LauncherAppWidgetHostView") ||
                clsName.endsWith("LauncherCardHostRootView") ||
                clsName.endsWith("LauncherQuickCardHostView")
            ) {
                return false
            }
            if (clsName.contains("CellLayout", ignoreCase = true) ||
                clsName.contains("ShortcutAndWidget", ignoreCase = true) ||
                clsName.contains("Workspace", ignoreCase = true)
            ) {
                sawWorkspaceContainer = true
            }
            parent = v.parent
        }
        return sawWorkspaceContainer
    }

    fun isLargeFolderView(view: View): Boolean {
        val screenW = view.resources.displayMetrics.widthPixels
        if (screenW > 0) {
            if (view.width >= (screenW * 0.32f)) return true
            val lpW = view.layoutParams?.width ?: 0
            if (lpW >= (screenW * 0.32f)) return true
        }
        val lp = view.layoutParams ?: return false
        for (spanField in listOf("cellHSpan", "cellVSpan", "spanX", "spanY")) {
            val v = readIntField(lp, spanField)
            if (v != null && v > 1) return true
        }
        return false
    }

    private fun readIntField(obj: Any, name: String): Int? {
        var cur: Class<*>? = obj.javaClass
        while (cur != null && cur != Any::class.java) {
            val f = runCatching { cur.getDeclaredField(name) }.getOrNull()
            if (f != null && f.type == Int::class.javaPrimitiveType) {
                return runCatching {
                    f.isAccessible = true
                    f.getInt(obj)
                }.getOrNull()
            }
            cur = cur.superclass
        }
        return null
    }

    fun isFolderIconContainer(className: String): Boolean =
        className.endsWith(".ContainerForIconInFolder")

    fun isLauncherWidgetView(className: String): Boolean =
        className.endsWith(".LauncherAppWidgetView")

    fun isLauncherWidgetHostView(className: String): Boolean =
        className.endsWith("LauncherAppWidgetHostView")

    fun currentApplication(): Application? = runCatching {
        val m = Class.forName("android.app.ActivityThread").getDeclaredMethod("currentApplication")
        m.invoke(null) as? Application
    }.getOrNull()

    /**
     * Returns all currently live `Activity` instances inside this process (Hot Reload safe).
     */
    fun findLiveActivities(): List<Activity> = runCatching {
        val atCls = Class.forName("android.app.ActivityThread")
        val at = atCls.getDeclaredMethod("currentActivityThread").invoke(null) ?: return@runCatching emptyList()
        val f = atCls.getDeclaredField("mActivities").apply { isAccessible = true }
        val map = f.get(at) as? Map<*, *> ?: return@runCatching emptyList()
        val out = ArrayList<Activity>(map.size)
        for (record in map.values) {
            if (record == null) continue
            val actField = runCatching { record.javaClass.getDeclaredField("activity").apply { isAccessible = true } }.getOrNull()
            val act = actField?.get(record) as? Activity ?: continue
            if (!act.isFinishing && !act.isDestroyed) {
                out.add(act)
            }
        }
        out
    }.getOrDefault(emptyList())

    /**
     * Returns all root views attached to `WindowManagerGlobal` in this process (Hot Reload safe).
     */
    fun findWindowRootViews(): List<View> = runCatching {
        val wmgCls = Class.forName("android.view.WindowManagerGlobal")
        val inst = wmgCls.getDeclaredMethod("getInstance").invoke(null) ?: return@runCatching emptyList()
        val f = wmgCls.getDeclaredField("mViews").apply { isAccessible = true }
        val views = f.get(inst) as? List<*> ?: return@runCatching emptyList()
        views.filterIsInstance<View>()
    }.getOrDefault(emptyList())

    private const val TAG = "OriginHooks/LauncherCompat"

    private val DEFAULT_DYNAMIC_ICON_CLASSES = listOf(
        "a8.b",
        "b8.b",
        "b8.c",
        "b8.d",
        "b8.f",
        "com.bbk.launcher2.launcherIcon.change.dynamicicon.CalendarDynamicIcon",
        "com.bbk.launcher2.launcherIcon.change.dynamicicon.DynamicIconUpdateManager",
    )
}
