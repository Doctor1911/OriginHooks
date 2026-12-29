package com.originhooks.app.ui.miuix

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.RussianStrings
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
import com.originhooks.app.xposed.handlers.LauncherCylinderConfig
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val CYL_SCOPE_GREEN = Color(0xFF2E9E5B)
private val CYL_SCOPE_WARN = Color(0xFFD97706)

@Composable
private fun CylChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    val bg = if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.22f)
    else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    val border = if (selected) MiuixTheme.colorScheme.primary
    else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(if (selected) 1.5.dp else 1.dp, border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CylinderPreview(style: String, intensity: Int) {
    // Simple animated preview: two "pages" slide to show a cylinder-like effect.
    var t by remember { mutableFloatStateOf(0f) }
    var dir by remember { mutableIntStateOf(1) }
    LaunchedEffect(style, intensity) {
        t = 0f
        dir = 1
        while (true) {
            delay(16)
            t += dir * 0.018f
            if (t >= 1f) { t = 1f; dir = -1; delay(220) }
            if (t <= 0f) { t = 0f; dir = 1; delay(220) }
        }
    }
    val p = t // 0..1
    val amp = (intensity / 100f).coerceIn(0.4f, 1.35f)
    val leftRot = -55f * p * amp
    val rightRot = 55f * (1f - p) * amp
    val leftScale = 1f - 0.18f * p * amp
    val rightScale = 1f - 0.18f * (1f - p) * amp
    val shape = RoundedCornerShape(18.dp)
    val pageBg = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    val iconA = Color(0xFF4F8EF7)
    val iconB = Color(0xFF34C759)
    val iconC = Color(0xFFFF9F0A)
    val iconD = Color(0xFFFF5E5B)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = "Preview",
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
                .clip(shape)
                .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.03f))
                .border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f), shape)
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationY = leftRot
                            scaleX = leftScale
                            scaleY = leftScale
                            cameraDistance = 12f * density
                            alpha = 0.55f + 0.45f * (1f - p)
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .background(pageBg),
                    contentAlignment = Alignment.Center
                ) {
                    PreviewIcons(iconA, iconB)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationY = rightRot
                            scaleX = rightScale
                            scaleY = rightScale
                            cameraDistance = 12f * density
                            alpha = 0.55f + 0.45f * p
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .background(pageBg),
                    contentAlignment = Alignment.Center
                ) {
                    PreviewIcons(iconC, iconD)
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = when (style) {
                LauncherCylinderConfig.STYLE_RANDOM -> "Random mode picks a new effect per swipe."
                else -> "Swipe effect preview (simplified)."
            },
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun PreviewIcons(c1: Color, c2: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(c1))
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(c2))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(c2.copy(alpha = 0.75f)))
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(c1.copy(alpha = 0.75f)))
        }
    }
}

@Suppress("LongMethod")
@Composable
fun LauncherCylinderSettingsScreen(
    isFeatureEnabled: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onForceStop: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val isVi = strings === VietnameseStrings
    val isRu = strings === RussianStrings
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    val hasLauncherScope = remember(service) {
        HookPreferences.getGrantedScopes(service).contains(LauncherCylinderConfig.PKG_BBK_LAUNCHER)
    }

    val init = remember { LauncherCylinderConfig.readFromApp(context) }
    var style by remember { mutableStateOf(init.style) }
    var intensity by remember { mutableIntStateOf(init.intensity) }
    var fade by remember { mutableStateOf(init.fade) }
    var spinIcons by remember { mutableStateOf(init.spinIcons) }

    fun snapshot() = LauncherCylinderConfig.Snapshot(style, intensity, fade, spinIcons)
    fun persist() {
        LauncherCylinderConfig.writeFromApp(context, snapshot())
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = strings.featLauncherCylinderTitle,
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
            item {
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SwitchPreference(
                        title = strings.featLauncherCylinderTitle,
                        summary = strings.featLauncherCylinderDesc,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BasicComponent(
                        title = LauncherCylinderConfig.PKG_BBK_LAUNCHER,
                        endActions = {
                            Text(
                                text = if (hasLauncherScope) strings.sysUiScopeGranted else strings.sysUiScopeMissing,
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.Medium,
                                color = if (hasLauncherScope) CYL_SCOPE_GREEN else CYL_SCOPE_WARN,
                            )
                        },
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = when {
                    isVi -> "Xem thử"
                    isRu -> "Предпросмотр"
                    else -> "Preview"
                })
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    CylinderPreview(style = style, intensity = intensity)
                }
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = when {
                    isVi -> "Kiểu hiệu ứng"
                    isRu -> "Стиль эффекта"
                    else -> "Effect style"
                })
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val ids = LauncherCylinderConfig.ALL_STYLE_IDS
                        for (rowStart in ids.indices step 2) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                val leftId = ids[rowStart]
                                CylChip(
                                    label = LauncherCylinderConfig.styleLabel(leftId, isVi),
                                    selected = style == leftId,
                                    onClick = { style = leftId; persist() },
                                    modifier = Modifier.weight(1f),
                                )
                                if (rowStart + 1 < ids.size) {
                                    val rightId = ids[rowStart + 1]
                                    CylChip(
                                        label = LauncherCylinderConfig.styleLabel(rightId, isVi),
                                        selected = style == rightId,
                                        onClick = { style = rightId; persist() },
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

            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = when {
                    isVi -> "Điều chỉnh"
                    isRu -> "Настройки"
                    else -> "Adjustments"
                })
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    BasicComponent {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = when {
                                        isVi -> "Cường độ"
                                        isRu -> "Интенсивность"
                                        else -> "Intensity"
                                    },
                                    style = MiuixTheme.textStyles.body1,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(text = "$intensity%", style = MiuixTheme.textStyles.body2, fontWeight = FontWeight.SemiBold, color = MiuixTheme.colorScheme.primary)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Slider(
                                value = intensity.toFloat(),
                                onValueChange = { intensity = it.roundToInt().coerceIn(40, 150); persist() },
                                valueRange = 40f..150f,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = when {
                            isVi -> "Mờ dần khi xoay"
                            isRu -> "Затухание при свайпе"
                            else -> "Fade during swipe"
                        },
                        summary = when {
                            isVi -> "Giảm độ trong của trang khi hiệu ứng mạnh."
                            isRu -> "Слегка уменьшать прозрачность страниц при переходе."
                            else -> "Fade pages slightly during the effect."
                        },
                        checked = fade,
                        onCheckedChange = { fade = it; persist() },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = when {
                            isVi -> "Xoay icon"
                            isRu -> "Вращение иконок"
                            else -> "Spin icons"
                        },
                        summary = when {
                            isVi -> "Cho icon xoay nhẹ cùng hiệu ứng."
                            isRu -> "Слегка вращать иконки вместе с эффектом."
                            else -> "Rotate icons slightly with the effect."
                        },
                        checked = spinIcons,
                        onCheckedChange = { spinIcons = it; persist() },
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TextButton(
                            text = when {
                                isVi -> "Đặt lại"
                                isRu -> "Сбросить"
                                else -> "Reset"
                            },
                            onClick = {
                                val d = LauncherCylinderConfig.Snapshot.defaults()
                                style = d.style
                                intensity = d.intensity
                                fade = d.fade
                                spinIcons = d.spinIcons
                                LauncherCylinderConfig.writeFromApp(context, d)
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = when {
                                isVi -> "Buộc dừng Launcher"
                                isRu -> "Перезапустить Launcher"
                                else -> "Force stop Launcher"
                            },
                            onClick = { onForceStop(listOf(LauncherCylinderConfig.PKG_BBK_LAUNCHER)) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                }
            }
        }
    }
}
