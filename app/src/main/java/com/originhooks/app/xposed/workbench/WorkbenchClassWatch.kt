package com.originhooks.app.xposed.workbench

import android.util.Log
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

internal object WorkbenchClassWatch {
    private const val TAG = "OriginHooks.WB.Watch"

    @Volatile
    private var hookInstalled = false

    private val actions = ConcurrentHashMap<String, MutableList<(XposedInterface, Class<*>) -> Unit>>()
    private val firedActions: MutableSet<Any> = Collections.newSetFromMap(ConcurrentHashMap())

    fun watch(
        module: XposedInterface,
        classLoader: ClassLoader,
        className: String,
        action: (XposedInterface, Class<*>) -> Unit,
    ) {
        val list = actions.computeIfAbsent(className) { Collections.synchronizedList(ArrayList()) }
        list.add(action)

        val loaded = runCatching { Class.forName(className, false, classLoader) }.getOrNull()
        if (loaded != null) {
            if (firedActions.add(action)) {
                runAction(module, className, loaded, action)
            }
        } else {
            installLoadClassHook(module)
        }
    }

    private fun installLoadClassHook(module: XposedInterface) {
        if (hookInstalled) return
        synchronized(this) {
            if (hookInstalled) return
            hookInstalled = true
            runCatching {
                val method = ClassLoader::class.java.getDeclaredMethod(
                    "loadClass",
                    String::class.java,
                    Boolean::class.javaPrimitiveType,
                )
                method.isAccessible = true
                module.hook(method).intercept { chain ->
                    val name = chain.args.firstOrNull() as? String
                    val result = chain.proceed()
                    if (name != null && actions.containsKey(name)) {
                        val cls = result as? Class<*>
                        if (cls != null) {
                            fire(module, name, cls)
                        }
                    }
                    result
                }
                module.log(Log.INFO, TAG, "ClassLoader.loadClass watcher installed")
            }.onFailure { err ->
                hookInstalled = false
                module.log(Log.ERROR, TAG, "Failed to hook ClassLoader.loadClass", err)
            }
        }
    }

    private fun fire(module: XposedInterface, className: String, cls: Class<*>) {
        val list = actions[className] ?: return
        val snapshot = synchronized(list) { list.toList() }
        for (action in snapshot) {
            if (firedActions.add(action)) {
                runAction(module, className, cls, action)
            }
        }
    }

    private fun runAction(
        module: XposedInterface,
        className: String,
        cls: Class<*>,
        action: (XposedInterface, Class<*>) -> Unit,
    ) {
        runCatching {
            action(module, cls)
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Action failed for $className", err)
        }
    }
}

internal object WorkbenchFlagForcer {
    private const val TAG = "OriginHooks.WB.Flag"

    fun forceIfLoaded(
        module: XposedInterface,
        classLoader: ClassLoader,
        className: String,
        fieldName: String,
    ): Boolean? {
        val cls = runCatching { Class.forName(className, false, classLoader) }.getOrNull() ?: return null
        return forceOn(module, cls, fieldName)
    }

    fun forceOn(module: XposedInterface, cls: Class<*>, fieldName: String): Boolean {
        return runCatching {
            val field = cls.getDeclaredField(fieldName)
            field.isAccessible = true
            val before = field.getBoolean(null)
            if (!before && !writeTrue(field)) {
                module.log(Log.ERROR, TAG, "${cls.name}.$fieldName write failed (still false)")
                return@runCatching false
            }
            val after = field.getBoolean(null)
            module.log(Log.INFO, TAG, "${cls.name}.$fieldName: $before -> $after")
            after
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed forcing ${cls.name}.$fieldName", err)
        }.getOrDefault(false)
    }

    private fun writeTrue(field: Field): Boolean {
        runCatching { field.setBoolean(null, true) }
        if (runCatching { field.getBoolean(null) }.getOrDefault(false)) return true

        runCatching {
            val modifiersField = Field::class.java.getDeclaredField("modifiers")
            modifiersField.isAccessible = true
            modifiersField.setInt(field, field.modifiers and java.lang.reflect.Modifier.FINAL.inv())
        }
        runCatching { field.setBoolean(null, true) }
        return runCatching { field.getBoolean(null) }.getOrDefault(false)
    }
}
