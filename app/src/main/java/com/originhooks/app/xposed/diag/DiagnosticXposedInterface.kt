package com.originhooks.app.xposed.diag

import android.util.Log
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Executable

/**
 * Delegating [XposedInterface] wrapper that automatically tracks hook registrations,
 * warnings, errors, and runtime hook exceptions for a given [featureId] without requiring
 * manual telemetry inside each individual handler.
 */
class DiagnosticXposedInterface(
    private val delegate: XposedInterface,
    private val featureId: String,
) : XposedInterface by delegate {

    override fun hook(origin: Executable): XposedInterface.HookBuilder {
        val targetName = "${origin.declaringClass.simpleName}.${origin.name}"
        val rawBuilder = try {
            delegate.hook(origin)
        } catch (t: Throwable) {
            HookDiagnosticTracker.recordError(featureId, "hook", "Failed to build hook for $targetName", t)
            throw t
        }
        return TrackingHookBuilder(rawBuilder, featureId, targetName)
    }

    override fun hookClassInitializer(origin: Class<*>): XposedInterface.HookBuilder {
        val targetName = "${origin.simpleName}.<clinit>"
        val rawBuilder = try {
            delegate.hookClassInitializer(origin)
        } catch (t: Throwable) {
            HookDiagnosticTracker.recordError(featureId, "hookClinit", "Failed to build <clinit> hook for $targetName", t)
            throw t
        }
        return TrackingHookBuilder(rawBuilder, featureId, targetName)
    }

    override fun log(priority: Int, tag: String?, msg: String) {
        delegate.log(priority, tag, msg)
        when {
            priority >= Log.ERROR -> HookDiagnosticTracker.recordError(featureId, tag, msg)
            priority == Log.WARN -> HookDiagnosticTracker.recordWarning(featureId, tag, msg)
            priority == Log.INFO -> HookDiagnosticTracker.recordInfo(featureId, tag, msg)
        }
    }

    override fun log(priority: Int, tag: String?, msg: String, tr: Throwable?) {
        if (tr != null) {
            delegate.log(priority, tag, msg, tr)
        } else {
            delegate.log(priority, tag, msg)
        }
        when {
            priority >= Log.ERROR -> HookDiagnosticTracker.recordError(featureId, tag, msg, tr)
            priority == Log.WARN -> HookDiagnosticTracker.recordWarning(featureId, tag, msg, tr)
            priority == Log.INFO -> HookDiagnosticTracker.recordInfo(
                featureId,
                tag,
                if (tr != null) "$msg (${tr.javaClass.simpleName})" else msg,
            )
        }
    }

    private class TrackingHookBuilder(
        private val delegate: XposedInterface.HookBuilder,
        private val featureId: String,
        private val targetName: String,
    ) : XposedInterface.HookBuilder {

        override fun setPriority(priority: Int): XposedInterface.HookBuilder {
            delegate.setPriority(priority)
            return this
        }

        override fun setExceptionMode(mode: XposedInterface.ExceptionMode): XposedInterface.HookBuilder {
            delegate.setExceptionMode(mode)
            return this
        }

        override fun setId(id: String?): XposedInterface.HookBuilder {
            delegate.setId(id)
            return this
        }

        override fun intercept(hooker: XposedInterface.Hooker): XposedInterface.HookHandle {
            var hitCounter: java.util.concurrent.atomic.AtomicInteger? = null
            val wrappedHooker = XposedInterface.Hooker { chain ->
                hitCounter?.incrementAndGet()
                val trackedChain = TrackingChain(chain)
                try {
                    hooker.intercept(trackedChain)
                } catch (t: Throwable) {
                    if (t !== trackedChain.proceedThrew) {
                        HookDiagnosticTracker.recordRuntimeException(featureId, targetName, t)
                    }
                    throw t
                }
            }
            return try {
                val handle = delegate.intercept(wrappedHooker)
                hitCounter = HookDiagnosticTracker.recordHookInstalled(featureId, targetName)
                handle
            } catch (t: Throwable) {
                HookDiagnosticTracker.recordError(featureId, "intercept", "Failed to install hook on $targetName", t)
                throw t
            }
        }
    }

    private class TrackingChain(
        private val delegate: XposedInterface.Chain,
    ) : XposedInterface.Chain by delegate {
        var proceedThrew: Throwable? = null

        override fun proceed(): Any? = try {
            delegate.proceed()
        } catch (t: Throwable) {
            proceedThrew = t
            throw t
        }

        override fun proceed(args: Array<out Any?>): Any? = try {
            delegate.proceed(args)
        } catch (t: Throwable) {
            proceedThrew = t
            throw t
        }

        override fun proceedWith(thisObject: Any): Any? = try {
            delegate.proceedWith(thisObject)
        } catch (t: Throwable) {
            proceedThrew = t
            throw t
        }

        override fun proceedWith(thisObject: Any, args: Array<out Any?>): Any? = try {
            delegate.proceedWith(thisObject, args)
        } catch (t: Throwable) {
            proceedThrew = t
            throw t
        }
    }
}
