package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.model.FeatureRuntimeState
import com.originhooks.app.model.FeatureUnavailableReason
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun MiuixFeatureSearchDialog(
    features: List<FeatureRuntimeState>,
    onOpenSettings: (String) -> Unit,
    onToggleFeature: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    var query by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf<FeatureRuntimeState?>(null) }
    var pendingStrongAuthEnable by remember { mutableStateOf(false) }
    val requestToggle: (FeatureRuntimeState, Boolean) -> Unit = { item, checked ->
        if (checked && item.feature.id == FeatureRegistry.FEATURE_STRONGAUTH_TIMEOUT) {
            pendingStrongAuthEnable = true
        } else {
            onToggleFeature(item.feature.id, checked)
        }
    }

    val q = query.trim().lowercase()
    val results = remember(features, q) {
        val visible = features
        if (q.isEmpty()) {
            visible
        } else {
            visible.filter { item ->
                val f = item.feature
                f.titleProvider(strings).lowercase().contains(q) ||
                    f.descriptionProvider(strings).lowercase().contains(q) ||
                    f.targetPackage.lowercase().contains(q) ||
                    f.targetAppLabel.lowercase().contains(q) ||
                    f.id.lowercase().contains(q)
            }
        }
    }

    OverlayDialog(
        title = strings.featureSearchBtnDesc,
        show = true,
        onDismissRequest = onDismiss,
    ) {
        BackHandler(enabled = detail != null) { detail = null }
        val active = detail?.let { selected ->
            features.firstOrNull { it.feature.id == selected.feature.id } ?: selected
        }
        if (active != null) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = active.feature.titleProvider(strings),
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    val activeBlocked = active.unavailableReason != null || !active.isHookConfirmed
                    Switch(
                        checked = active.isEnabled,
                        onCheckedChange = { checked ->
                            if (!activeBlocked) requestToggle(active, checked)
                        },
                        enabled = !activeBlocked,
                    )
                }
                Text(
                    text = "${categoryTitle(strings, active.feature.category)} • ${active.feature.targetPackage}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    text = active.feature.descriptionProvider(strings),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                val unavailableReason = active.unavailableReason
                if (unavailableReason != null) {
                    Text(
                        text = when (unavailableReason) {
                            FeatureUnavailableReason.ORIGIN_OS6_PLUS -> strings.featWbOs6Restriction
                            FeatureUnavailableReason.ORIGIN_OS7_NATIVE -> strings.featOs7NativeRestriction
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        color = androidx.compose.ui.graphics.Color(0xFFD97706),
                    )
                }
                if (active.feature.requiresLsposed) {
                    Text(
                        text = active.feature.lsposedInstructionProvider(strings),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (active.feature.hasSettings) {
                    TextButton(
                        text = strings.featureOpenSettings,
                        onClick = {
                            detail = null
                            onOpenSettings(active.feature.id)
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        text = strings.back,
                        onClick = { detail = null },
                        colors = ButtonDefaults.textButtonColors(),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = strings.done,
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            return@OverlayDialog
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MiuixTheme.colorScheme.background)
                    .border(
                        1.dp,
                        MiuixTheme.colorScheme.outline.copy(alpha = 0.45f),
                        RoundedCornerShape(10.dp),
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = strings.featureSearchHint,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = MiuixTheme.textStyles.body2.copy(
                        color = MiuixTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (results.isEmpty()) {
                Text(
                    text = strings.featureNoMatch,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(results, key = { it.feature.id }) { item ->
                        val unavailable = item.unavailableReason != null
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    if (item.feature.hasSettings) {
                                        onOpenSettings(item.feature.id)
                                    } else {
                                        detail = item
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (unavailable) AppIcons.Info else categoryIcon(item.feature.category),
                                contentDescription = null,
                                tint = if (unavailable) {
                                    androidx.compose.ui.graphics.Color(0xFFD97706)
                                } else {
                                    categoryAccent(item.feature.category)
                                },
                                modifier = Modifier.padding(end = 10.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.feature.titleProvider(strings),
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${categoryTitle(strings, item.feature.category)} • ${item.feature.targetPackage}",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            val rowBlocked = unavailable || !item.isHookConfirmed
                            Switch(
                                checked = item.isEnabled,
                                onCheckedChange = { checked ->
                                    if (!rowBlocked) requestToggle(item, checked)
                                },
                                enabled = !rowBlocked,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                            if (item.feature.hasSettings) {
                                Icon(
                                    imageVector = AppIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.padding(start = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    text = strings.done,
                    onClick = onDismiss,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
    StrongAuthWarningDialog(
        show = pendingStrongAuthEnable,
        onDismiss = { pendingStrongAuthEnable = false },
        onConfirm = {
            pendingStrongAuthEnable = false
            onToggleFeature(FeatureRegistry.FEATURE_STRONGAUTH_TIMEOUT, true)
        },
    )
}
