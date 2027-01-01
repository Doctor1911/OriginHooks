package com.originhooks.app.xposed.handlers.clocktemplates

import android.util.Log
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Clean `libxposed` API 102 bridge + safe reflection helpers for Lockscreen Clock Templates.
 * Every installed hook enforces `XposedInterface.ExceptionMode.PROTECTIVE` and checks `active`
 * so LSPosed Hot Reload teardown never executes stale callbacks.
 */
internal object ClockXposedCompat {
    const val TAG = "OriginHooks/ClockTemplates"

    @Volatile private var moduleRef: XposedInterface? = null
    @Volatile private var active: Boolean = false

    fun interface BeforeHook {
        fun onBefore(param: HookParam)
    }

    fun interface AfterHook {
        fun onAfter(param: HookParam)
    }

    class HookParam(
        val thisObject: Any?,
        val args: Array<Any?>,
    ) {
        var result: Any? = null
            private set
        var hasResultOverride: Boolean = false
            private set
        var argsModified: Boolean = false
            private set

        fun setResult(value: Any?) {
            result = value
            hasResultOverride = true
        }

        fun setArg(index: Int, value: Any?) {
            if (index in args.indices) {
                args[index] = value
                argsModified = true
            }
        }
    }

    @JvmStatic
    fun attach(module: XposedInterface) {
        moduleRef = module
        active = true
    }

    @JvmStatic
    fun detach() {
        active = false
        moduleRef = null
    }

    @JvmStatic
    fun isActive(): Boolean = active && moduleRef != null

    @JvmStatic
    fun log(msg: String) {
        val m = moduleRef
        if (m != null) {
            runCatching { m.log(Log.INFO, TAG, msg) }
        } else {
            runCatching { Log.i(TAG, msg) }
        }
    }

    @JvmStatic
    fun logWarn(msg: String, err: Throwable? = null) {
        val m = moduleRef
        if (m != null) {
            runCatching {
                if (err != null) m.log(Log.WARN, TAG, msg, err) else m.log(Log.WARN, TAG, msg)
            }
        } else {
            runCatching {
                if (err != null) Log.w(TAG, msg, err) else Log.w(TAG, msg)
            }
        }
    }

    @JvmStatic
    fun findClassIfExists(name: String, classLoader: ClassLoader?): Class<*>? {
        if (classLoader == null) return null
        return runCatching { classLoader.loadClass(name) }.getOrNull()
    }

    @JvmStatic
    fun hookMethod(method: Method?, before: BeforeHook?, after: AfterHook?): Boolean {
        val m = moduleRef ?: return false
        if (!active || method == null || Modifier.isAbstract(method.modifiers)) return false
        return runCatching {
            m.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!active) {
                        return@intercept chain.proceed()
                    }
                    val argsCopy = chain.args.toTypedArray()
                    val param = HookParam(chain.thisObject, argsCopy)
                    if (before != null) {
                        runCatching { before.onBefore(param) }
                        if (param.hasResultOverride) {
                            return@intercept param.result
                        }
                    }
                    val res = if (param.argsModified) {
                        chain.proceed(param.args)
                    } else {
                        chain.proceed()
                    }
                    param.setResult(res)
                    val afterParam = HookParam(chain.thisObject, param.args)
                    afterParam.setResult(res)
                    if (after != null) {
                        runCatching { after.onAfter(afterParam) }
                    }
                    afterParam.result
                }
            true
        }.onFailure { err ->
            logWarn("Failed hooking ${method.declaringClass.simpleName}.${method.name}: ${err.message}")
        }.getOrDefault(false)
    }

    @JvmStatic
    fun hookAllConstructors(cls: Class<*>?, after: AfterHook): Int {
        val m = moduleRef ?: return 0
        if (!active || cls == null) return 0
        var count = 0
        for (ctor: Constructor<*> in cls.declaredConstructors) {
            runCatching {
                m.hook(ctor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (active) {
                            val param = HookParam(chain.thisObject, chain.args.toTypedArray())
                            param.setResult(res)
                            runCatching { after.onAfter(param) }
                        }
                        res
                    }
                count++
            }
        }
        return count
    }

    @JvmStatic
    fun hookAllMethods(cls: Class<*>?, methodName: String, before: BeforeHook?, after: AfterHook?): Int {
        if (!active || cls == null) return 0
        var count = 0
        runCatching {
            for (method in cls.declaredMethods) {
                if (method.name == methodName && !Modifier.isAbstract(method.modifiers)) {
                    if (hookMethod(method, before, after)) {
                        count++
                    }
                }
            }
        }
        return count
    }

    @JvmStatic
    fun hookDeclaredMethod(
        cls: Class<*>?,
        methodName: String,
        paramTypes: Array<Class<*>>,
        before: BeforeHook?,
        after: AfterHook?,
    ): Boolean {
        if (!active || cls == null) return false
        val method = findMethodInHierarchy(cls, methodName, paramTypes) ?: return false
        return hookMethod(method, before, after)
    }

    @JvmStatic
    fun findMethodInHierarchy(cls: Class<*>?, name: String, paramTypes: Array<Class<*>>?): Method? {
        var cur = cls
        while (cur != null && cur != Any::class.java) {
            val found = runCatching {
                if (paramTypes == null) {
                    cur.getDeclaredMethod(name)
                } else {
                    cur.getDeclaredMethod(name, *paramTypes)
                }
            }.getOrNull()
            if (found != null) return found
            cur = cur.superclass
        }
        return null
    }

    @JvmStatic
    fun findFieldInHierarchy(cls: Class<*>?, name: String): Field? {
        var cur = cls
        while (cur != null && cur != Any::class.java) {
            val f = runCatching { cur.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                f.isAccessible = true
                return f
            }
            cur = cur.superclass
        }
        return null
    }

    @JvmStatic
    fun getObjectField(target: Any?, name: String): Any? {
        if (target == null) return null
        return runCatching {
            findFieldInHierarchy(target.javaClass, name)?.get(target)
        }.getOrNull()
    }

    @JvmStatic
    fun getIntField(target: Any?, name: String, fallback: Int): Int {
        if (target == null) return fallback
        return runCatching {
            val f = findFieldInHierarchy(target.javaClass, name) ?: return fallback
            f.getInt(target)
        }.getOrDefault(fallback)
    }

    @JvmStatic
    fun setBooleanField(target: Any?, name: String, value: Boolean) {
        if (target == null) return
        runCatching {
            findFieldInHierarchy(target.javaClass, name)?.setBoolean(target, value)
        }
    }

    @JvmStatic
    fun setIntField(target: Any?, name: String, value: Int) {
        if (target == null) return
        runCatching {
            findFieldInHierarchy(target.javaClass, name)?.setInt(target, value)
        }
    }

    @JvmStatic
    fun setFloatField(target: Any?, name: String, value: Float) {
        if (target == null) return
        runCatching {
            findFieldInHierarchy(target.javaClass, name)?.setFloat(target, value)
        }
    }

    @JvmStatic
    fun callStaticMethod(cls: Class<*>?, name: String, vararg args: Any?): Any? {
        if (cls == null) return null
        return runCatching {
            val m = findBestMethod(cls, name, args, staticOnly = true) ?: return null
            m.isAccessible = true
            m.invoke(null, *args)
        }.getOrNull()
    }

    @JvmStatic
    fun callMethod(target: Any?, name: String, vararg args: Any?): Any? {
        if (target == null) return null
        return runCatching {
            val m = findBestMethod(target.javaClass, name, args, staticOnly = false) ?: return null
            m.isAccessible = true
            m.invoke(target, *args)
        }.getOrNull()
    }

    private fun findBestMethod(
        cls: Class<*>,
        name: String,
        args: Array<out Any?>,
        staticOnly: Boolean,
    ): Method? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            for (m in cur.declaredMethods) {
                if (m.name != name) continue
                if (staticOnly && !Modifier.isStatic(m.modifiers)) continue
                val pTypes = m.parameterTypes
                if (pTypes.size != args.size) continue
                if (matchesArgs(pTypes, args)) return m
            }
            cur = cur.superclass
        }
        return null
    }

    private fun matchesArgs(paramTypes: Array<Class<*>>, args: Array<out Any?>): Boolean {
        for (i in paramTypes.indices) {
            val p = paramTypes[i]
            val a = args[i]
            if (a == null) {
                if (p.isPrimitive) return false
                continue
            }
            val aCls = a.javaClass
            if (p.isAssignableFrom(aCls)) continue
            val primMatch = when (p) {
                Boolean::class.javaPrimitiveType -> aCls == Boolean::class.javaObjectType
                Int::class.javaPrimitiveType -> aCls == Int::class.javaObjectType
                Long::class.javaPrimitiveType -> aCls == Long::class.javaObjectType
                Float::class.javaPrimitiveType -> aCls == Float::class.javaObjectType
                Double::class.javaPrimitiveType -> aCls == Double::class.javaObjectType
                Short::class.javaPrimitiveType -> aCls == Short::class.javaObjectType
                Byte::class.javaPrimitiveType -> aCls == Byte::class.javaObjectType
                Char::class.javaPrimitiveType -> aCls == Char::class.javaObjectType
                else -> false
            }
            if (!primMatch) return false
        }
        return true
    }

    @Suppress("unused")
    private fun keepMemberImport(m: Member?) = m
}
