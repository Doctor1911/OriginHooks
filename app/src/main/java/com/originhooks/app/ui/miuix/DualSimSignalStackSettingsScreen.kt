package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import top.yukonga.miuix.kmp.basic.BasicComponent
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.ui.adaptive.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import com.originhooks.app.ui.adaptive.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
fun DualSimSignalStackSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemUiScopeGranted: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var hideType by remember {
        mutableStateOf(HookPreferences.isSignalStackHideType(context, service))
    }
    var typeScale by remember {
        mutableIntStateOf(HookPreferences.getSignalStackTypeScale(context, service))
    }

    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)
    val fgColor = MiuixTheme.colorScheme.onSurface

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.featSignalStackTitle,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = AppIcons.Back,
                            contentDescription = strings.back,
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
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
                top = innerPadding.calculateTopPadding() + 12.dp,
                bottom = innerPadding.calculateBottomPadding() + 20.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Canvas(modifier = Modifier.size(width = 30.dp, height = 24.dp)) {
                            val sx = size.width / 14.8f
                            val sy = size.height / 12.0f
                            val cr = CornerRadius(0.8f * sx, 0.8f * sy)
                            val barX = floatArrayOf(1.0f, 4.7f, 8.4f, 12.1f)
                            val topY = floatArrayOf(5.2f, 3.9f, 2.5f, 0.8f)
                            for (i in 0 until 4) {
                                val alpha = if (i < 4) 1f else 0.22f
                                drawRoundRect(
                                    color = fgColor.copy(alpha = alpha),
                                    topLeft = Offset(barX[i] * sx, topY[i] * sy),
                                    size = Size(2.2f * sx, (8.0f - topY[i]) * sy),
                                    cornerRadius = cr,
                                )
                            }
                            for (i in 0 until 4) {
                                val alpha = if (i < 3) 1f else 0.22f
                                drawRoundRect(
                                    color = fgColor.copy(alpha = alpha),
                                    topLeft = Offset(barX[i] * sx, 9.4f * sy),
                                    size = Size(2.2f * sx, 2.4f * sy),
                                    cornerRadius = cr,
                                )
                            }
                        }
                        if (!hideType) {
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "5G",
                                fontSize = (18f * (typeScale / 100f)).sp,
                                fontWeight = FontWeight.SemiBold,
                                color = fgColor,
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SimpleStatusRow(
                        label = strings.privacyStateLabel,
                        value = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        color = if (isFeatureEnabled) activeGreen else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = "System UI (com.android.systemui)",
                        value = if (isSystemUiScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemUiScopeGranted) activeGreen else warnAmber,
                    )
                }
            }

            item {
                SmallTitle(text = strings.signalStackOptionsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.signalStackHideTypeTitle,
                        summary = strings.signalStackHideTypeDesc,
                        checked = hideType,
                        onCheckedChange = { checked ->
                            hideType = checked
                            HookPreferences.setSignalStackHideType(context, service, checked)
                        },
                    )
                    if (!hideType) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = strings.signalStackScaleTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "$typeScale%",
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = strings.signalStackScaleDesc,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Slider(
                                value = typeScale.toFloat().coerceIn(80f, 120f),
                                onValueChange = { raw ->
                                    val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(80, 120)
                                    if (snapped != typeScale) {
                                        typeScale = snapped
                                        HookPreferences.setSignalStackTypeScale(context, service, snapped)
                                    }
                                },
                                valueRange = 80f..120f,
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.signalStackNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}
