package com.originhooks.app.ui.miuix

import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.VietnameseStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.xposed.handlers.SettingsCaskAnimator
import com.originhooks.app.xposed.handlers.SettingsCaskConfig
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val CASK_SCOPE_GREEN = Color(0xFF2E9E5B)
private val CASK_SCOPE_WARN = Color(0xFFD97706)

private val CASK_PREVIEW_TITLES_VI = arrayOf(
    "Wi-Fi", "Bluetooth", "Mạng di động", "Màn hình & Độ sáng",
    "Âm thanh & Rung", "Thông báo & Thanh trạng thái", "Màn hình khóa & Hình nền", "Hiệu ứng động",
    "Pin & Hiệu suất", "RAM & Bộ nhớ", "Ứng dụng & Quyền", "Bảo mật & Riêng tư",
    "Vân tay & Khuôn mặt", "Phím tắt & Trợ năng", "Tùy chọn nhà phát triển", "Giới thiệu điện thoại",
)
private val CASK_PREVIEW_SUBS_VI = arrayOf(
    "Đã kết nối • 5GHz", "Đang bật", "5G • SIM 1", "120Hz • Tự động",
    "Chuông • Rung nhẹ", "Hiển thị tốc độ mạng", "Kiểu cửa sổ • Đồng hồ", "Mở khóa • Sạc pin",
    "87% • Cân bằng", "12 GB + 256 GB", "Quản lý ứng dụng", "Đã bảo vệ",
    "Vân tay trong màn hình", "Đa nhiệm thông minh", "Gỡ lỗi USB • Hoạt ảnh", "OriginOS • Android",
)
private val CASK_PREVIEW_TITLES_EN = arrayOf(
    "Wi-Fi", "Bluetooth", "Mobile Network", "Display & Brightness",
    "Sound & Vibration", "Notifications & Status Bar", "Lock Screen & Wallpaper", "Dynamic Effects",
    "Battery & Performance", "RAM & Storage", "Apps & Permissions", "Security & Privacy",
    "Fingerprint & Face", "Shortcuts & Accessibility", "Developer Options", "About Phone",
)
private val CASK_PREVIEW_SUBS_EN = arrayOf(
    "Connected • 5GHz", "On", "5G • SIM 1", "120Hz • Auto",
    "Ring • Light vibration", "Show network speed", "Window style • Clock", "Unlock • Charging",
    "87% • Balanced", "12 GB + 256 GB", "Manage apps", "Protected",
    "In-display fingerprint", "Smart multi-window", "USB debugging • Animation", "OriginOS • Android",
)
private val CASK_PREVIEW_COLORS = intArrayOf(
    0xFF3B82F6.toInt(), 0xFF2563EB.toInt(), 0xFF10B981.toInt(), 0xFFF59E0B.toInt(),
    0xFFEC4899.toInt(), 0xFFEF4444.toInt(), 0xFF8B5CF6.toInt(), 0xFF06B6D4.toInt(),
    0xFF22C55E.toInt(), 0xFF6366F1.toInt(), 0xFF0EA5E9.toInt(), 0xFF14B8A6.toInt(),
    0xFFA855F7.toInt(), 0xFFF97316.toInt(), 0xFF64748B.toInt(), 0xFF3B82F6.toInt(),
)

private class CaskPreviewHolder(
    var snapshot: SettingsCaskConfig.Snapshot,
    var isVi: Boolean,
    var onSurfaceArgb: Int,
    var summaryArgb: Int,
    var dividerArgb: Int,
    var listView: ListView? = null,
) {
    fun replay() {
        val lv = listView ?: return
        val snap = snapshot
        val down = SettingsCaskConfig.DIR_UP != snap.direction
        val stagger = maxOf(snap.staggerMs, 35)
        for (i in 0 until lv.childCount) {
            val child = lv.getChildAt(i) ?: continue
            SettingsCaskAnimator.animate(lv, child, down, i, i.toLong() * stagger, snap)
        }
    }
}

@Composable
private fun CaskSliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    BasicComponent {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.body1,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = valueText,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = range,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CaskOptionChip(
    label: String,
    selected: Boolean,
    centered: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    val bgColor = if (selected) {
        MiuixTheme.colorScheme.primary.copy(alpha = 0.22f)
    } else {
        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    }
    val borderColor = if (selected) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    }
    val textColor = if (selected) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onSurface
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(width = if (selected) 1.5.dp else 1.dp, color = borderColor, shape = shape)
            .clickable(onClick = onClick)
            .padding(horizontal = if (centered) 8.dp else 11.dp, vertical = 10.dp),
        contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start,
        )
    }
}

@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
fun SettingsCaskSettingsScreen(
    isFeatureEnabled: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onForceStop: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val isVi = strings === VietnameseStrings
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    val hasSettingsScope = remember(service) {
        HookPreferences.getGrantedScopes(service).contains(SettingsCaskConfig.PKG_SETTINGS)
    }

    val initSnap = remember { SettingsCaskConfig.readFromApp(context) }
    var style by remember { mutableStateOf(initSnap.style) }
    var durationMs by remember { mutableIntStateOf(initSnap.durationMs) }
    var intensity by remember { mutableIntStateOf(initSnap.intensity) }
    var curve by remember { mutableStateOf(initSnap.curve) }
    var direction by remember { mutableStateOf(initSnap.direction) }
    var fade by remember { mutableStateOf(initSnap.fade) }
    var allContainers by remember { mutableStateOf(initSnap.allContainers) }
    var alwaysAnimate by remember { mutableStateOf(initSnap.alwaysAnimate) }
    var staggerMs by remember { mutableIntStateOf(initSnap.staggerMs) }
    var replayToken by remember { mutableIntStateOf(0) }

    val currentSnapshot = remember(
        style, durationMs, intensity, curve, direction, fade, allContainers, alwaysAnimate, staggerMs,
    ) {
        SettingsCaskConfig.Snapshot(
            style, durationMs, intensity, curve, direction, fade, allContainers, alwaysAnimate, staggerMs,
        )
    }

    val onSurfaceArgb = MiuixTheme.colorScheme.onSurface.toArgb()
    val summaryArgb = MiuixTheme.colorScheme.onSurfaceVariantSummary.toArgb()
    val dividerArgb = MiuixTheme.colorScheme.dividerLine.toArgb()

    val previewHolder = remember {
        CaskPreviewHolder(currentSnapshot, isVi, onSurfaceArgb, summaryArgb, dividerArgb)
    }
    previewHolder.snapshot = currentSnapshot
    previewHolder.isVi = isVi
    previewHolder.onSurfaceArgb = onSurfaceArgb
    previewHolder.summaryArgb = summaryArgb
    previewHolder.dividerArgb = dividerArgb

    fun persist(snap: SettingsCaskConfig.Snapshot, triggerReplay: Boolean = false) {
        SettingsCaskConfig.writeFromApp(context, snap)
        previewHolder.snapshot = snap
        if (triggerReplay) {
            replayToken++
        }
    }

    LaunchedEffect(replayToken) {
        if (replayToken > 0) {
            previewHolder.replay()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            previewHolder.listView = null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = strings.featSettingsCaskTitle,
                color = originTopBarColor(),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
                        Icon(AppIcons.Back, contentDescription = strings.back)
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            // ---- Master Switch + Scope ----
            item {
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SwitchPreference(
                        title = strings.featSettingsCaskTitle,
                        summary = strings.featSettingsCaskDesc,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BasicComponent(
                        title = SettingsCaskConfig.PKG_SETTINGS,
                        endActions = {
                            Text(
                                text = if (hasSettingsScope) strings.sysUiScopeGranted else strings.sysUiScopeMissing,
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.Medium,
                                color = if (hasSettingsScope) CASK_SCOPE_GREEN else CASK_SCOPE_WARN,
                            )
                        },
                    )
                }
            }

            // ---- Live Interactive Preview ----
            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(
                    text = if (isVi) {
                        "Xem thử trực tiếp (Vuốt khung bên dưới)"
                    } else {
                        "Live Preview (Swipe Below)"
                    },
                )
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${SettingsCaskConfig.styleLabel(style, isVi)} • ${durationMs}ms • $intensity%",
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (isVi) {
                                        "Thử vuốt lên / xuống để kiểm tra độ mượt"
                                    } else {
                                        "Swipe up / down to test feel"
                                    },
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.2f))
                                    .clickable { previewHolder.replay() }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = if (isVi) "Chạy thử" else "Replay",
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        AndroidView(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(176.dp),
                            factory = { ctx ->
                                val d = ctx.resources.displayMetrics.density
                                fun dp(v: Float): Int = (v * d).roundToInt()

                                ListView(ctx).apply {
                                    setBackgroundColor(AndroidColor.TRANSPARENT)
                                    cacheColorHint = AndroidColor.TRANSPARENT
                                    divider = ColorDrawable(previewHolder.dividerArgb)
                                    dividerHeight = maxOf(1, (d * 0.6f).roundToInt())
                                    isVerticalScrollBarEnabled = false
                                    setOnTouchListener { v, event ->
                                        when (event.actionMasked) {
                                            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE ->
                                                v.parent?.requestDisallowInterceptTouchEvent(true)
                                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                                                v.parent?.requestDisallowInterceptTouchEvent(false)
                                        }
                                        false
                                    }
                                    adapter = object : BaseAdapter() {
                                        override fun getCount(): Int = CASK_PREVIEW_TITLES_VI.size
                                        override fun getItem(pos: Int): Any =
                                            if (previewHolder.isVi) CASK_PREVIEW_TITLES_VI[pos] else CASK_PREVIEW_TITLES_EN[pos]
                                        override fun getItemId(pos: Int): Long = pos.toLong()
                                        override fun getView(pos: Int, convertView: View?, parent: ViewGroup?): View {
                                            val row: LinearLayout
                                            val icon: TextView
                                            val t1: TextView
                                            val t2: TextView
                                            val arrow: TextView
                                            if (convertView is LinearLayout && convertView.childCount >= 3) {
                                                row = convertView
                                                icon = row.getChildAt(0) as TextView
                                                val col = row.getChildAt(1) as LinearLayout
                                                t1 = col.getChildAt(0) as TextView
                                                t2 = col.getChildAt(1) as TextView
                                                arrow = row.getChildAt(2) as TextView
                                            } else {
                                                row = LinearLayout(ctx).apply {
                                                    orientation = LinearLayout.HORIZONTAL
                                                    gravity = Gravity.CENTER_VERTICAL
                                                    setPadding(dp(4f), dp(8f), dp(4f), dp(8f))
                                                }
                                                icon = TextView(ctx).apply {
                                                    gravity = Gravity.CENTER
                                                    setTextColor(AndroidColor.WHITE)
                                                    textSize = 12f
                                                    typeface = Typeface.DEFAULT_BOLD
                                                    layoutParams = LinearLayout.LayoutParams(dp(32f), dp(32f)).apply {
                                                        rightMargin = dp(12f)
                                                    }
                                                }
                                                val col = LinearLayout(ctx).apply {
                                                    orientation = LinearLayout.VERTICAL
                                                    layoutParams = LinearLayout.LayoutParams(
                                                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
                                                    )
                                                }
                                                t1 = TextView(ctx).apply {
                                                    textSize = 14f
                                                    typeface = Typeface.DEFAULT_BOLD
                                                }
                                                t2 = TextView(ctx).apply {
                                                    textSize = 11.5f
                                                }
                                                col.addView(t1)
                                                col.addView(t2)
                                                arrow = TextView(ctx).apply {
                                                    text = "›"
                                                    textSize = 18f
                                                }
                                                row.addView(icon)
                                                row.addView(col)
                                                row.addView(arrow)
                                            }
                                            SettingsCaskAnimator.reset(row)
                                            val titles = if (previewHolder.isVi) CASK_PREVIEW_TITLES_VI else CASK_PREVIEW_TITLES_EN
                                            val subs = if (previewHolder.isVi) CASK_PREVIEW_SUBS_VI else CASK_PREVIEW_SUBS_EN
                                            val title = titles[pos % titles.size]
                                            icon.text = title.substring(0, 1)
                                            icon.background = GradientDrawable().apply {
                                                setColor(CASK_PREVIEW_COLORS[pos % CASK_PREVIEW_COLORS.size])
                                                cornerRadius = dp(10f).toFloat()
                                            }
                                            t1.text = title
                                            t1.setTextColor(previewHolder.onSurfaceArgb)
                                            t2.text = subs[pos % subs.size]
                                            t2.setTextColor(previewHolder.summaryArgb)
                                            arrow.setTextColor(previewHolder.summaryArgb)
                                            return row
                                        }
                                    }

                                    val prevWindow = intArrayOf(-1, -1)
                                    setOnScrollListener(object : AbsListView.OnScrollListener {
                                        override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) = Unit
                                        override fun onScroll(
                                            view: AbsListView?,
                                            firstVisibleItem: Int,
                                            visibleItemCount: Int,
                                            totalItemCount: Int,
                                        ) {
                                            if (view == null || visibleItemCount <= 0) return
                                            val lastVisibleItem = firstVisibleItem + visibleItemCount - 1
                                            if (prevWindow[0] < 0) {
                                                prevWindow[0] = firstVisibleItem
                                                prevWindow[1] = lastVisibleItem
                                                return
                                            }
                                            val snap = previewHolder.snapshot
                                            if (lastVisibleItem > prevWindow[1]) {
                                                val start = maxOf(firstVisibleItem, prevWindow[1] + 1)
                                                var b = 0
                                                for (idx in start..lastVisibleItem) {
                                                    val c = view.getChildAt(idx - firstVisibleItem)
                                                    if (c != null) {
                                                        SettingsCaskAnimator.animate(
                                                            view, c, true, idx, b.toLong() * snap.staggerMs, snap,
                                                        )
                                                        b++
                                                    }
                                                }
                                            }
                                            if (firstVisibleItem < prevWindow[0]) {
                                                val end = minOf(lastVisibleItem, prevWindow[0] - 1)
                                                var b = 0
                                                for (idx in end downTo firstVisibleItem) {
                                                    val c = view.getChildAt(idx - firstVisibleItem)
                                                    if (c != null) {
                                                        SettingsCaskAnimator.animate(
                                                            view, c, false, idx, b.toLong() * snap.staggerMs, snap,
                                                        )
                                                        b++
                                                    }
                                                }
                                            }
                                            prevWindow[0] = firstVisibleItem
                                            prevWindow[1] = lastVisibleItem
                                        }
                                    })

                                    previewHolder.listView = this
                                    postDelayed({ previewHolder.replay() }, 140L)
                                }
                            },
                            update = { lv ->
                                previewHolder.listView = lv
                                lv.divider = ColorDrawable(dividerArgb)
                                (lv.adapter as? BaseAdapter)?.notifyDataSetChanged()
                            },
                        )
                    }
                }
            }

            // ---- 14 Styles ----
            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = if (isVi) "Kiểu hiệu ứng (14 kiểu)" else "Animation Style (14 Styles)")
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val ids = SettingsCaskConfig.ALL_STYLE_IDS
                        val names = if (isVi) SettingsCaskConfig.STYLE_NAMES_VI else SettingsCaskConfig.STYLE_NAMES_EN
                        for (rowStart in ids.indices step 2) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for (col in 0..1) {
                                    val idx = rowStart + col
                                    if (idx < ids.size) {
                                        val id = ids[idx]
                                        CaskOptionChip(
                                            label = "${idx + 1}. ${names[idx]}",
                                            selected = style == id,
                                            centered = false,
                                            onClick = {
                                                style = id
                                                persist(
                                                    SettingsCaskConfig.Snapshot(
                                                        id, durationMs, intensity, curve, direction,
                                                        fade, allContainers, alwaysAnimate, staggerMs,
                                                    ),
                                                    triggerReplay = true,
                                                )
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ---- Speed & Intensity ----
            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = if (isVi) "Tinh chỉnh tốc độ & độ mạnh" else "Speed & Intensity")
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    CaskSliderRow(
                        title = if (isVi) "Thời lượng hiệu ứng" else "Animation Duration",
                        valueText = "$durationMs ms",
                        value = durationMs.toFloat(),
                        range = 150f..800f,
                        onValueChange = { raw ->
                            val v = ((raw / 10f).roundToInt() * 10).coerceIn(150, 800)
                            if (v != durationMs) {
                                durationMs = v
                                persist(
                                    SettingsCaskConfig.Snapshot(
                                        style, v, intensity, curve, direction,
                                        fade, allContainers, alwaysAnimate, staggerMs,
                                    ),
                                )
                            }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    CaskSliderRow(
                        title = if (isVi) "Độ mạnh hiệu ứng" else "Effect Intensity",
                        valueText = "$intensity%",
                        value = intensity.toFloat(),
                        range = 30f..150f,
                        onValueChange = { raw ->
                            val v = ((raw / 5f).roundToInt() * 5).coerceIn(30, 150)
                            if (v != intensity) {
                                intensity = v
                                persist(
                                    SettingsCaskConfig.Snapshot(
                                        style, durationMs, v, curve, direction,
                                        fade, allContainers, alwaysAnimate, staggerMs,
                                    ),
                                )
                            }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    CaskSliderRow(
                        title = if (isVi) "Độ trễ nối đuôi (Stagger)" else "Cascade Stagger Delay",
                        valueText = "$staggerMs ms",
                        value = staggerMs.toFloat(),
                        range = 0f..60f,
                        onValueChange = { raw ->
                            val v = ((raw / 5f).roundToInt() * 5).coerceIn(0, 60)
                            if (v != staggerMs) {
                                staggerMs = v
                                persist(
                                    SettingsCaskConfig.Snapshot(
                                        style, durationMs, intensity, curve, direction,
                                        fade, allContainers, alwaysAnimate, v,
                                    ),
                                )
                            }
                        },
                    )
                }
            }

            // ---- Motion Curve & Direction ----
            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = if (isVi) "Đường cong chuyển động & Hướng vuốt" else "Motion Curve & Direction")
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val curveIds = SettingsCaskConfig.ALL_CURVE_IDS
                        val curveNames = if (isVi) SettingsCaskConfig.CURVE_NAMES_VI else SettingsCaskConfig.CURVE_NAMES_EN
                        for (rowStart in curveIds.indices step 3) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for (col in 0..2) {
                                    val idx = rowStart + col
                                    if (idx < curveIds.size) {
                                        val id = curveIds[idx]
                                        CaskOptionChip(
                                            label = curveNames[idx],
                                            selected = curve == id,
                                            centered = true,
                                            onClick = {
                                                curve = id
                                                persist(
                                                    SettingsCaskConfig.Snapshot(
                                                        style, durationMs, intensity, id, direction,
                                                        fade, allContainers, alwaysAnimate, staggerMs,
                                                    ),
                                                    triggerReplay = true,
                                                )
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                        val dirIds = SettingsCaskConfig.ALL_DIR_IDS
                        val dirNames = if (isVi) SettingsCaskConfig.DIR_NAMES_VI else SettingsCaskConfig.DIR_NAMES_EN
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (idx in dirIds.indices) {
                                val id = dirIds[idx]
                                CaskOptionChip(
                                    label = dirNames[idx],
                                    selected = direction == id,
                                    centered = true,
                                    onClick = {
                                        direction = id
                                        persist(
                                            SettingsCaskConfig.Snapshot(
                                                style, durationMs, intensity, curve, id,
                                                fade, allContainers, alwaysAnimate, staggerMs,
                                            ),
                                            triggerReplay = true,
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            // ---- Scope & Behavior ----
            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = if (isVi) "Phạm vi & Hành vi" else "Scope & Behavior")
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SwitchPreference(
                        title = if (isVi) "Kết hợp mờ dần (Fade-in)" else "Fade-in Opacity",
                        summary = if (isVi) "Mục mới hiện ra từ mờ sang rõ" else "Fade items smoothly while animating",
                        checked = fade,
                        onCheckedChange = { checked ->
                            fade = checked
                            persist(
                                SettingsCaskConfig.Snapshot(
                                    style, durationMs, intensity, curve, direction,
                                    checked, allContainers, alwaysAnimate, staggerMs,
                                ),
                                triggerReplay = true,
                            )
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = if (isVi) "Hoạt động ở mọi trang Cài đặt" else "All Settings Sub-Pages",
                        summary = if (isVi) {
                            "Bật cho cả trang ScrollView & NestedScrollView (Màn hình, Âm thanh, Giới thiệu...)"
                        } else {
                            "Animate ScrollView / NestedScrollView pages in addition to ListView & RecyclerView"
                        },
                        checked = allContainers,
                        onCheckedChange = { checked ->
                            allContainers = checked
                            persist(
                                SettingsCaskConfig.Snapshot(
                                    style, durationMs, intensity, curve, direction,
                                    fade, checked, alwaysAnimate, staggerMs,
                                ),
                            )
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = if (isVi) "Chạy lại khi vuốt ngược" else "Re-animate on Scroll Back",
                        summary = if (isVi) {
                            "Tắt nếu chỉ muốn mỗi dòng chạy hiệu ứng 1 lần"
                        } else {
                            "Disable to animate each row only once"
                        },
                        checked = alwaysAnimate,
                        onCheckedChange = { checked ->
                            alwaysAnimate = checked
                            persist(
                                SettingsCaskConfig.Snapshot(
                                    style, durationMs, intensity, curve, direction,
                                    fade, allContainers, checked, staggerMs,
                                ),
                            )
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        TextButton(
                            text = if (isVi) "Khôi phục thông số mặc định" else "Reset to Defaults",
                            onClick = {
                                val def = SettingsCaskConfig.Snapshot.defaults()
                                style = def.style
                                durationMs = def.durationMs
                                intensity = def.intensity
                                curve = def.curve
                                direction = def.direction
                                fade = def.fade
                                allContainers = def.allContainers
                                alwaysAnimate = def.alwaysAnimate
                                staggerMs = def.staggerMs
                                persist(def, triggerReplay = true)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // ---- LSPosed Scope Tip ----
            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = if (isVi) "Ghi chú phạm vi LSPosed" else "LSPosed Scope Tip")
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text(
                        text = if (isVi) {
                            "Bắt buộc tích «Cài đặt (com.android.settings)». Nếu muốn hiệu ứng chạy luôn ở các trang mở sang app riêng như Pin (com.iqoo.powersaving), Quyền (com.vivo.permissionmanager), Hiệu ứng động (com.vivo.nightpearl), Trợ năng (com.vivo.accessibility), iManager (com.iqoo.secure) thì tích thêm chúng trong LSPosed."
                        } else {
                            "Enable Settings (com.android.settings). You can also tick Vivo companion apps (com.iqoo.powersaving, com.vivo.permissionmanager, com.vivo.nightpearl, com.vivo.accessibility, com.iqoo.secure) in LSPosed scope."
                        },
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
            }

            // ---- Force Stop Settings Button ----
            item {
                Spacer(modifier = Modifier.height(16.dp))
                TextButton(
                    text = if (isVi) "Buộc dừng Cài đặt (com.android.settings)" else "Force Stop Settings",
                    onClick = { onForceStop(listOf(SettingsCaskConfig.PKG_SETTINGS)) },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                )
            }
        }
    }
}
