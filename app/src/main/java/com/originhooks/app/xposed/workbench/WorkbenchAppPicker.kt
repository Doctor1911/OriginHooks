package com.originhooks.app.xposed.workbench

import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.text.Collator
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Fallback searchable app picker dialog inside Atom Workbench when
 * straight-screen launcher lacks LauncherSubWindowService.
 * Ported from FuckWB v2.1.6 WorkbenchAppPicker.
 */
internal object WorkbenchAppPicker {
    private const val TAG = "OriginHooks.WB.Picker"
    private const val UI = "com.android.wm.shell.vivomultitask.vivomultitaskui.VivoMultiTaskUiModel"
    private const val COORD = "com.android.wm.shell.vivomultitask.VivoMultiTaskCoordinator"

    private val main = Handler(Looper.getMainLooper())
    private val generation = AtomicLong(0L)

    @Volatile
    private var active: Session? = null

    data class Entry(
        val component: ComponentName,
        val label: String,
        val icon: Drawable?,
    )

    fun install(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        WorkbenchClassWatch.watch(module, classLoader, UI) { m, cls ->
            runCatching {
                val intT = Int::class.javaPrimitiveType!!
                val startSub = cls.getDeclaredMethod("startLauncherSubWindow", intT, intT, intT)
                startSub.isAccessible = true
                m.hook(startSub).intercept { chain ->
                    if (!WorkbenchGates.isLayoutActive(prefsProvider)) return@intercept chain.proceed()
                    val self = chain.thisObject ?: return@intercept chain.proceed()
                    val shouldFallback = runCatching {
                        val ctx = field(cls, "mContext").get(self) as Context
                        val launcherSvc = field(cls, "mLauncherService").get(self)
                        if (launcherSvc != null) return@runCatching false
                        val isFos15 = runCatching {
                            Class.forName("com.vivo.multitask.VivoMultiTaskConstants", false, classLoader)
                                .getMethod("isFos15").invoke(null) == true
                        }.getOrDefault(false)
                        val launcherPkg = if (isFos15) "com.android.launcher3" else "com.bbk.launcher2"
                        val resolved = ctx.packageManager.resolveService(
                            Intent().setComponent(ComponentName(launcherPkg, "com.bbk.launcher2.subwindow.LauncherSubWindowService")),
                            0,
                        )
                        resolved == null
                    }.getOrDefault(false)

                    if (!shouldFallback) return@intercept chain.proceed()
                    runCatching { field(cls, "isTaskButtonClick").setBoolean(self, false) }
                    runCatching { field(cls, "isMainTaskBarClick").setBoolean(self, false) }
                    val gen = generation.get()
                    main.post {
                        if (gen == generation.get()) {
                            open(self, classLoader)
                        }
                    }
                    null
                }

                for (name in listOf("releaseAppWindowUi", "onUserSwitched", "onDisplayChange")) {
                    cls.declaredMethods.filter { it.name == name }.forEach { method ->
                        method.isAccessible = true
                        m.hook(method).intercept { chain ->
                            closeForModel(chain.thisObject)
                            chain.proceed()
                        }
                    }
                }
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "App picker hook skipped: ${err.message}")
            }
        }

        WorkbenchClassWatch.watch(module, classLoader, COORD) { m, cls ->
            val closeMethods = setOf("reset", "onExitVivoMultiTaskFinished", "onDisplayConfigurationChanged")
            cls.declaredMethods.filter { it.name in closeMethods }.forEach { method ->
                method.isAccessible = true
                m.hook(method).intercept { chain ->
                    val self = chain.thisObject
                    generation.incrementAndGet()
                    onMain {
                        val cur = active
                        if (cur != null && cur.coordinator === self) {
                            cur.close()
                        }
                    }
                    chain.proceed()
                }
            }
        }
    }

    private fun closeForModel(modelObj: Any?) {
        generation.incrementAndGet()
        onMain {
            val cur = active
            if (cur != null && cur.model === modelObj) {
                cur.close()
            }
        }
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            main.post(block)
        }
    }

    private fun open(modelObj: Any, classLoader: ClassLoader) {
        val cur = active
        if (cur != null && cur.model === modelObj && !cur.closed.get()) return
        cur?.close()

        runCatching {
            val coord = modelObj.javaClass.getMethod("getVivoMultiTaskCoordinator").invoke(modelObj)!!
            val ctx = field(modelObj.javaClass, "mContext").get(modelObj) as Context
            val reason = unavailableReason(coord, ctx)
            if (reason != null) {
                Toast.makeText(ctx, reason, Toast.LENGTH_SHORT).show()
                return
            }
            val rootInfo = coord.javaClass.getMethod("getMultiRootTaskInfo").invoke(coord)!!
            val rootId = field(rootInfo.javaClass, "taskId").getInt(rootInfo)
            val userId = field(rootInfo.javaClass, "userId").getInt(rootInfo)
            val userHandleCls = Class.forName("android.os.UserHandle")
            val uhCtor = userHandleCls.getDeclaredConstructor(Int::class.javaPrimitiveType).apply { isAccessible = true }
            val userCtx = Context::class.java.getMethod(
                "createContextAsUser",
                userHandleCls,
                Int::class.javaPrimitiveType,
            ).invoke(ctx, uhCtor.newInstance(userId), 0) as Context

            val session = Session(modelObj, coord, userCtx, classLoader, rootId, userId)
            active = session
            session.show()
        }.onFailure { err ->
            Log.e(TAG, "Failed opening workbench app picker", err)
            active?.takeIf { it.model === modelObj }?.close()
        }
    }

    internal fun unavailableReason(coord: Any, ctx: Context): String? {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm != null && !pm.isInteractive) return loc("Màn hình đang tắt", "Screen is off", "Экран выключен", "屏幕已关闭")
        val km = ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km != null && km.isKeyguardLocked) return loc("Hãy mở khóa màn hình", "Unlock screen first", "Сначала разблокируйте экран", "请先解锁屏幕")
        val cls = coord.javaClass
        if (cls.getMethod("isVivoMultiTaskActive").invoke(coord) != true) {
            return loc("Bàn làm việc đã đóng", "Workbench exited", "Рабочая область закрыта", "工作台已退出")
        }
        val busy = listOf("isInPendingTransition", "isInPendingAddAnimation", "isInSwitchLayoutAnimation").any { m ->
            runCatching { cls.getMethod(m).invoke(coord) == true }.getOrDefault(false)
        }
        if (busy) {
            return loc("Đợi hoạt ảnh hoàn tất", "Wait for workbench animation", "Дождитесь завершения анимации", "请等待工作台动画完成")
        }
        val list = cls.getMethod("getVivoMultiTaskStatesList").invoke(coord) as List<*>
        if (list.size >= 5) {
            return loc("Tối đa 5 ứng dụng trong Bàn làm việc", "Maximum 5 apps in Workbench", "Максимум 5 приложений", "工作台最多容纳五个应用")
        }
        return null
    }

    internal fun field(cls: Class<*>, name: String): Field {
        var cur: Class<*>? = cls
        while (cur != null) {
            try {
                return cur.getDeclaredField(name).apply { isAccessible = true }
            } catch (_: NoSuchFieldException) {
                cur = cur.superclass
            }
        }
        throw NoSuchFieldException("${cls.name}.$name")
    }

    private fun loc(vi: String, en: String, ru: String, zh: String): String =
        when (Locale.getDefault().language.lowercase(Locale.ROOT)) {
            "vi" -> vi
            "ru" -> ru
            "zh" -> zh
            else -> en
        }

    private class Session(
        val model: Any,
        val coordinator: Any,
        val ctx: Context,
        val loader: ClassLoader,
        val rootId: Int,
        val userId: Int,
    ) {
        val closed = AtomicBoolean(false)
        private val worker = Executors.newSingleThreadExecutor()
        private val themed = ContextThemeWrapper(ctx, android.R.style.Theme_DeviceDefault_DayNight)
        private var entries: List<Entry> = emptyList()
        private var shown: List<Entry> = emptyList()
        private var adapter: BaseAdapter? = null
        private var search: EditText? = null
        private var empty: TextView? = null
        private var dialog: AlertDialog? = null
        private var receiverRegistered = false
        private var selected = false

        private val screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                generation.incrementAndGet()
                onMain { close() }
            }
        }

        private fun dp(v: Int): Int = (v * ctx.resources.displayMetrics.density + 0.5f).toInt()

        fun show() {
            ctx.registerReceiver(screenReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true

            val root = LinearLayout(themed).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(4), dp(12), dp(8))
            }

            val searchBox = EditText(themed).apply {
                isSingleLine = true
                hint = loc("Tìm ứng dụng...", "Search apps...", "Поиск приложений...", "搜索应用")
            }
            search = searchBox
            root.addView(searchBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

            val emptyView = TextView(themed).apply {
                text = loc("Đang tải danh sách ứng dụng...", "Loading apps...", "Загрузка приложений...", "正在读取应用")
                gravity = Gravity.CENTER
            }
            empty = emptyView
            root.addView(emptyView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))

            val maxHeight = minOf(dp(460), maxOf(1, ctx.resources.displayMetrics.heightPixels - dp(48)))
            val listHeight = maxOf(dp(80), maxHeight - dp(176))
            val listView = ListView(themed).apply {
                dividerHeight = 0
                setEmptyView(emptyView)
            }
            root.addView(listView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, listHeight))

            val listAdapter = object : BaseAdapter() {
                override fun getCount(): Int = shown.size
                override fun getItem(position: Int): Entry = shown[position]
                override fun getItemId(position: Int): Long = position.toLong()
                override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                    val row = (convertView as? LinearLayout) ?: LinearLayout(themed).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(8), dp(8), dp(8), dp(8))
                        addView(ImageView(themed), LinearLayout.LayoutParams(dp(36), dp(36)))
                        val tv = TextView(themed).apply {
                            textSize = 15f
                            setPadding(dp(12), 0, 0, 0)
                            maxLines = 2
                        }
                        addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    }
                    val entry = shown[position]
                    (row.getChildAt(0) as ImageView).setImageDrawable(entry.icon)
                    (row.getChildAt(1) as TextView).text = entry.label
                    row.contentDescription = entry.label
                    return row
                }
            }
            adapter = listAdapter
            listView.adapter = listAdapter

            listView.setOnItemClickListener { _, _, position, _ ->
                if (selected || closed.get()) return@setOnItemClickListener
                val entry = shown.getOrNull(position) ?: return@setOnItemClickListener
                val reason = unavailableReason(coordinator, ctx)
                if (reason != null) {
                    Toast.makeText(ctx, reason, Toast.LENGTH_SHORT).show()
                    return@setOnItemClickListener
                }
                selected = true
                val exec = field(model.javaClass, "mMainExecutor").get(model) as Executor
                val gen = generation.get()
                exec.execute {
                    runCatching {
                        require(gen == generation.get())
                        launchEntry(entry)
                    }.onFailure { err ->
                        Log.e(TAG, "Failed adding app ${entry.component}", err)
                        main.post {
                            Toast.makeText(
                                ctx,
                                loc("Không thể thêm ứng dụng", "Failed to add app", "Не удалось добавить приложение", "添加失败"),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                }
                close()
            }

            searchBox.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun afterTextChanged(s: Editable?) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = filter()
            })

            val dlg = AlertDialog.Builder(themed)
                .setTitle(loc("Thêm ứng dụng", "Add App", "Добавить приложение", "添加应用"))
                .setView(root)
                .setNegativeButton(loc("Hủy", "Cancel", "Отмена", "取消"), null)
                .create()
            dialog = dlg
            dlg.setOnDismissListener { close() }
            dlg.window?.apply {
                @Suppress("DEPRECATION")
                setType(WindowManager.LayoutParams.TYPE_SYSTEM_DIALOG)
                setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }
            dlg.show()
            val maxW = minOf(maxOf(1, ctx.resources.displayMetrics.widthPixels - dp(32)), dp(400))
            dlg.window?.setLayout(maxW, maxHeight)

            worker.execute { loadApps() }
        }

        private fun loadApps() {
            runCatching {
                val pm = ctx.packageManager
                val resolved = pm.queryIntentActivities(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                    0,
                )
                val seen = HashSet<ComponentName>()
                val list = ArrayList<Entry>(resolved.size)
                for (ri in resolved) {
                    if (closed.get()) return
                    val ai = ri.activityInfo ?: continue
                    if (!ai.enabled || !ai.exported || !ai.applicationInfo.enabled) continue
                    val comp = ComponentName(ai.packageName, ai.name)
                    if (!seen.add(comp)) continue
                    val label = ri.loadLabel(pm)?.toString().orEmpty().ifBlank { ai.packageName }
                    val icon = runCatching { ri.loadIcon(pm) }.getOrNull()
                    list.add(Entry(comp, label, icon))
                }
                val collator = Collator.getInstance()
                list.sortWith { a, b -> collator.compare(a.label, b.label) }
                main.post {
                    if (closed.get()) return@post
                    entries = list
                    empty?.text = loc("Không tìm thấy ứng dụng", "No matching apps", "Приложения не найдены", "没有匹配的应用")
                    filter()
                }
            }.onFailure {
                main.post {
                    if (!closed.get()) {
                        empty?.text = loc("Lỗi đọc danh sách ứng dụng", "Failed loading apps", "Ошибка загрузки", "读取失败，请重试")
                    }
                }
            }
        }

        private fun filter() {
            val q = search?.text?.toString()?.trim().orEmpty()
            shown = if (q.isEmpty()) {
                entries
            } else {
                entries.filter {
                    it.label.contains(q, ignoreCase = true) ||
                        it.component.packageName.contains(q, ignoreCase = true)
                }
            }
            adapter?.notifyDataSetChanged()
        }

        private fun launchEntry(entry: Entry) {
            val reason = unavailableReason(coordinator, ctx)
            require(reason == null) { reason ?: "Unavailable" }
            val rootInfo = coordinator.javaClass.getMethod("getMultiRootTaskInfo").invoke(coordinator)!!
            require(field(rootInfo.javaClass, "taskId").getInt(rootInfo) == rootId)
            require(field(rootInfo.javaClass, "userId").getInt(rootInfo) == userId)
            val ai = ctx.packageManager.getActivityInfo(entry.component, 0)
            require(ai.enabled && ai.exported && ai.applicationInfo.enabled)

            val wctCls = Class.forName("android.window.WindowContainerTransaction", false, loader)
            val wct = wctCls.getDeclaredConstructor().newInstance()
            Class.forName("com.android.wm.shell.vivomultitask.utils.VivoMultiTaskHelper", false, loader)
                .getMethod(
                    "startComponent",
                    wctCls,
                    Context::class.java,
                    rootInfo.javaClass,
                    ComponentName::class.java,
                    Boolean::class.javaPrimitiveType,
                )
                .invoke(null, wct, ctx, rootInfo, entry.component, true)

            val transitions = field(coordinator.javaClass, "mVivoMultiTaskTransitions").get(coordinator)!!
            val handlerCls = Class.forName("com.android.wm.shell.transition.Transitions\$TransitionHandler", false, loader)
            val intT = Int::class.javaPrimitiveType!!
            val startAdd = transitions.javaClass.getDeclaredMethod(
                "startAddTransition",
                intT,
                wctCls,
                handlerCls,
                intT,
                intT,
            ).apply { isAccessible = true }
            startAdd.invoke(transitions, 1, wct, coordinator, 1, 1)
        }

        fun close() {
            if (!closed.compareAndSet(false, true)) return
            worker.shutdownNow()
            if (receiverRegistered) {
                runCatching { ctx.unregisterReceiver(screenReceiver) }
                receiverRegistered = false
            }
            dialog?.let { d -> if (d.isShowing) runCatching { d.dismiss() } }
            dialog = null
            if (active === this) active = null
        }
    }
}
