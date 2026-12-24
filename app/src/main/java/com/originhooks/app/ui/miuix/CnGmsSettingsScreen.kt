package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.xposed.handlers.UnlockCnGmsHook
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.ui.adaptive.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import com.originhooks.app.ui.adaptive.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun CnGmsSettingsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    BackHandler(onBack = onBack)

    fun readFeaturePresent(name: String): Boolean = runCatching {
        context.packageManager.hasSystemFeature(name)
    }.getOrDefault(false)

    val hasCnGoogle = remember { readFeaturePresent(UnlockCnGmsHook.FEATURE_CN_GOOGLE_SERVICES) }
    val hasServicesUpdater = remember { readFeaturePresent(UnlockCnGmsHook.FEATURE_SERVICES_UPDATER) }
    var showRebootGuide by remember { mutableStateOf(false) }

    val unlocked = !hasCnGoogle && !hasServicesUpdater
    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.cnGmsEditorTitle,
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
        bottomBar = {
            NeedRebootBottomBar(onClick = { showRebootGuide = true })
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
                SmallTitle(text = strings.cnGmsStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = strings.cnGmsOverallLabel,
                            style = MiuixTheme.textStyles.headline1,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (unlocked) strings.cnGmsUnlocked else strings.cnGmsRestricted,
                            style = MiuixTheme.textStyles.body2,
                            fontWeight = FontWeight.SemiBold,
                            color = if (unlocked) activeGreen else warnAmber,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    FeatureCheckRow(
                        featureName = UnlockCnGmsHook.FEATURE_CN_GOOGLE_SERVICES,
                        isPresent = hasCnGoogle,
                        hiddenLabel = strings.cnGmsFeatureHidden,
                        presentLabel = strings.cnGmsFeaturePresent,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    FeatureCheckRow(
                        featureName = UnlockCnGmsHook.FEATURE_SERVICES_UPDATER,
                        isPresent = hasServicesUpdater,
                        hiddenLabel = strings.cnGmsFeatureHidden,
                        presentLabel = strings.cnGmsFeaturePresent,
                    )
                }
            }

            item {
                SmallTitle(text = strings.cnGmsNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.cnGmsRebootNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }

        SoftRebootJokeDialog(
            show = showRebootGuide,
            onDismiss = { showRebootGuide = false },
        )
    }
}

@Composable
internal fun NeedRebootBottomBar(onClick: () -> Unit) {
    val strings = LocalAppStrings.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MiuixTheme.colorScheme.surface)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MiuixTheme.colorScheme.primary)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = strings.actionNeedRebootBtn,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = strings.actionSoftRebootSubLabel,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onPrimary.copy(alpha = 0.88f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun SoftRebootJokeDialog(
    show: Boolean,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    OverlayDialog(
        title = strings.actionNeedRebootDialogTitle,
        show = show,
        onDismissRequest = onDismiss,
    ) {
        Text(
            text = strings.actionSoftRebootJokeMsg,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(16.dp))
        TextButton(
            text = strings.done,
            onClick = onDismiss,
            colors = ButtonDefaults.textButtonColorsPrimary(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun FeatureCheckRow(
    featureName: String,
    isPresent: Boolean,
    hiddenLabel: String,
    presentLabel: String,
) {
    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = featureName,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = if (isPresent) presentLabel else hiddenLabel,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Medium,
            color = if (isPresent) warnAmber else activeGreen,
        )
    }
}
