package com.originhooks.app.xposed.handlers.launcher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewParent
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shake-to-Drop 2D Rigid-Body Physics for OriginOS Launcher (`com.bbk.launcher2`).
 *
 * Moves the real live home screen icons, folders, and widgets directly via `translationX`,
 * `translationY`, and `rotation` (unclipping ancestor containers and restoring all clip &
 * elevation flags cleanly on finish), with multi-circle rigid-body collision solver,
 * wall bounce, friction, restitution, haptic feedback, finger grab/drag/fling, and
 * `OvershootInterpolator` fly-home restoration.
 *
 * Ported from OriginCeiler (@unvoid) to libxposed API 102 + RemotePreferences with
 * live Activity discovery, focus-polling test trigger, and synchronous Hot Reload teardown.
 */
class LauncherShakePhysicsHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_LAUNCHER_SHAKE_PHYSICS)

    @Volatile private var enabled: Boolean = false
    @Volatile private var shakeThresholdG: Float = HookPreferences.LAUNCHER_SHAKE_SENS_DEFAULT / 10f
    @Volatile private var lastTestToken: Long = 0L
    @Volatile private var pendingTestDrop: Boolean = false
    @Volatile private var resumed: Boolean = false
    @Volatile private var cleanedUp: Boolean = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activityRef: WeakReference<Activity>? = null
    @Volatile private var sensorManager: SensorManager? = null
    @Volatile private var sensorRegistered: Boolean = false

    // Shake detector & filtered tilt gravity (m/s^2 in screen coords)
    private var peakCount = 0
    private var firstPeakAt = 0L
    private var lastPeakAt = 0L
    private var lastToggleAt = 0L
    private val accel = floatArrayOf(0f, 9.80665f)

    // Active / returning physics overlays
    private var overlay: PhysicsOverlay? = null
    private var returning: PhysicsOverlay? = null

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (cleanedUp || event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
            val ax = event.values[0]
            val ay = event.values[1]
            val az = event.values[2]
            accel[0] = accel[0] * 0.35f + (-ax) * 0.65f
            accel[1] = accel[1] * 0.35f + ay * 0.65f

            val gForce = sqrt(ax * ax + ay * ay + az * az) / SensorManager.GRAVITY_EARTH
            detectShake(gForce)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun install() {
        cleanedUp = false
        refreshPrefs(initTokenOnly = true)
        var hookCount = 0

        runCatching {
            val m = Activity::class.java.getDeclaredMethod("onResume")
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                val act = chain.thisObject as? Activity
                if (!cleanedUp && act != null && isHomeActivity(act)) {
                    activityRef = WeakReference(act)
                    resumed = true
                    updateSensorRegistration()
                    if (pendingTestDrop && enabled) {
                        pendingTestDrop = false
                        schedulePendingTestDrop(retriesLeft = 12)
                    }
                }
                res
            }
            hookCount++
        }

        runCatching {
            val m = Activity::class.java.getDeclaredMethod("onPause")
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val act = chain.thisObject as? Activity
                if (!cleanedUp && act != null && isHomeActivity(act)) {
                    resumed = false
                    unregisterSensor()
                    mainHandler.post { restore(animated = true) }
                }
                chain.proceed()
            }
            hookCount++
        }

        runCatching {
            val newIntentMethods = Activity::class.java.declaredMethods.filter {
                it.name == "performNewIntent" || it.name == "onNewIntent"
            }
            for (m in newIntentMethods) {
                runCatching {
                    module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                        val act = chain.thisObject as? Activity
                        if (!cleanedUp && act != null && isHomeActivity(act) && overlay != null) {
                            mainHandler.post { restore(animated = true) }
                        }
                        chain.proceed()
                    }
                    hookCount++
                }
            }
        }

        runCatching {
            val m = Activity::class.java.getDeclaredMethod("onBackPressed")
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val act = chain.thisObject as? Activity
                if (!cleanedUp && act != null && isHomeActivity(act) && overlay != null) {
                    mainHandler.post { restore(animated = true) }
                    return@intercept null
                }
                chain.proceed()
            }
            hookCount++
        }

        // Discover live Launcher activity immediately after Hot Reload
        mainHandler.post {
            if (cleanedUp) return@post
            val liveHome = LauncherCompatResolver.findLiveActivities().firstOrNull { isHomeActivity(it) }
            if (liveHome != null) {
                activityRef = WeakReference(liveHome)
                resumed = liveHome.hasWindowFocus()
                updateSensorRegistration()
            }
        }

        module.log(Log.INFO, TAG, "Installed LauncherShakePhysicsHook ($hookCount hooks, enabled=$enabled)")
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_LAUNCHER_SHAKE_SENSITIVITY ||
            key == HookPreferences.KEY_LAUNCHER_SHAKE_TEST_TOKEN
        ) {
            refreshPrefs(initTokenOnly = false)
            mainHandler.post {
                if (cleanedUp) return@post
                if (!enabled) {
                    unregisterSensor()
                    restore(animated = false)
                } else {
                    if (activityRef?.get() == null) {
                        LauncherCompatResolver.findLiveActivities().firstOrNull { isHomeActivity(it) }?.let { act ->
                            activityRef = WeakReference(act)
                            resumed = act.hasWindowFocus()
                        }
                    }
                    updateSensorRegistration()
                    if (pendingTestDrop && resumed) {
                        pendingTestDrop = false
                        schedulePendingTestDrop(retriesLeft = 10)
                    }
                }
            }
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        mainHandler.removeCallbacksAndMessages(null)
        resumed = false
        pendingTestDrop = false
        unregisterSensor()
        val teardownBlock = { restore(animated = false) }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            teardownBlock()
        } else {
            mainHandler.post { teardownBlock() }
        }
        activityRef = null
        sensorManager = null
    }

    private fun refreshPrefs(initTokenOnly: Boolean) {
        val prefs = prefsProvider()
        enabled = prefs?.getBoolean(enabledKey, false) == true
        val sens = (prefs?.getInt(
            HookPreferences.KEY_LAUNCHER_SHAKE_SENSITIVITY,
            HookPreferences.LAUNCHER_SHAKE_SENS_DEFAULT,
        ) ?: HookPreferences.LAUNCHER_SHAKE_SENS_DEFAULT)
            .coerceIn(HookPreferences.LAUNCHER_SHAKE_SENS_MIN, HookPreferences.LAUNCHER_SHAKE_SENS_MAX)
        shakeThresholdG = sens / 10f

        val token = prefs?.getLong(HookPreferences.KEY_LAUNCHER_SHAKE_TEST_TOKEN, 0L) ?: 0L
        if (initTokenOnly) {
            lastTestToken = token
        } else if (token > 0L && token != lastTestToken) {
            lastTestToken = token
            if (enabled) {
                pendingTestDrop = true
            }
        }
    }

    private fun isHomeActivity(activity: Activity): Boolean =
        activity.packageName == FeatureRegistry.PKG_BBK_LAUNCHER &&
            (activity.javaClass.name == "com.bbk.launcher2.Launcher" ||
                activity.javaClass.name.startsWith("com.bbk.launcher2.Launcher"))

    private fun updateSensorRegistration() {
        if (cleanedUp || !enabled || !resumed) {
            unregisterSensor()
            return
        }
        if (sensorRegistered) return
        val act = activityRef?.get() ?: return
        val sm = sensorManager ?: (act.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager)?.also {
            sensorManager = it
        } ?: return
        val accelSensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        if (runCatching { sm.registerListener(sensorListener, accelSensor, SensorManager.SENSOR_DELAY_GAME) }.getOrDefault(false)) {
            sensorRegistered = true
        }
    }

    private fun unregisterSensor() {
        if (!sensorRegistered) return
        sensorRegistered = false
        runCatching { sensorManager?.unregisterListener(sensorListener) }
    }

    private fun detectShake(gForce: Float) {
        val now = SystemClock.uptimeMillis()
        if (gForce < shakeThresholdG || now - lastPeakAt < MIN_PEAK_GAP_MS) return
        if (now - firstPeakAt > SHAKE_WINDOW_MS) {
            firstPeakAt = now
            peakCount = 0
        }
        lastPeakAt = now
        peakCount++
        if (peakCount < SHAKE_PEAKS || now - lastToggleAt <= COOLDOWN_MS) return
        peakCount = 0
        lastToggleAt = now
        mainHandler.post { toggle(requireFocus = true) }
    }

    private fun schedulePendingTestDrop(retriesLeft: Int) {
        if (cleanedUp || !enabled || !resumed) return
        val act = activityRef?.get() ?: return
        if (act.hasWindowFocus() || retriesLeft <= 0) {
            toggle(requireFocus = false)
        } else {
            mainHandler.postDelayed({ schedulePendingTestDrop(retriesLeft - 1) }, 140L)
        }
    }

    private fun toggle(requireFocus: Boolean) {
        if (cleanedUp || !enabled) return
        if (overlay != null) {
            restore(animated = true)
        } else {
            drop(requireFocus)
        }
    }

    private fun drop(requireFocus: Boolean) {
        val act = activityRef?.get() ?: return
        if (act.isFinishing || act.isDestroyed) return
        if (requireFocus && !act.hasWindowFocus()) return
        if (returning != null) return
        val content = act.findViewById<ViewGroup>(android.R.id.content) ?: return

        val views = collectViews(act, content)
        if (views.isEmpty()) return

        val ov = PhysicsOverlay(act)
        content.addView(
            ov,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        val origin = IntArray(2)
        content.getLocationOnScreen(origin)
        val wsId = act.resources.getIdentifier("workspace", "id", FeatureRegistry.PKG_BBK_LAUNCHER)
        val workspace = if (wsId != 0) act.findViewById<View>(wsId) else findSurfaceByClass(content, "Workspace")
        ov.unclip(views, content, workspace)
        for (v in views) {
            ov.addBody(v, origin)
        }
        if (ov.bodyCount() == 0) {
            ov.detach()
            return
        }
        ov.start()
        overlay = ov
        ov.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    private fun restore(animated: Boolean) {
        val ov = overlay
        if (ov == null) {
            if (!animated) {
                returning?.detach()
                returning = null
            }
            return
        }
        overlay = null
        if (animated && ov.isAttachedToWindow) {
            returning = ov
            ov.flyHome {
                ov.detach()
                if (returning === ov) returning = null
            }
        } else {
            ov.detach()
        }
    }

    private fun collectViews(act: Activity, content: ViewGroup): List<View> {
        val res = act.resources
        val out = ArrayList<View>()
        val screenW = res.displayMetrics.widthPixels
        val loc = IntArray(2)

        val wsId = res.getIdentifier("workspace", "id", FeatureRegistry.PKG_BBK_LAUNCHER)
        val workspace = (if (wsId != 0) act.findViewById<ViewGroup>(wsId) else null)
            ?: (findSurfaceByClass(content, "Workspace") as? ViewGroup)
        if (workspace != null) {
            for (i in 0 until workspace.childCount) {
                val cell = workspace.getChildAt(i) as? ViewGroup ?: continue
                if (cell.visibility != View.VISIBLE) continue
                cell.getLocationOnScreen(loc)
                val centerX = loc[0] + cell.width / 2
                if (centerX in 0..screenW) {
                    itemContainer(cell)?.let { addItems(it, out) }
                }
            }
        }

        val hsId = res.getIdentifier("hotseat", "id", FeatureRegistry.PKG_BBK_LAUNCHER)
        val hotseat = (if (hsId != 0) act.findViewById<ViewGroup>(hsId) else null)
            ?: (findSurfaceByClass(content, "Hotseat") as? ViewGroup)
        if (hotseat != null) {
            for (i in 0 until hotseat.childCount) {
                val cell = hotseat.getChildAt(i) as? ViewGroup ?: continue
                if (cell.javaClass.name.contains("CellLayout")) {
                    itemContainer(cell)?.let { addItems(it, out) }
                }
            }
        }

        // Fallback: if neither workspace/hotseat yielded ShortcutAndWidgetContainer items, collect visible icons
        if (out.isEmpty()) {
            collectFallbackIcons(content, screenW, loc, out)
        }
        return out
    }

    private fun findSurfaceByClass(group: ViewGroup, token: String): View? {
        if (group.javaClass.name.endsWith(".$token")) return group
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child.javaClass.name.endsWith(".$token")) return child
            if (child is ViewGroup) {
                findSurfaceByClass(child, token)?.let { return it }
            }
        }
        return null
    }

    private fun itemContainer(cellLayout: ViewGroup): ViewGroup? {
        for (i in 0 until cellLayout.childCount) {
            val child = cellLayout.getChildAt(i)
            if (child is ViewGroup && child.javaClass.name.endsWith("ShortcutAndWidgetContainer")) {
                return child
            }
        }
        return null
    }

    private fun addItems(container: ViewGroup, out: MutableList<View>) {
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            if (child.visibility == View.VISIBLE && child.alpha >= 0.05f && child.width > 0 && child.height > 0) {
                out.add(child)
            }
        }
    }

    private fun collectFallbackIcons(group: ViewGroup, screenW: Int, loc: IntArray, out: MutableList<View>) {
        if (group.visibility != View.VISIBLE || group.alpha < 0.05f) return
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child.visibility != View.VISIBLE || child.alpha < 0.05f) continue
            if (LauncherCompatResolver.isLauncherIconView(child) && child.width > 0 && child.height > 0) {
                child.getLocationOnScreen(loc)
                val cx = loc[0] + child.width / 2
                if (cx in 0..screenW) out.add(child)
            } else if (child is ViewGroup) {
                collectFallbackIcons(child, screenW, loc, out)
            }
        }
    }

    private class Body(
        val view: View,
        val halfW: Float,
        val halfH: Float,
        val homeX: Float,
        val homeY: Float,
    ) {
        val tx0: Float = view.translationX
        val ty0: Float = view.translationY
        val rot0: Float = view.rotation
        private val dx: Float = ((view.width / 2f) - view.pivotX) * view.scaleX
        private val dy: Float = ((view.height / 2f) - view.pivotY) * view.scaleY

        var x: Float = homeX
        var y: Float = homeY
        var vx: Float = 0f
        var vy: Float = 0f
        var angle: Float = 0f
        var omega: Float = 0f
        var invMass: Float = 1f
        var invInertia: Float = 1f
        var radius: Float = 1f
        var offsets: FloatArray = floatArrayOf(0f)
        var alongX: Boolean = true
        var bound: Float = 1f

        fun setup(density: Float) {
            val w = halfW * 2f
            val h = halfH * 2f
            val mass = (w * h) / (density * density * 1000f).coerceAtLeast(1f)
            invMass = 1f / mass.coerceAtLeast(0.01f)
            val inertia = (mass * (w * w + h * h)) / 12f
            invInertia = 1f / inertia.coerceAtLeast(1f)
            val maxD = max(w, h)
            val minD = min(w, h).coerceAtLeast(1f)
            alongX = w >= h
            val ratio = maxD / minD
            if (ratio < 1.25f) {
                radius = (maxD / 2f) * 0.86f
                offsets = floatArrayOf(0f)
            } else {
                radius = minD / 2f
                val count = max(ceil(ratio.toDouble()).toInt(), 2)
                val span = (maxD / 2f) - radius
                offsets = FloatArray(count) { i -> -span + (span * 2f * i) / (count - 1) }
            }
            bound = hypot(halfW, halfH)
        }

        fun circleX(i: Int): Float {
            val off = offsets[i]
            return if (alongX) x + cos(angle) * off else x - sin(angle) * off
        }

        fun circleY(i: Int): Float {
            val off = offsets[i]
            return if (alongX) y + sin(angle) * off else y + cos(angle) * off
        }

        fun contains(px: Float, py: Float): Boolean {
            val relX = px - x
            val relY = py - y
            val c = cos(-angle)
            val s = sin(-angle)
            return abs(relX * c - relY * s) <= halfW && abs(relX * s + relY * c) <= halfH
        }

        fun apply() {
            val c = cos(angle)
            val s = sin(angle)
            view.translationX = (tx0 + (x - homeX) + dx) - (dx * c - dy * s)
            view.translationY = (ty0 + (y - homeY) + dy) - (dx * s + dy * c)
            view.rotation = rot0 + (angle * 180f / PI.toFloat())
        }

        fun reset() {
            view.translationX = tx0
            view.translationY = ty0
            view.rotation = rot0
        }
    }

    private inner class PhysicsOverlay(context: Context) : View(context) {
        private val density = resources.displayMetrics.density
        private val bodies = ArrayList<Body>()
        private val clipState = ArrayList<Pair<ViewGroup, BooleanArray>>()
        private var raisedView: View? = null
        private var raisedZ: Float = 0f
        private var raisedOutline: ViewOutlineProvider? = null

        private var running = false
        private var flyingHome = false
        private var flyAnimator: ValueAnimator? = null
        private var lastFrame = 0L
        private var lastHaptic = 0L
        private var backCallback: Any? = null

        private fun registerBackCallback() {
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return
            if (backCallback != null) return
            val dispatcher = findOnBackInvokedDispatcher() ?: return
            val cb = android.window.OnBackInvokedCallback {
                restore(animated = true)
            }
            runCatching {
                dispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, cb)
                backCallback = cb
            }
        }

        private fun unregisterBackCallback() {
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return
            val cb = backCallback as? android.window.OnBackInvokedCallback ?: return
            backCallback = null
            runCatching {
                findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(cb)
            }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            registerBackCallback()
        }

        override fun onDetachedFromWindow() {
            unregisterBackCallback()
            super.onDetachedFromWindow()
        }

        private var grabbed: Body? = null
        private var grabX = 0f
        private var grabY = 0f
        private var grabLocalX = 0f
        private var grabLocalY = 0f

        private val frameCallback = Choreographer.FrameCallback { now -> onFrame(now) }

        private val gestures = GestureDetector(
            context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDoubleTap(e: MotionEvent): Boolean {
                    if (bodies.any { it.contains(e.x, e.y) }) return false
                    restore(animated = true)
                    return true
                }
            },
        )

        fun bodyCount(): Int = bodies.size

        fun unclip(views: List<View>, root: ViewGroup, workspace: View?) {
            val seen = HashSet<ViewGroup>()
            for (v in views) {
                var p: ViewParent? = v.parent
                while (p is ViewGroup) {
                    if (seen.add(p)) {
                        clipState.add(p to booleanArrayOf(p.clipChildren, p.clipToPadding, p.clipToOutline))
                        p.clipChildren = false
                        p.clipToPadding = false
                        p.clipToOutline = false
                    }
                    if (p === root) break
                    p = p.parent
                }
            }
            if (workspace != null) {
                raisedView = workspace
                raisedZ = workspace.translationZ
                raisedOutline = workspace.outlineProvider
                workspace.outlineProvider = null
                workspace.translationZ = raisedZ + 2f
            }
        }

        fun addBody(view: View, origin: IntArray) {
            val loc = IntArray(2)
            view.getLocationOnScreen(loc)
            val w = view.width * view.scaleX
            val h = view.height * view.scaleY
            if (w < 2f || h < 2f) return
            val hw = w / 2f
            val hh = h / 2f
            val body = Body(view, hw, hh, (loc[0] - origin[0]) + hw, (loc[1] - origin[1]) + hh)
            body.setup(density)
            body.omega = ((Math.random() - 0.5) * 2.0).toFloat()
            body.vy = (-(Math.random() * 120.0)).toFloat() * density
            bodies.add(body)
        }

        fun start() {
            if (running) return
            running = true
            lastFrame = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }

        fun flyHome(onEnd: () -> Unit) {
            if (flyingHome) return
            flyingHome = true
            grabbed = null
            val startX = bodies.map { it.x }
            val startY = bodies.map { it.y }
            val startA = bodies.map { normalizeAngle(it.angle) }
            flyAnimator?.cancel()
            flyAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 520L
                interpolator = OvershootInterpolator(1.1f)
                addUpdateListener { va ->
                    val t = va.animatedValue as Float
                    for (i in bodies.indices) {
                        val b = bodies[i]
                        b.x = startX[i] + (b.homeX - startX[i]) * t
                        b.y = startY[i] + (b.homeY - startY[i]) * t
                        b.angle = startA[i] * (1f - t)
                        b.apply()
                    }
                }
                addListener(
                    object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            onEnd()
                        }
                    },
                )
                start()
            }
        }

        fun detach() {
            running = false
            flyingHome = false
            unregisterBackCallback()
            val anim = flyAnimator
            flyAnimator = null
            anim?.cancel()
            Choreographer.getInstance().removeFrameCallback(frameCallback)
            for (b in bodies) b.reset()
            bodies.clear()
            for ((vg, flags) in clipState) {
                vg.clipChildren = flags[0]
                vg.clipToPadding = flags[1]
                vg.clipToOutline = flags[2]
            }
            clipState.clear()
            raisedView?.let { ws ->
                ws.translationZ = raisedZ
                ws.outlineProvider = raisedOutline
            }
            raisedView = null
            (parent as? ViewGroup)?.removeView(this)
        }

        private fun normalizeAngle(a: Float): Float {
            val twoPi = (2.0 * PI).toFloat()
            var r = a % twoPi
            if (r > PI) r -= twoPi
            if (r < -PI) r += twoPi
            return r
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (flyingHome) return true
            gestures.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    var hit: Body? = null
                    for (i in bodies.lastIndex downTo 0) {
                        if (bodies[i].contains(event.x, event.y)) {
                            hit = bodies[i]
                            break
                        }
                    }
                    grabbed = hit
                    if (hit != null) {
                        val rx = event.x - hit.x
                        val ry = event.y - hit.y
                        val c = cos(-hit.angle)
                        val s = sin(-hit.angle)
                        grabLocalX = rx * c - ry * s
                        grabLocalY = rx * s + ry * c
                        bodies.remove(hit)
                        bodies.add(hit)
                    }
                    grabX = event.x
                    grabY = event.y
                }
                MotionEvent.ACTION_MOVE -> {
                    grabX = event.x
                    grabY = event.y
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    grabbed = null
                }
            }
            return true
        }

        private fun onFrame(now: Long) {
            if (!running) return
            val dt = if (lastFrame == 0L) {
                1f / 120f
            } else {
                ((now - lastFrame) / 1_000_000_000f).coerceIn(0.002f, 0.033f)
            }
            lastFrame = now
            if (!flyingHome) {
                repeat(3) { step(dt / 3f) }
                for (b in bodies) b.apply()
            }
            if (running) {
                Choreographer.getInstance().postFrameCallback(frameCallback)
            }
        }

        private fun step(dt: Float) {
            val scale = density * PX_PER_METER
            val gx = accel[0] * scale
            val gy = accel[1] * scale
            val g = grabbed
            for (b in bodies) {
                if (b === g) {
                    val c = cos(b.angle)
                    val s = sin(b.angle)
                    val px = b.x + grabLocalX * c - grabLocalY * s
                    val py = b.y + grabLocalX * s + grabLocalY * c
                    b.vx = (grabX - px) * 28f
                    b.vy = (grabY - py) * 28f
                    b.omega *= 0.85f
                } else {
                    b.vx += gx * dt
                    b.vy += gy * dt
                }
                b.vx *= 0.9995f
                b.vy *= 0.9995f
                b.omega *= 0.997f
                b.x += b.vx * dt
                b.y += b.vy * dt
                b.angle += b.omega * dt
            }

            val count = bodies.size
            repeat(SOLVER_ITERATIONS) {
                for (i in 0 until count) {
                    val a = bodies[i]
                    for (j in i + 1 until count) {
                        val b = bodies[j]
                        val dx = b.x - a.x
                        val dy = b.y - a.y
                        val bound = a.bound + b.bound
                        if (dx * dx + dy * dy <= bound * bound) {
                            collideBodies(a, b)
                        }
                    }
                    collideWalls(a)
                }
            }
        }

        private fun collideBodies(a: Body, b: Body) {
            for (i in a.offsets.indices) {
                val ax = a.circleX(i)
                val ay = a.circleY(i)
                for (j in b.offsets.indices) {
                    val dx = b.circleX(j) - ax
                    val dy = b.circleY(j) - ay
                    val rSum = a.radius + b.radius
                    val d2 = dx * dx + dy * dy
                    if (d2 < rSum * rSum && d2 >= 0.0001f) {
                        val dist = sqrt(d2)
                        val nx = dx / dist
                        val ny = dy / dist
                        val pen = rSum - dist
                        val px = ax + (a.radius - pen * 0.5f) * nx
                        val py = ay + (a.radius - pen * 0.5f) * ny
                        resolve(a, b, px, py, nx, ny, pen)
                    }
                }
            }
        }

        private fun collideWalls(b: Body) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val r = b.radius
            for (i in b.offsets.indices) {
                val cx = b.circleX(i)
                val cy = b.circleY(i)
                if (cy + r > h) resolve(null, b, cx, h, 0f, -1f, cy + r - h)
                if (cy - r < 0f) resolve(null, b, cx, 0f, 0f, 1f, r - cy)
                if (cx + r > w) resolve(null, b, w, cy, -1f, 0f, cx + r - w)
                if (cx - r < 0f) resolve(null, b, 0f, cy, 1f, 0f, r - cx)
            }
        }

        private fun resolve(a: Body?, b: Body, px: Float, py: Float, nx: Float, ny: Float, pen: Float) {
            val invM1 = a?.invMass ?: 0f
            val invI1 = a?.invInertia ?: 0f
            val invM2 = b.invMass
            val invI2 = b.invInertia
            val rax = if (a != null) px - a.x else 0f
            val ray = if (a != null) py - a.y else 0f
            val rbx = px - b.x
            val rby = py - b.y
            val vaX = (a?.vx ?: 0f) - (a?.omega ?: 0f) * ray
            val vaY = (a?.vy ?: 0f) + (a?.omega ?: 0f) * rax
            val rvx = (b.vx - b.omega * rby) - vaX
            val rvy = (b.vy + b.omega * rbx) - vaY
            val vn = rvx * nx + rvy * ny
            if (vn < 0f) {
                val raCrossN = rax * ny - ray * nx
                val rbCrossN = rbx * ny - rby * nx
                val invMassSum = invM1 + invM2
                val denom = invMassSum + raCrossN * raCrossN * invI1 + rbCrossN * rbCrossN * invI2
                if (denom > 0f) {
                    val impactSpeed = (-vn) / density
                    val e = if (impactSpeed > 220f) RESTITUTION else 0f
                    val j = (-(1f + e) * vn) / denom
                    applyImpulse(a, b, rax, ray, rbx, rby, nx * j, ny * j)
                    if (impactSpeed > 900f) tick()

                    val tx = rvx - vn * nx
                    val ty = rvy - vn * ny
                    val tLen = hypot(tx, ty)
                    if (tLen > 0.001f) {
                        val tnx = tx / tLen
                        val tny = ty / tLen
                        val raCrossT = rax * tny - ray * tnx
                        val rbCrossT = rbx * tny - rby * tnx
                        val tDenom = invMassSum + raCrossT * raCrossT * invI1 + rbCrossT * rbCrossT * invI2
                        if (tDenom > 0f) {
                            val maxJt = j * FRICTION
                            val jt = ((-(rvx * tnx + rvy * tny)) / tDenom).coerceIn(-maxJt, maxJt)
                            applyImpulse(a, b, rax, ray, rbx, rby, tnx * jt, tny * jt)
                        }
                    }
                }
            }
            val invMassSum = invM1 + invM2
            if (invMassSum > 0f) {
                val corr = (max(pen - density * 0.5f, 0f) / invMassSum) * FRICTION
                if (a != null) {
                    a.x -= nx * corr * invM1
                    a.y -= ny * corr * invM1
                }
                b.x += nx * corr * invM2
                b.y += ny * corr * invM2
            }
        }

        private fun applyImpulse(a: Body?, b: Body, rax: Float, ray: Float, rbx: Float, rby: Float, jx: Float, jy: Float) {
            if (a != null) {
                a.vx -= a.invMass * jx
                a.vy -= a.invMass * jy
                a.omega -= (rax * jy - ray * jx) * a.invInertia
            }
            b.vx += b.invMass * jx
            b.vy += b.invMass * jy
            b.omega += (rbx * jy - rby * jx) * b.invInertia
        }

        private fun tick() {
            val now = SystemClock.uptimeMillis()
            if (now - lastHaptic < 70L) return
            lastHaptic = now
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    companion object {
        private const val TAG = "OriginHooks/ShakePhysics"
        private const val SHAKE_WINDOW_MS = 700L
        private const val MIN_PEAK_GAP_MS = 90L
        private const val SHAKE_PEAKS = 3
        private const val COOLDOWN_MS = 1200L
        private const val PX_PER_METER = 600f
        private const val SOLVER_ITERATIONS = 6
        private const val RESTITUTION = 0.28f
        private const val FRICTION = 0.45f
    }
}
