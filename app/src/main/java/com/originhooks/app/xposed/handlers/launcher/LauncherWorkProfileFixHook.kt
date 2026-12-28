package com.originhooks.app.xposed.handlers.launcher

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

/**
 * Fixes a CN OriginOS `BBKLauncher2` bug (OS 5 / OS 6 / OS 7) where Work Profile apps placed
 * inside folders automatically pop out onto the loose Home Screen on every Launcher restart.
 *
 * Root cause on CN ROMs:
 * 1. `ed.c` (Work Profile manager) is stubbed (`b() == false`), so Work Profile apps are saved
 *    to SQLite `favorites` with `itemType = 30` (same as personal apps) and `profileId = workSerial`.
 * 2. During cold load, `LauncherLoadManager$LoaderTask.readDbItemList` (`r0`) checks only
 *    `mSystemAppItems` (personal apps), dropping Work-Profile-only apps and deleting them when
 *    `workSerial != workUserId`.
 * 3. Next, `loadWorkspace` (`o0`) routes `itemType == 30` to `loadAppItem` (`e0`) passing
 *    `mSystemAppItems` instead of the Work Profile map (`D`). Since the personal copy already
 *    removed that `ComponentName` from `mSystemAppItems`, `e0()` gets `null`, deletes the DB row
 *    from its folder, and leaves the app in `D` so `bindExtraWorkspace()` dumps it loose on Home.
 *
 * Fix:
 * - During `readDbItemList`, temporarily expose Work-Profile-only keys inside `mSystemAppItems`
 *   (removed in `finally`) and reconcile `UserHandle` serial/id mismatch for the Work Profile.
 * - During `loadAppItem`, detect items whose `UserHandle` matches the Work Profile map `D` and
 *   route `args[1]` to `D` so `e0()` removes them from `D` and keeps them inside their folder.
 */
class LauncherWorkProfileFixHook(
    private val module: XposedInterface,
) {
    @Volatile private var cleanedUp: Boolean = false

    private val inReadDbItemList = ThreadLocal<Boolean>()
    private val activeWorkSerials = ThreadLocal<Map<UserHandle, Int>?>()

    @Volatile private var outerField: Field? = null
    @Volatile private var workMapField: Field? = null
    @Volatile private var personalMapField: Field? = null
    @Volatile private var directUserMethod: Method? = null
    @Volatile private var attrMethod: Method? = null
    @Volatile private var getUserMethod: Method? = null
    @Volatile private var unwrapUserMethod: Method? = null

    fun install(classLoader: ClassLoader) {
        cleanedUp = false
        val t = LauncherCompatResolver.resolveWorkProfileTargets(classLoader)
        val loaderTaskClsName = t.loaderTaskClass ?: return
        val loaderTaskCls = runCatching { Class.forName(loaderTaskClsName, false, classLoader) }.getOrNull() ?: return
        val mgrCls = runCatching { Class.forName(t.loadManagerClass, false, classLoader) }.getOrNull() ?: return

        outerField = loaderTaskCls.declaredFields.firstOrNull { it.type == mgrCls }?.apply { isAccessible = true }
        workMapField = t.workMapField?.let { findConcurrentMapField(mgrCls, it) }
            ?: findConcurrentMapField(mgrCls, "D")
        personalMapField = t.personalMapField?.let { findConcurrentMapField(mgrCls, it) }
            ?: findConcurrentMapField(mgrCls, "x")

        var hookCount = 0

        // 1. Hook loadAppItem (e0): route Work Profile items (saved as itemType=30 on CN ROM)
        //    to LauncherLoadManager's Work Profile map `D` instead of personal `mSystemAppItems`.
        val loadAppMethod = t.loadAppItemMethod?.let { name ->
            loaderTaskCls.declaredMethods.firstOrNull {
                it.name == name &&
                    it.parameterCount == 4 &&
                    it.parameterTypes[1] == ConcurrentHashMap::class.java
            }
        } ?: loaderTaskCls.declaredMethods.firstOrNull {
            !Modifier.isStatic(it.modifiers) &&
                it.parameterCount == 4 &&
                it.parameterTypes[1] == ConcurrentHashMap::class.java &&
                it.parameterTypes[2] == ArrayList::class.java &&
                it.parameterTypes[3] == ArrayList::class.java
        }
        if (loadAppMethod != null) {
            runCatching {
                module.hook(loadAppMethod).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    if (cleanedUp) return@intercept chain.proceed()
                    val workMap = resolveWorkMap(chain.thisObject)
                    if (workMap != null && workMap.isNotEmpty()) {
                        val currentMap = chain.args.getOrNull(1)
                        val item = chain.args.getOrNull(0)
                        if (currentMap !== workMap && isItemForWorkMap(item, workMap)) {
                            val newArgs = chain.args.toTypedArray()
                            newArgs[1] = workMap
                            return@intercept chain.proceed(newArgs)
                        }
                    }
                    chain.proceed()
                }
                hookCount++
            }
        }

        // 2. Hook readDbItemList (r0): temporarily bridge Work-Profile-only keys in mSystemAppItems
        //    so DB entries inside folders aren't pruned before loadAppItem runs.
        val readDbMethod = t.readDbItemListMethod?.let { name ->
            loaderTaskCls.declaredMethods.firstOrNull {
                it.name == name &&
                    it.parameterCount == 4 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    it.parameterTypes[1] == Boolean::class.javaPrimitiveType &&
                    it.parameterTypes[2] == Boolean::class.javaPrimitiveType &&
                    it.parameterTypes[3] == Boolean::class.javaPrimitiveType
            }
        } ?: loaderTaskCls.declaredMethods.firstOrNull {
            !Modifier.isStatic(it.modifiers) &&
                it.parameterCount == 4 &&
                it.returnType == ArrayList::class.java &&
                it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                it.parameterTypes[1] == Boolean::class.javaPrimitiveType &&
                it.parameterTypes[2] == Boolean::class.javaPrimitiveType &&
                it.parameterTypes[3] == Boolean::class.javaPrimitiveType
        }
        if (readDbMethod != null) {
            runCatching {
                module.hook(readDbMethod).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    if (cleanedUp) return@intercept chain.proceed()
                    val mgr = resolveManager(chain.thisObject)
                    val workMap = resolveMap(mgr, workMapField)
                    val personalMap = resolveMap(mgr, personalMapField)
                    val tempKeys = ArrayList<Any>()
                    val workUsers = collectWorkUsers(workMap)
                    val serialMap = HashMap<UserHandle, Int>(workUsers.size)
                    for (u in workUsers) {
                        resolveSerialNumber(u)?.let { serialMap[u] = it }
                    }
                    if (workMap != null && personalMap != null && workMap.isNotEmpty()) {
                        for ((k, v) in workMap) {
                            if (k != null && v != null && !personalMap.containsKey(k)) {
                                if (personalMap.putIfAbsent(k, v) == null) {
                                    tempKeys.add(k)
                                }
                            }
                        }
                    }
                    val prevIn = inReadDbItemList.get()
                    val prevSerials = activeWorkSerials.get()
                    inReadDbItemList.set(true)
                    activeWorkSerials.set(if (serialMap.isEmpty()) null else serialMap)
                    try {
                        chain.proceed()
                    } finally {
                        for (k in tempKeys) {
                            personalMap?.remove(k)
                        }
                        if (prevIn == null) inReadDbItemList.remove() else inReadDbItemList.set(prevIn)
                        if (prevSerials == null) activeWorkSerials.remove() else activeWorkSerials.set(prevSerials)
                    }
                }
                hookCount++
            }
        }

        // 3. Reconcile serialNumber vs userId inside readDbItemList for recreated Work Profiles
        if (t.userIdHelperClass != null && t.userIdMethod != null) {
            runCatching {
                val helperCls = Class.forName(t.userIdHelperClass, false, classLoader)
                val idMethod = helperCls.declaredMethods.firstOrNull {
                    it.name == t.userIdMethod &&
                        it.parameterCount == 1 &&
                        it.parameterTypes[0] == UserHandle::class.java &&
                        it.returnType == Int::class.javaPrimitiveType
                }
                if (idMethod != null) {
                    module.hook(idMethod).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                        if (!cleanedUp && inReadDbItemList.get() == true) {
                            val arg = chain.args.firstOrNull() as? UserHandle
                            val serial = if (arg != null) activeWorkSerials.get()?.get(arg) else null
                            if (serial != null) {
                                return@intercept serial
                            }
                        }
                        chain.proceed()
                    }
                    hookCount++
                }
            }
        }

        module.log(
            Log.INFO,
            TAG,
            "Installed LauncherWorkProfileFixHook ($hookCount hooks, dexkit=${t.resolvedViaDexKit}, " +
                "loadApp=${loadAppMethod?.name}, readDb=${readDbMethod?.name}, " +
                "workMap=${workMapField?.name}, personalMap=${personalMapField?.name}, " +
                "userId=${t.userIdHelperClass}#${t.userIdMethod})",
        )
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        inReadDbItemList.remove()
        activeWorkSerials.remove()
        outerField = null
        workMapField = null
        personalMapField = null
        directUserMethod = null
        attrMethod = null
        getUserMethod = null
        unwrapUserMethod = null
    }

    private fun resolveManager(loaderTask: Any?): Any? {
        if (loaderTask == null) return null
        return runCatching { outerField?.get(loaderTask) }.getOrNull()
    }

    private fun resolveWorkMap(loaderTask: Any?): ConcurrentHashMap<Any, Any>? =
        resolveMap(resolveManager(loaderTask), workMapField)

    @Suppress("UNCHECKED_CAST")
    private fun resolveMap(mgr: Any?, field: Field?): ConcurrentHashMap<Any, Any>? {
        if (mgr == null || field == null) return null
        return runCatching { field.get(mgr) as? ConcurrentHashMap<Any, Any> }.getOrNull()
    }

    private fun collectWorkUsers(workMap: ConcurrentHashMap<Any, Any>?): Set<UserHandle> {
        val out = LinkedHashSet<UserHandle>()
        val myUser = Process.myUserHandle()
        if (workMap != null && workMap.isNotEmpty()) {
            for (v in workMap.values) {
                if (v is LauncherActivityInfo && v.user != myUser) {
                    out.add(v.user)
                }
            }
        }
        if (out.isEmpty()) {
            runCatching {
                val app = LauncherCompatResolver.currentApplication() ?: return@runCatching
                val um = app.getSystemService(Context.USER_SERVICE) as? UserManager ?: return@runCatching
                for (u in um.userProfiles) {
                    if (u != myUser && !isCloneUser(u)) {
                        out.add(u)
                    }
                }
            }
        }
        return out
    }

    private fun isCloneUser(user: UserHandle): Boolean {
        val uid = runCatching {
            UserHandle::class.java.getMethod("getIdentifier").invoke(user) as? Int
        }.getOrNull() ?: return false
        return uid == 999
    }

    private fun isItemForWorkMap(itemInfo: Any?, workMap: ConcurrentHashMap<Any, Any>): Boolean {
        if (itemInfo == null) return false
        val workUsers = collectWorkUsers(workMap)
        if (workUsers.isEmpty()) return false
        val itemUser = extractItemUser(itemInfo) ?: return false
        return itemUser in workUsers
    }

    private fun extractItemUser(itemInfo: Any): UserHandle? = runCatching {
        resolveDirectUser(itemInfo)?.let { direct ->
            if (direct is UserHandle) return@runCatching direct
            unwrapUserHandle(direct)?.let { return@runCatching it }
        }
        val attr = resolveAttrObject(itemInfo) ?: return@runCatching null
        val userCompat = resolveUserCompat(attr) ?: return@runCatching null
        if (userCompat is UserHandle) return@runCatching userCompat
        unwrapUserHandle(userCompat)
    }.getOrNull()

    private fun resolveDirectUser(itemInfo: Any): Any? {
        val cached = directUserMethod
        if (cached != null && cached.declaringClass.isInstance(itemInfo)) {
            return cached.invoke(itemInfo)
        }
        var cur: Class<*>? = itemInfo.javaClass
        while (cur != null && cur != Any::class.java) {
            val found = cur.declaredMethods.firstOrNull {
                !Modifier.isStatic(it.modifiers) &&
                    it.name == "getUser" &&
                    it.parameterCount == 0
            }
            if (found != null) {
                found.isAccessible = true
                directUserMethod = found
                return found.invoke(itemInfo)
            }
            cur = cur.superclass
        }
        return null
    }

    private fun resolveAttrObject(itemInfo: Any): Any? {
        val cached = attrMethod
        if (cached != null && cached.declaringClass.isInstance(itemInfo)) {
            return cached.invoke(itemInfo)
        }
        var cur: Class<*>? = itemInfo.javaClass
        while (cur != null && cur != Any::class.java) {
            val found = cur.declaredMethods.firstOrNull { m ->
                !Modifier.isStatic(m.modifiers) &&
                    m.parameterCount == 0 &&
                    (
                        m.returnType.name.endsWith(".mode.a") ||
                            (
                                !m.returnType.isPrimitive &&
                                    !m.returnType.name.startsWith("java.") &&
                                    !m.returnType.name.startsWith("android.") &&
                                    hasGetUserMethod(m.returnType)
                                )
                        )
            }
            if (found != null) {
                found.isAccessible = true
                attrMethod = found
                return found.invoke(itemInfo)
            }
            cur = cur.superclass
        }
        return null
    }

    private fun hasGetUserMethod(cls: Class<*>): Boolean {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            if (cur.declaredMethods.any { !Modifier.isStatic(it.modifiers) && it.name == "getUser" && it.parameterCount == 0 }) {
                return true
            }
            cur = cur.superclass
        }
        return false
    }

    private fun resolveUserCompat(attr: Any): Any? {
        val cached = getUserMethod
        if (cached != null && cached.declaringClass.isInstance(attr)) {
            return cached.invoke(attr)
        }
        var cur: Class<*>? = attr.javaClass
        while (cur != null && cur != Any::class.java) {
            val found = cur.declaredMethods.firstOrNull {
                !Modifier.isStatic(it.modifiers) &&
                    it.name == "getUser" &&
                    it.parameterCount == 0
            }
            if (found != null) {
                found.isAccessible = true
                getUserMethod = found
                return found.invoke(attr)
            }
            cur = cur.superclass
        }
        return null
    }

    private fun unwrapUserHandle(compat: Any): UserHandle? {
        val cached = unwrapUserMethod
        if (cached != null && cached.declaringClass.isInstance(compat)) {
            return cached.invoke(compat) as? UserHandle
        }
        var cur: Class<*>? = compat.javaClass
        while (cur != null && cur != Any::class.java) {
            val found = cur.declaredMethods.firstOrNull {
                !Modifier.isStatic(it.modifiers) &&
                    it.parameterCount == 0 &&
                    it.returnType == UserHandle::class.java
            }
            if (found != null) {
                found.isAccessible = true
                unwrapUserMethod = found
                return found.invoke(compat) as? UserHandle
            }
            cur = cur.superclass
        }
        return null
    }

    private fun resolveSerialNumber(user: UserHandle): Int? = runCatching {
        val app = LauncherCompatResolver.currentApplication() ?: return@runCatching null
        val um = app.getSystemService(Context.USER_SERVICE) as? UserManager ?: return@runCatching null
        val serial = um.getSerialNumberForUser(user)
        if (serial >= 0L) serial.toInt() else null
    }.getOrNull()

    private fun findConcurrentMapField(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            val f = runCatching { cur.getDeclaredField(name) }.getOrNull()
            if (f != null && ConcurrentHashMap::class.java.isAssignableFrom(f.type)) {
                f.isAccessible = true
                return f
            }
            cur = cur.superclass
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks/WorkProfileFix"
    }
}
