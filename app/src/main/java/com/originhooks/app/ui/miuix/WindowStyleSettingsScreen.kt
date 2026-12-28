package com.originhooks.app.ui.miuix

import android.content.Context
import android.widget.Toast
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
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
import com.originhooks.app.xposed.handlers.WindowStyleConfig
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val WS_SCOPE_GREEN = Color(0xFF2E9E5B)
private val WS_SCOPE_WARN = Color(0xFFD97706)

private fun isPkgInstalled(context: Context, pkg: String): Boolean =
    runCatching { context.packageManager.getPackageInfo(pkg, 0) != null }.getOrDefault(false)

@Composable
private fun WindowStyleScopeRow(label: String, granted: Boolean, optional: Boolean = false) {
    val strings = LocalAppStrings.current
    val isVi = strings === VietnameseStrings
    val statusText = when {
        granted -> strings.sysUiScopeGranted
        optional -> if (isVi) "Tùy chọn (chưa bật)" else "Optional (not granted)"
        else -> strings.sysUiScopeMissing
    }
    val statusColor = when {
        granted -> WS_SCOPE_GREEN
        optional -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        else -> WS_SCOPE_WARN
    }
    BasicComponent(
        title = label,
        endActions = {
            Text(
                text = statusText,
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
                color = statusColor,
            )
        },
    )
}

@Composable
private fun WindowStyleSliderRow(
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
private fun WindowStyleEffectChip(
    label: String,
    selected: Boolean,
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
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MiuixTheme.textStyles.body2,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Text(
                    text = "✓",
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
    }
}

@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
fun WindowStyleSettingsScreen(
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

    val grantedScopes = remember(service) { HookPreferences.getGrantedScopes(service) }
    val hasLauncherScope = grantedScopes.contains(FeatureRegistry.PKG_BBK_LAUNCHER)
    val hasSystemUiScope = grantedScopes.contains(FeatureRegistry.PKG_SYSTEMUI)
    val hasMoodCubeScope = grantedScopes.contains(FeatureRegistry.PKG_VIVO_MOODCUBE)
    val hasMoodCubeApp = remember(context) { isPkgInstalled(context, WindowStyleConfig.PKG_MOODCUBE) }

    var effectMask by remember { mutableIntStateOf(WindowStyleConfig.readAppEffectMask(context)) }
    var launcherEnabled by remember {
        mutableStateOf(WindowStyleConfig.readAppBool(context, WindowStyleConfig.KEY_WS_LAUNCHER_ENABLED, true))
    }
    var lockscreenEnabled by remember {
        mutableStateOf(WindowStyleConfig.readAppBool(context, WindowStyleConfig.KEY_WS_LOCKSCREEN_ENABLED, true))
    }
    var shadeEnabled by remember {
        mutableStateOf(WindowStyleConfig.readAppBool(context, WindowStyleConfig.KEY_WS_SHADE_ENABLED, true))
    }
    var touchFxEnabled by remember {
        mutableStateOf(WindowStyleConfig.readAppBool(context, WindowStyleConfig.KEY_WS_LOCKSCREEN_TOUCH, true))
    }
    var hideOnBouncer by remember {
        mutableStateOf(WindowStyleConfig.readAppBool(context, WindowStyleConfig.KEY_WS_LOCKSCREEN_HIDE_BOUNCER, true))
    }
    var overlayAlpha by remember {
        mutableIntStateOf(
            WindowStyleConfig.readAppInt(context, WindowStyleConfig.KEY_WS_LOCKSCREEN_ALPHA, 100).coerceIn(40, 100),
        )
    }
    var snowAccumulate by remember {
        mutableStateOf(WindowStyleConfig.readAppBool(context, WindowStyleConfig.KEY_WS_SNOW_ACCUMULATE, true))
    }
    var snowBrush by remember {
        mutableStateOf(WindowStyleConfig.readAppBool(context, WindowStyleConfig.KEY_WS_SNOW_BRUSH, true))
    }
    var snowFrost by remember {
        mutableStateOf(WindowStyleConfig.readAppBool(context, WindowStyleConfig.KEY_WS_SNOW_FROST, true))
    }
    var snowDepthDp by remember {
        mutableIntStateOf(
            WindowStyleConfig.readAppInt(context, WindowStyleConfig.KEY_WS_SNOW_DEPTH, 22).coerceIn(10, 34),
        )
    }

    val activeCount = Integer.bitCount(effectMask and WindowStyleConfig.ALL_MASK)

    Scaffold(
        topBar = {
            TopAppBar(
                title = strings.featWindowStyleTitle,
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
            // ---- Master Switch + Scope Status ----
            item {
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SwitchPreference(
                        title = strings.featWindowStyleTitle,
                        summary = strings.featWindowStyleDesc,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    WindowStyleScopeRow(FeatureRegistry.PKG_BBK_LAUNCHER, hasLauncherScope)
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    WindowStyleScopeRow(FeatureRegistry.PKG_SYSTEMUI, hasSystemUiScope)
                    if (hasMoodCubeApp) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        WindowStyleScopeRow(FeatureRegistry.PKG_VIVO_MOODCUBE, hasMoodCubeScope, optional = true)
                    }
                }
            }

            // ---- 13 Stackable Live Effects Picker ----
            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(
                    text = if (isVi) {
                        "Chọn hiệu ứng sống động ($activeCount/${WindowStyleConfig.EFFECT_COUNT})"
                    } else {
                        "Live Effects ($activeCount/${WindowStyleConfig.EFFECT_COUNT} active)"
                    },
                )
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (isVi) {
                                "Chạm để bật hoặc kết hợp nhiều hiệu ứng cùng lúc. Tự đồng bộ với Màn hình chính, Màn khóa, Bảng điều khiển và Khối tâm trạng."
                            } else {
                                "Tap to toggle or stack multiple live effects. Syncs instantly with Home Screen, Lock Screen, Control Center, and Mood Cube."
                            },
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(modifier = Modifier.height(2.dp))

                        val total = WindowStyleConfig.EFFECT_COUNT
                        for (rowStart in 0 until total step 2) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for (col in 0..1) {
                                    val idx = rowStart + col
                                    if (idx < total) {
                                        val bit = 1 shl idx
                                        val selected = (effectMask and bit) != 0
                                        WindowStyleEffectChip(
                                            label = WindowStyleConfig.getEffectLabelForLang(
                                                if (isVi) "vi" else "en",
                                                idx,
                                            ),
                                            selected = selected,
                                            onClick = {
                                                val next = effectMask xor bit
                                                effectMask = next
                                                WindowStyleConfig.writeAppEffectMask(context, next)
                                                if (!isFeatureEnabled && next != 0) {
                                                    onToggleFeature(true)
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        if ((effectMask and WindowStyleConfig.BIT_SEASONS) != 0) {
                            Text(
                                text = if (isVi) {
                                    "Lưu ý: «4 Mùa» đang bật — vào mùa Đông (tháng 12–2), 4 Mùa sẽ tự động có tuyết rơi kể cả khi tắt riêng Tuyết rơi."
                                } else {
                                    "Note: 4 Seasons is ON — during Winter (Dec–Feb), it renders snow automatically even if Snowfall is off."
                                },
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            text = if (isVi) "Tắt hết hiệu ứng" else "Clear All FX",
                            onClick = {
                                effectMask = 0
                                WindowStyleConfig.writeAppEffectMask(context, 0)
                                WindowStyleConfig.writeAppInt(
                                    context,
                                    WindowStyleConfig.KEY_WS_CLEAR_TS,
                                    (System.currentTimeMillis() and 0x7FFFFFFFL).toInt(),
                                )
                                Toast.makeText(
                                    context,
                                    if (isVi) "Đã tắt toàn bộ hiệu ứng Kiểu cửa sổ" else "All Window Style effects cleared",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = if (isVi) "Đặt lại mặc định" else "Reset Defaults",
                            onClick = {
                                launcherEnabled = true
                                lockscreenEnabled = true
                                shadeEnabled = true
                                touchFxEnabled = true
                                hideOnBouncer = true
                                overlayAlpha = 100
                                snowAccumulate = true
                                snowBrush = true
                                snowFrost = true
                                snowDepthDp = 22
                                WindowStyleConfig.writeAppBool(context, WindowStyleConfig.KEY_WS_LAUNCHER_ENABLED, true)
                                WindowStyleConfig.writeAppBool(context, WindowStyleConfig.KEY_WS_LOCKSCREEN_ENABLED, true)
                                WindowStyleConfig.writeAppBool(context, WindowStyleConfig.KEY_WS_SHADE_ENABLED, true)
                                WindowStyleConfig.writeAppBool(context, WindowStyleConfig.KEY_WS_LOCKSCREEN_TOUCH, true)
                                WindowStyleConfig.writeAppBool(context, WindowStyleConfig.KEY_WS_LOCKSCREEN_HIDE_BOUNCER, true)
                                WindowStyleConfig.writeAppInt(context, WindowStyleConfig.KEY_WS_LOCKSCREEN_ALPHA, 100)
                                WindowStyleConfig.writeAppBool(context, WindowStyleConfig.KEY_WS_SNOW_ACCUMULATE, true)
                                WindowStyleConfig.writeAppBool(context, WindowStyleConfig.KEY_WS_SNOW_BRUSH, true)
                                WindowStyleConfig.writeAppBool(context, WindowStyleConfig.KEY_WS_SNOW_FROST, true)
                                WindowStyleConfig.writeAppInt(context, WindowStyleConfig.KEY_WS_SNOW_DEPTH, 22)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // ---- Display Locations ----
            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = if (isVi) "Vị trí hiển thị" else "Display Locations")
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SwitchPreference(
                        title = if (isVi) "Màn hình chính (Launcher)" else "Home Screen (Launcher)",
                        summary = if (isVi) {
                            "Chạy hiệu ứng trên nền màn hình chính, tự dừng khi mở ứng dụng"
                        } else {
                            "Render live effects on Home screen, auto-pauses inside apps"
                        },
                        checked = launcherEnabled,
                        onCheckedChange = { checked ->
                            launcherEnabled = checked
                            WindowStyleConfig.writeAppBool(context, WindowStyleConfig.KEY_WS_LAUNCHER_ENABLED, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = if (isVi) "Màn hình khóa (Lock Screen)" else "Lock Screen",
                        summary = if (isVi) {
                            "Hiển thị hiệu ứng khi bật sáng màn hình khóa, tự tắt khi AOD/tắt màn"
                        } else {
                            "Display active effects on Lock Screen, auto-pauses on AOD/screen off"
                        },
                        checked = lockscreenEnabled,
                        onCheckedChange = { checked ->
                            lockscreenEnabled = checked
                            WindowStyleConfig.writeAppBool(context, WindowStyleConfig.KEY_WS_LOCKSCREEN_ENABLED, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = if (isVi) "Bảng điều khiển & Trung tâm thông báo" else "Control Center & Notification Shade",
                        summary = if (isVi) {
                            "Chạy hiệu ứng 120Hz trực tiếp trên nền mờ khi kéo Bảng điều khiển / Thông báo xuống"
                        } else {
                            "Run live 120Hz effects on the blurred Control Center & Notification Shade"
                        },
                        checked = shadeEnabled,
                        onCheckedChange = { checked ->
                            shadeEnabled = checked
                            WindowStyleConfig.writeAppBool(context, WindowStyleConfig.KEY_WS_SHADE_ENABLED, checked)
                        },
                    )
                }
            }

            // ---- Lock Screen & Shade Behavior ----
            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(
                    text = if (isVi) {
                        "Tùy chỉnh Màn hình khóa & Bảng điều khiển"
                    } else {
                        "Lock Screen & Shade Behavior"
                    },
                )
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SwitchPreference(
                        title = if (isVi) "Chạm tay tương tác" else "Interactive Touch FX",
                        summary = if (isVi) {
                            "Tia sáng & gợn sóng khi chạm trên Màn hình khóa & Bảng điều khiển (khi bật Chạm tay)"
                        } else {
                            "Sparkles & ripples on touch when Touch FX is enabled"
                        },
                        checked = touchFxEnabled,
                        onCheckedChange = { checked ->
                            touchFxEnabled = checked
                            WindowStyleConfig.writeAppBool(context, WindowStyleConfig.KEY_WS_LOCKSCREEN_TOUCH, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = if (isVi) "Ẩn khi mở bảng nhập PIN / Mật khẩu" else "Hide on PIN / Password Bouncer",
                        summary = if (isVi) {
                            "Tạm ẩn hiệu ứng khi nhập mật khẩu mở khóa để nhìn rõ phím số"
                        } else {
                            "Hide overlay while PIN/pattern pad is visible"
                        },
                        checked = hideOnBouncer,
                        onCheckedChange = { checked ->
                            hideOnBouncer = checked
                            WindowStyleConfig.writeAppBool(
                                context,
                                WindowStyleConfig.KEY_WS_LOCKSCREEN_HIDE_BOUNCER,
                                checked,
                            )
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    WindowStyleSliderRow(
                        title = if (isVi) "Độ rõ hiệu ứng (Màn khóa / Bảng ĐK)" else "Overlay Opacity (Lock / Shade)",
                        valueText = "$overlayAlpha%",
                        value = overlayAlpha.toFloat(),
                        range = 40f..100f,
                        onValueChange = { raw ->
                            val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(40, 100)
                            if (snapped != overlayAlpha) {
                                overlayAlpha = snapped
                                WindowStyleConfig.writeAppInt(context, WindowStyleConfig.KEY_WS_LOCKSCREEN_ALPHA, snapped)
                            }
                        },
                    )
                }
            }

            // ---- Snow Physics Options ----
            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = if (isVi) "Tùy chỉnh hiệu ứng Tuyết rơi" else "Snowfall Physics")
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SwitchPreference(
                        title = if (isVi) "Tuyết đọng trên thanh Dock" else "Snow Accumulation on Dock",
                        summary = if (isVi) {
                            "Tích tụ lớp tuyết mềm theo thời gian trên viền thanh Dock"
                        } else {
                            "Accumulate soft snow drifts along the Dock top edge"
                        },
                        checked = snowAccumulate,
                        onCheckedChange = { checked ->
                            snowAccumulate = checked
                            WindowStyleConfig.writeAppBool(context, WindowStyleConfig.KEY_WS_SNOW_ACCUMULATE, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = if (isVi) "Quét tuyết bằng ngón tay" else "Swipe to Brush Snow",
                        summary = if (isVi) {
                            "Vuốt qua lớp tuyết đọng để hất bay các bông tuyết"
                        } else {
                            "Brush away accumulated snow drifts with finger swipes"
                        },
                        checked = snowBrush,
                        onCheckedChange = { checked ->
                            snowBrush = checked
                            WindowStyleConfig.writeAppBool(context, WindowStyleConfig.KEY_WS_SNOW_BRUSH, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = if (isVi) "Sương giá góc màn hình" else "Corner Frost Vignette",
                        summary = if (isVi) {
                            "Tạo viền băng mờ nhẹ ở các góc màn hình khi tuyết rơi"
                        } else {
                            "Subtle icy frost glow around screen corners while snowing"
                        },
                        checked = snowFrost,
                        onCheckedChange = { checked ->
                            snowFrost = checked
                            WindowStyleConfig.writeAppBool(context, WindowStyleConfig.KEY_WS_SNOW_FROST, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    WindowStyleSliderRow(
                        title = if (isVi) "Độ dày tuyết tối đa" else "Max Snow Drift Depth",
                        valueText = "${snowDepthDp} dp",
                        value = snowDepthDp.toFloat(),
                        range = 10f..34f,
                        onValueChange = { raw ->
                            val v = raw.roundToInt().coerceIn(10, 34)
                            if (v != snowDepthDp) {
                                snowDepthDp = v
                                WindowStyleConfig.writeAppInt(context, WindowStyleConfig.KEY_WS_SNOW_DEPTH, v)
                            }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        TextButton(
                            text = if (isVi) "Làm tan lớp tuyết đang đọng" else "Melt Accumulated Snow",
                            onClick = {
                                WindowStyleConfig.writeAppInt(
                                    context,
                                    WindowStyleConfig.KEY_WS_SNOW_MELT_TS,
                                    (System.currentTimeMillis() and 0x7FFFFFFFL).toInt(),
                                )
                                Toast.makeText(
                                    context,
                                    if (isVi) "Đã gửi lệnh làm tan tuyết" else "Snow melt triggered",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // ---- Force Stop Buttons ----
            item {
                Spacer(modifier = Modifier.height(16.dp))
                val allTargets = if (hasMoodCubeApp) {
                    listOf(
                        WindowStyleConfig.PKG_MOODCUBE,
                        WindowStyleConfig.PKG_BBK_LAUNCHER,
                        WindowStyleConfig.PKG_SYSTEMUI,
                    )
                } else {
                    listOf(WindowStyleConfig.PKG_BBK_LAUNCHER, WindowStyleConfig.PKG_SYSTEMUI)
                }
                val launcherTargets = if (hasMoodCubeApp) {
                    listOf(WindowStyleConfig.PKG_MOODCUBE, WindowStyleConfig.PKG_BBK_LAUNCHER)
                } else {
                    listOf(WindowStyleConfig.PKG_BBK_LAUNCHER)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        text = if (isVi) {
                            if (hasMoodCubeApp) {
                                "Buộc dừng tất cả (Launcher + Khối tâm trạng + SystemUI)"
                            } else {
                                "Buộc dừng tất cả (Launcher + SystemUI)"
                            }
                        } else {
                            if (hasMoodCubeApp) {
                                "Force Stop All (Launcher + MoodCube + SystemUI)"
                            } else {
                                "Force Stop All (Launcher + SystemUI)"
                            }
                        },
                        onClick = { onForceStop(allTargets) },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        text = if (isVi) {
                            if (hasMoodCubeApp) {
                                "Chỉ buộc dừng Launcher & Khối tâm trạng"
                            } else {
                                "Chỉ buộc dừng Launcher"
                            }
                        } else {
                            if (hasMoodCubeApp) {
                                "Force Stop Launcher & MoodCube Only"
                            } else {
                                "Force Stop Launcher Only"
                            }
                        },
                        onClick = { onForceStop(launcherTargets) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
