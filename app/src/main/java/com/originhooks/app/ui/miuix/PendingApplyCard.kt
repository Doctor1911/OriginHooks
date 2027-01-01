package com.originhooks.app.ui.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults as MaterialButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface as MaterialSurface
import androidx.compose.material3.Text as MaterialText
import androidx.compose.material3.TextButton as MaterialTextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.diagnostics.FeatureScopeCatalog
import com.originhooks.app.model.AppUiStyle
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.model.FeatureRuntimeState
import com.originhooks.app.ui.AppStrings
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.theme.LocalUiStyle
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val REBOOT_REQUIRED_FEATURE_IDS = setOf(
    FeatureRegistry.FEATURE_UNLOCK_CN_GMS,
    FeatureRegistry.FEATURE_CIRCLE_TO_SEARCH,
    FeatureRegistry.FEATURE_FCM_FIX,
    FeatureRegistry.FEATURE_KEEP_ACCESSIBILITY,
    FeatureRegistry.FEATURE_MULTI_FREEFORM,
    FeatureRegistry.FEATURE_ATOM_WORKBENCH,
    FeatureRegistry.FEATURE_STRONGAUTH_TIMEOUT,
    FeatureRegistry.FEATURE_FORCE_FREEFORM_ALL,
    FeatureRegistry.FEATURE_RECENTS_STEALTH,
    FeatureRegistry.FEATURE_UNIVERSAL_BADGE,
    FeatureRegistry.FEATURE_MULTI_AUDIO_FOCUS,
    FeatureRegistry.FEATURE_FLASH_NOTIF,
    FeatureRegistry.FEATURE_SYSTEM_FONT,
    FeatureRegistry.FEATURE_NO_STORAGE_RESTRICT,
)

/**
 * One changed feature row on the home screen. [featureIds] contains every pending feature
 * that shares this exact apply action, so applying once clears the whole group.
 */
internal data class PendingApplyFeature(
    val featureId: String,
    val featureTitle: String,
    val actionTitle: String,
    val buttonText: String,
    val packages: List<String>,
    val featureIds: Set<String>,
    val isReboot: Boolean,
)

internal fun planPendingApplyFeatures(
    features: List<FeatureRuntimeState>,
    pendingIds: Set<String>,
    grantedScopes: Set<String>,
    strings: AppStrings,
): List<PendingApplyFeature> {
    if (pendingIds.isEmpty()) return emptyList()
    data class ActionGroup(
        val packages: List<String>,
        val isReboot: Boolean,
        val featureIds: MutableSet<String> = LinkedHashSet(),
    )

    data class FeatureTarget(
        val runtime: FeatureRuntimeState,
        val key: String,
        val packages: List<String>,
        val isReboot: Boolean,
    )

    val targets = mutableListOf<FeatureTarget>()
    for (runtime in features) {
        val f = runtime.feature
        if (f.id !in pendingIds) continue
        val spec = FeatureScopeCatalog.specFor(f.id, f.targetPackage)
        var needsReboot = f.id in REBOOT_REQUIRED_FEATURE_IDS
        val packages = LinkedHashSet<String>()
        for (raw in spec.requiredScopes) {
            if (raw == FeatureRegistry.PKG_SYSTEM || raw == "android") {
                needsReboot = true
                continue
            }
            val normalized = normalizeForceStopPackage(raw)
            if (normalized != null) {
                packages.add(normalized)
            } else {
                needsReboot = true
            }
        }
        for (opt in spec.optionalScopes) {
            if (opt == FeatureRegistry.PKG_SYSTEM || opt == "android") continue
            if (!FeatureScopeCatalog.isScopeGranted(opt, grantedScopes)) continue
            normalizeForceStopPackage(opt)?.let { packages.add(it) }
        }
        if (!needsReboot && packages.isEmpty()) needsReboot = true
        val key = if (needsReboot) "reboot" else packages.sorted().joinToString(",")
        targets.add(
            FeatureTarget(
                runtime = runtime,
                key = key,
                packages = if (needsReboot) emptyList() else packages.sorted(),
                isReboot = needsReboot,
            ),
        )
    }

    val groups = LinkedHashMap<String, ActionGroup>()
    for (target in targets) {
        val group = groups.getOrPut(target.key) {
            ActionGroup(
                packages = target.packages,
                isReboot = target.isReboot,
            )
        }
        group.featureIds.add(target.runtime.feature.id)
    }

    val entries = targets.map { target ->
        val group = groups.getValue(target.key)
        val actionTitle = if (group.isReboot) {
            strings.homePendingApplyReboot
        } else {
            val names = group.packages.joinToString(", ") { friendlyPackageLabel(it, strings) }
            strings.homePendingApplyRestartFmt.format(names)
        }
        PendingApplyFeature(
            featureId = target.runtime.feature.id,
            featureTitle = target.runtime.feature.titleProvider(strings),
            actionTitle = actionTitle,
            buttonText = if (group.isReboot) {
                strings.homePendingApplyRebootAction
            } else {
                strings.homePendingApplyRestartAction
            },
            packages = group.packages,
            featureIds = group.featureIds,
            isReboot = group.isReboot,
        )
    }
    return entries.sortedWith(
        compareBy<PendingApplyFeature> { it.isReboot }
            .thenBy { it.featureIds.size }
            .thenBy { it.featureTitle.lowercase() },
    )
}

@Composable
fun PendingApplyCard(
    features: List<FeatureRuntimeState>,
    pendingIds: Set<String>,
    grantedScopes: Set<String>,
    onForceStopPackages: (List<String>, Set<String>) -> Unit,
    onDismiss: () -> Unit = {},
) {
    val strings = LocalAppStrings.current
    val entries = remember(features, pendingIds, grantedScopes, strings) {
        planPendingApplyFeatures(features, pendingIds, grantedScopes, strings)
    }
    if (entries.isEmpty()) return
    val visiblePendingCount = entries.map { it.featureId }.toSet().size
    val isMaterial = LocalUiStyle.current == AppUiStyle.MATERIAL
    var showRebootDialog by remember { mutableStateOf(false) }

    val titleColor = if (isMaterial) MaterialTheme.colorScheme.onTertiaryContainer else MiuixTheme.colorScheme.onSurface
    val bodyColor = if (isMaterial) {
        MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.82f)
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    val accent = if (isMaterial) MaterialTheme.colorScheme.primary else MiuixTheme.colorScheme.primary
    val rowBg = if (isMaterial) {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.38f)
    } else {
        MiuixTheme.colorScheme.surfaceContainerHigh
    }

    if (isMaterial) {
        MaterialSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        MaterialText(
                            text = strings.homePendingApplyTitle,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = titleColor,
                        )
                        Spacer(Modifier.height(2.dp))
                        MaterialText(
                            text = strings.homePendingApplySubtitleFmt.format(visiblePendingCount),
                            fontSize = 12.sp,
                            color = bodyColor,
                        )
                    }
                    MaterialTextButton(
                        onClick = onDismiss,
                        colors = MaterialButtonDefaults.textButtonColors(contentColor = bodyColor),
                    ) {
                        MaterialText(
                            text = strings.homePendingApplyDismiss,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                entries.forEach { entry ->
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(rowBg)
                            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            MaterialText(
                                text = entry.featureTitle,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = titleColor,
                            )
                            MaterialText(
                                text = entry.actionTitle,
                                fontSize = 12.sp,
                                color = bodyColor,
                            )
                        }
                        MaterialTextButton(
                            onClick = {
                                if (entry.isReboot) showRebootDialog = true
                                else onForceStopPackages(entry.packages, entry.featureIds)
                            },
                            colors = MaterialButtonDefaults.textButtonColors(contentColor = accent),
                        ) {
                            MaterialText(
                                text = entry.buttonText,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    } else {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.homePendingApplyTitle,
                            style = MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.SemiBold,
                            color = titleColor,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = strings.homePendingApplySubtitleFmt.format(visiblePendingCount),
                            style = MiuixTheme.textStyles.footnote1,
                            color = bodyColor,
                        )
                    }
                    TextButton(
                        text = strings.homePendingApplyDismiss,
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(),
                    )
                }
                entries.forEach { entry ->
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(rowBg)
                            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.featureTitle,
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.Medium,
                                color = titleColor,
                            )
                            Text(
                                text = entry.actionTitle,
                                style = MiuixTheme.textStyles.footnote1,
                                color = bodyColor,
                            )
                        }
                        TextButton(
                            text = entry.buttonText,
                            onClick = {
                                if (entry.isReboot) showRebootDialog = true
                                else onForceStopPackages(entry.packages, entry.featureIds)
                            },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                }
            }
        }
    }

    if (showRebootDialog) {
        SoftRebootJokeDialog(show = true, onDismiss = { showRebootDialog = false })
    }
}
