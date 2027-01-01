package com.originhooks.app.ui.miuix

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.R
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.data.RootShellHelper
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.AppStrings
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.xposed.handlers.KsuHideJailbreakHook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.Switch
import top.yukonga.miuix.kmp.basic.Text
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.ui.adaptive.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import com.originhooks.app.ui.adaptive.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

internal const val EXTRA_HOOK_KSU_HIDE_JAILBREAK = "extra_hook_ksu_hide_jailbreak"

internal enum class ExtraKind { APK, MODULE }

internal data class ExtraCatalogItem(
    val id: String,
    val kind: ExtraKind,
    val version: String,
    val fileName: String,
    @DrawableRes val drawableIconRes: Int? = null,
    val vectorIcon: ImageVector? = null,
    val iconTint: Color = Color(0xFF3B82F6),
    val assetPath: String? = null,
    val githubRawUrl: String? = null,
    val githubPageUrl: String? = null,
    val packageName: String? = null,
    val githubLatestReleaseApiUrl: String? = null,
    val githubRepoUrl: String? = null,
    val badgeProvider: ((AppStrings) -> String)? = null,
    val companionApkFileName: String? = null,
    val companionApkRawUrl: String? = null,
    val companionApkPageUrl: String? = null,
    val titleProvider: (AppStrings) -> String,
    val subtitleProvider: (AppStrings) -> String,
    val descProvider: (AppStrings) -> String,
    val noteProvider: (AppStrings) -> String,
)

internal val EXTRA_CATALOG_ITEMS: List<ExtraCatalogItem> = listOf(
    // Companion APKs (downloaded on demand from GitHub)
    ExtraCatalogItem(
        id = "apk_gamecube_unlock",
        kind = ExtraKind.APK,
        version = "v0.1.42",
        fileName = "GameCube_Unlock_0.1.42_PD2463_v2.apk",
        drawableIconRes = R.drawable.ic_ext_gamecube_unlock,
        githubRawUrl = "https://raw.githubusercontent.com/Doctor1911/OriginHooks/extras/GameCube_Unlock_0.1.42_PD2463_v2.apk",
        githubPageUrl = "https://github.com/Doctor1911/OriginHooks/blob/extras/GameCube_Unlock_0.1.42_PD2463_v2.apk",
        titleProvider = { it.extrasGameCubeTitle },
        subtitleProvider = { it.extrasGameCubeSubtitle },
        descProvider = { it.extrasGameCubeDesc },
        noteProvider = { it.extrasGameCubeNote },
    ),
    ExtraCatalogItem(
        id = "apk_about_phone",
        kind = ExtraKind.APK,
        version = "v3.7.0",
        fileName = "AboutPhone_v3.7.0_OS5_OS6_OS7_huyzxr.apk",
        drawableIconRes = R.drawable.ic_ext_about_phone,
        githubRawUrl = "https://github.com/huyzxr/About-Phone/releases/download/v3.7.0/AboutPhone_v3.7.0_OS5_OS6_OS7_huyzxr.apk",
        githubPageUrl = "https://github.com/huyzxr/About-Phone/releases/latest",
        packageName = "com.vivo.aboutphonevideo",
        githubLatestReleaseApiUrl = "https://api.github.com/repos/huyzxr/About-Phone/releases/latest",
        githubRepoUrl = "https://github.com/huyzxr/About-Phone",
        badgeProvider = { it.badgeNew },
        titleProvider = { it.extrasAboutPhoneTitle },
        subtitleProvider = { it.extrasAboutPhoneSubtitle },
        descProvider = { it.extrasAboutPhoneDesc },
        noteProvider = { it.extrasAboutPhoneNote },
    ),
    // Bundled TempRoot Modules (ZIPs stored inside app assets)
    ExtraCatalogItem(
        id = "vr_killer",
        kind = ExtraKind.MODULE,
        version = "v1.1",
        fileName = "vr_killer_1.1_vi.zip",
        vectorIcon = AppIcons.CpuChip,
        iconTint = Color(0xFF0D9488),
        assetPath = "temproot_modules/vr_killer_1.1_vi.zip",
        titleProvider = { it.tempRootModVrKillerTitle },
        subtitleProvider = { it.tempRootModVrKillerDesc },
        descProvider = { it.tempRootModVrKillerDesc },
        noteProvider = { it.tempRootModVrKillerNote },
    ),
    ExtraCatalogItem(
        id = "ViPER4Android-RE-AIDL",
        kind = ExtraKind.MODULE,
        version = "v2.1.2",
        fileName = "ViPER4Android-RE-AIDL-v2.1.2-vivo-fix-vi.zip",
        drawableIconRes = R.drawable.ic_ext_viper4android,
        assetPath = "temproot_modules/viper4android_aidl_v2.1.2_vivo_fix_vi.zip",
        companionApkFileName = "ViPER4Android-2.1.2.apk",
        companionApkRawUrl = "https://github.com/likelikeslike/ViPER4Android/releases/download/2.1.2/ViPER4Android-2.1.2.apk",
        companionApkPageUrl = "https://github.com/likelikeslike/ViPER4Android/releases/tag/2.1.2",
        titleProvider = { it.tempRootModV4aTitle },
        subtitleProvider = { it.tempRootModV4aDesc },
        descProvider = { it.tempRootModV4aDesc },
        noteProvider = { it.tempRootModV4aNote },
    ),
    ExtraCatalogItem(
        id = "ViPER4Android-RE",
        kind = ExtraKind.MODULE,
        version = "v2.1.2",
        fileName = "ViPER4Android-RE-HIDL-v2.1.2-vivo-fix-vi.zip",
        drawableIconRes = R.drawable.ic_ext_viper4android,
        assetPath = "temproot_modules/viper4android_hidl_v2.1.2_vivo_fix_vi.zip",
        companionApkFileName = "ViPER4Android-2.1.2.apk",
        companionApkRawUrl = "https://github.com/likelikeslike/ViPER4Android/releases/download/2.1.2/ViPER4Android-2.1.2.apk",
        companionApkPageUrl = "https://github.com/likelikeslike/ViPER4Android/releases/tag/2.1.2",
        titleProvider = { it.tempRootModV4aHidlTitle },
        subtitleProvider = { it.tempRootModV4aHidlDesc },
        descProvider = { it.tempRootModV4aHidlDesc },
        noteProvider = { it.tempRootModV4aHidlNote },
    ),
    ExtraCatalogItem(
        id = "v2463a_charge_boost",
        kind = ExtraKind.MODULE,
        version = "v3581",
        fileName = "v2463a_iqoo_neo_10_pro_plus_charge_boost_vi.zip",
        vectorIcon = AppIcons.Bolt,
        iconTint = Color(0xFFD97706),
        assetPath = "temproot_modules/v2463a_iqoo_neo_10_pro_plus_charge_boost_vi.zip",
        titleProvider = { it.tempRootModChargeBoostTitle },
        subtitleProvider = { it.tempRootModChargeBoostDesc },
        descProvider = { it.tempRootModChargeBoostDesc },
        noteProvider = { it.tempRootModChargeBoostNote },
    ),
    ExtraCatalogItem(
        id = "v2425a_charge_boost",
        kind = ExtraKind.MODULE,
        version = "v3579",
        fileName = "v2425a_iqoo_neo_10_charge_boost_vi.zip",
        vectorIcon = AppIcons.Bolt,
        iconTint = Color(0xFFF59E0B),
        assetPath = "temproot_modules/v2425a_iqoo_neo_10_charge_boost_vi.zip",
        titleProvider = { it.tempRootModChargeBoostV2425Title },
        subtitleProvider = { it.tempRootModChargeBoostV2425Desc },
        descProvider = { it.tempRootModChargeBoostV2425Desc },
        noteProvider = { it.tempRootModChargeBoostV2425Note },
    ),
    ExtraCatalogItem(
        id = "v2352a_charge_boost",
        kind = ExtraKind.MODULE,
        version = "v4.4.1",
        fileName = "v2352a_charge_boost_v4.4.1_z9turbo_80w.zip",
        vectorIcon = AppIcons.Bolt,
        iconTint = Color(0xFFEA580C),
        assetPath = "temproot_modules/v2352a_charge_boost_v4.4.1_z9turbo_80w.zip",
        githubRepoUrl = "https://github.com/huyzxr/v2352a-charge-boost-vi",
        badgeProvider = { it.badgeNew },
        titleProvider = { it.tempRootModChargeBoostV2352Title },
        subtitleProvider = { it.tempRootModChargeBoostV2352Desc },
        descProvider = { it.tempRootModChargeBoostV2352Desc },
        noteProvider = { it.tempRootModChargeBoostV2352Note },
    ),
    ExtraCatalogItem(
        id = "smartthermal_monster_os5",
        kind = ExtraKind.MODULE,
        version = "v1.1-os5-6-7",
        fileName = "smartthermal_monster_unlock_iqoo_neo10_os5-6-7_exp_vi.zip",
        vectorIcon = AppIcons.Bolt,
        iconTint = Color(0xFFDC2626),
        assetPath = "temproot_modules/smartthermal_monster_unlock_iqoo_neo10_os5-6-7_exp_vi.zip",
        titleProvider = { it.tempRootModSmartThermalMonsterTitle },
        subtitleProvider = { it.tempRootModSmartThermalMonsterDesc },
        descProvider = { it.tempRootModSmartThermalMonsterDesc },
        noteProvider = { it.tempRootModSmartThermalMonsterNote },
    ),
    ExtraCatalogItem(
        id = "vivo_iqoo_thermal_killer",
        kind = ExtraKind.MODULE,
        version = "v2.9.12-unlock",
        fileName = "vivo_iqoo_thermal_killer_v2.9.12_unlock.zip",
        vectorIcon = AppIcons.Flame,
        iconTint = Color(0xFFEA580C),
        assetPath = "temproot_modules/vivo_iqoo_thermal_killer_v2.9.12_unlock.zip",
        titleProvider = { it.tempRootModThermalTitle },
        subtitleProvider = { it.tempRootModThermalDesc },
        descProvider = { it.tempRootModThermalDesc },
        noteProvider = { it.tempRootModThermalNote },
    ),
    ExtraCatalogItem(
        id = "ksu_antimagica_fix",
        kind = ExtraKind.MODULE,
        version = "v1.0-multi",
        fileName = "ksu_antimagica_fix_v1.0_multi_vi.zip",
        vectorIcon = AppIcons.Shield,
        iconTint = Color(0xFF16A34A),
        assetPath = "temproot_modules/ksu_antimagica_fix_v1.0_multi_vi.zip",
        titleProvider = { it.tempRootModAntiMagicaTitle },
        subtitleProvider = { it.tempRootModAntiMagicaDesc },
        descProvider = { it.tempRootModAntiMagicaDesc },
        noteProvider = { it.tempRootModAntiMagicaNote },
    ),
)

@Composable
fun MiuixExtrasTab(
    listState: LazyListState,
    contentPadding: PaddingValues,
    onOpenItem: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    var ksuHideEnabled by remember {
        mutableStateOf(HookPreferences.isExtraKsuHideJailbreakEnabled(context, service))
    }
    val apkItems = remember { EXTRA_CATALOG_ITEMS.filter { it.kind == ExtraKind.APK } }
    val moduleItems = remember { EXTRA_CATALOG_ITEMS.filter { it.kind == ExtraKind.MODULE } }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 10.dp,
            bottom = contentPadding.calculateBottomPadding() + 20.dp,
            start = 12.dp,
            end = 12.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "extras_hooks_section") {
            SmallTitle(text = strings.extrasHooksSection)
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenItem(EXTRA_HOOK_KSU_HIDE_JAILBREAK) }
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color(0xFF4F46E5).copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = AppIcons.Shield,
                            contentDescription = null,
                            tint = Color(0xFF4F46E5),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = strings.extrasKsuHideTitle,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(0xFF16A34A).copy(alpha = 0.16f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = strings.badgeNew,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF16A34A),
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = strings.extrasKsuHideSubtitle,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = ksuHideEnabled,
                        onCheckedChange = { checked ->
                            ksuHideEnabled = checked
                            HookPreferences.setExtraKsuHideJailbreakEnabled(
                                context,
                                OriginHooksApplication.currentService,
                                checked,
                            )
                        },
                    )
                }
            }
        }

        if (apkItems.isNotEmpty()) {
            item(key = "extras_apps_section") {
                SmallTitle(text = strings.extrasAppsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    apkItems.forEachIndexed { idx, item ->
                        ExtraCatalogRow(
                            item = item,
                            strings = strings,
                            onClick = { onOpenItem(item.id) },
                        )
                        if (idx < apkItems.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }
        }

        if (moduleItems.isNotEmpty()) {
            item(key = "extras_modules_section") {
                SmallTitle(text = strings.extrasModulesSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    moduleItems.forEachIndexed { idx, item ->
                        ExtraCatalogRow(
                            item = item,
                            strings = strings,
                            onClick = { onOpenItem(item.id) },
                        )
                        if (idx < moduleItems.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtraCatalogIcon(
    item: ExtraCatalogItem,
    size: Dp,
    cornerRadius: Dp,
) {
    val drawableRes = item.drawableIconRes
    if (drawableRes != null) {
        Image(
            painter = painterResource(id = drawableRes),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius)),
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
                .background(item.iconTint.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = item.vectorIcon ?: AppIcons.CubeBox,
                contentDescription = null,
                tint = item.iconTint,
                modifier = Modifier.size(size * 0.56f),
            )
        }
    }
}

@Composable
private fun ExtraCatalogRow(
    item: ExtraCatalogItem,
    strings: AppStrings,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExtraCatalogIcon(
            item = item,
            size = 42.dp,
            cornerRadius = 11.dp,
        )
        Spacer(Modifier.width(13.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = item.titleProvider(strings),
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.13f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = item.version,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
                item.badgeProvider?.invoke(strings)?.let { badgeLabel ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color(0xFF16A34A).copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = badgeLabel,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF16A34A),
                        )
                    }
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = item.subtitleProvider(strings),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = AppIcons.ChevronRight,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.size(20.dp),
        )
    }
}

private data class DeployResult(
    val success: Boolean,
    val log: String,
)

private data class ExtraGitHubReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val htmlUrl: String,
    val apkFileName: String?,
    val apkDownloadUrl: String?,
    val publishedDate: String,
)

@Composable
fun ExtraItemDetailScreen(
    itemId: String,
    onBack: () -> Unit,
) {
    if (itemId == EXTRA_HOOK_KSU_HIDE_JAILBREAK) {
        ExtraKsuHideJailbreakDetailScreen(onBack = onBack)
        return
    }
    val item = remember(itemId) { EXTRA_CATALOG_ITEMS.firstOrNull { it.id == itemId } }
    if (item == null) {
        onBack()
        return
    }

    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var busyAction by remember { mutableStateOf<String?>(null) } // "download", "export", "deploy"
    var downloadProgress by remember { mutableIntStateOf(-1) }
    var operationLog by remember { mutableStateOf("") }

    var installedVersion by remember(item.id) {
        mutableStateOf(item.packageName?.let { readInstalledPackageVersion(context, it) })
    }
    var checkingUpdate by remember(item.id) { mutableStateOf(false) }
    var latestRelease by remember(item.id) { mutableStateOf<ExtraGitHubReleaseInfo?>(null) }
    var updateCheckError by remember(item.id) { mutableStateOf<String?>(null) }

    fun triggerUpdateCheck(showToastOnResult: Boolean) {
        val apiUrl = item.githubLatestReleaseApiUrl ?: return
        if (checkingUpdate) return
        checkingUpdate = true
        updateCheckError = null
        scope.launch {
            val currentInstalled = withContext(Dispatchers.IO) {
                item.packageName?.let { readInstalledPackageVersion(context, it) }
            }
            val result = withContext(Dispatchers.IO) {
                fetchExtraLatestGitHubRelease(apiUrl)
            }
            installedVersion = currentInstalled
            checkingUpdate = false
            if (result.isSuccess) {
                val rel = result.getOrThrow()
                latestRelease = rel
                if (showToastOnResult) {
                    val hasUpdate = currentInstalled != null && compareExtraVersions(currentInstalled, rel.tagName) < 0
                    val msg = when {
                        hasUpdate -> "${strings.extrasUpdateAvailableLabel}: ${rel.tagName}"
                        currentInstalled != null -> "${strings.extrasUpToDateLabel} (${rel.tagName})"
                        else -> "${strings.extrasLatestVerLabel}: ${rel.tagName}"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            } else {
                val errMsg = result.exceptionOrNull()?.message ?: "network error"
                updateCheckError = errMsg
                if (showToastOnResult) {
                    Toast.makeText(context, "${strings.extrasUpdateCheckFailed}: $errMsg", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    LaunchedEffect(item.id) {
        if (item.githubLatestReleaseApiUrl != null) {
            triggerUpdateCheck(showToastOnResult = false)
        }
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = item.titleProvider(strings),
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
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header Card (Icon + Name + Version + Kind)
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ExtraCatalogIcon(
                            item = item,
                            size = 56.dp,
                            cornerRadius = 14.dp,
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.titleProvider(strings),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = latestRelease?.tagName ?: item.version,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.primary,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = if (item.kind == ExtraKind.APK) {
                                            strings.extrasApkBadge
                                        } else {
                                            strings.extrasModuleBadge
                                        },
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Purpose & Notes
            item {
                SmallTitle(text = strings.extrasPurposeSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    ) {
                        Text(
                            text = item.descProvider(strings),
                            style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider()
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = item.noteProvider(strings),
                            style = MiuixTheme.textStyles.body2,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.primary,
                        )
                    }
                }
            }

            // Live GitHub Update Check Section (for partner APKs with GitHub Releases API)
            if (item.githubLatestReleaseApiUrl != null) {
                item {
                    val rel = latestRelease
                    val hasUpdate = rel != null && installedVersion != null &&
                        compareExtraVersions(installedVersion!!, rel.tagName) < 0
                    val isUpToDate = rel != null && installedVersion != null && !hasUpdate
                    SmallTitle(text = strings.extrasUpdateSection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = strings.extrasInstalledVerLabel,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Text(
                                    text = installedVersion?.let { v ->
                                        if (v.startsWith("v", ignoreCase = true)) v else "v$v"
                                    } ?: strings.extrasNotInstalledLabel,
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (installedVersion != null) {
                                        MiuixTheme.colorScheme.onSurface
                                    } else {
                                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    },
                                )
                            }
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = strings.extrasLatestVerLabel,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                val latestText = when {
                                    checkingUpdate && rel == null -> strings.extrasCheckingUpdateBtn
                                    rel != null -> buildString {
                                        append(rel.tagName)
                                        if (rel.publishedDate.isNotEmpty()) append(" · ").append(rel.publishedDate)
                                    }
                                    updateCheckError != null -> strings.extrasUpdateCheckFailed
                                    else -> item.version
                                }
                                Text(
                                    text = latestText,
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when {
                                        hasUpdate -> Color(0xFF16A34A)
                                        updateCheckError != null && rel == null -> Color(0xFFD97706)
                                        else -> MiuixTheme.colorScheme.primary
                                    },
                                )
                            }
                            if (hasUpdate || isUpToDate) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (hasUpdate) {
                                                Color(0xFF16A34A).copy(alpha = 0.14f)
                                            } else {
                                                MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)
                                            },
                                        )
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = if (hasUpdate) {
                                            "${strings.extrasUpdateAvailableLabel}: ${rel!!.tagName}"
                                        } else {
                                            strings.extrasUpToDateLabel
                                        },
                                        style = MiuixTheme.textStyles.footnote1,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (hasUpdate) Color(0xFF16A34A) else MiuixTheme.colorScheme.primary,
                                    )
                                }
                            }
                            TextButton(
                                text = if (checkingUpdate) strings.extrasCheckingUpdateBtn else strings.extrasCheckUpdateBtn,
                                enabled = !checkingUpdate && busyAction == null,
                                onClick = { triggerUpdateCheck(showToastOnResult = true) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // Download / Deploy Section
            item {
                SmallTitle(text = strings.extrasDownloadSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (item.kind == ExtraKind.APK) {
                            val resolvedRawUrl = latestRelease?.apkDownloadUrl ?: item.githubRawUrl.orEmpty()
                            val resolvedFileName = latestRelease?.apkFileName ?: item.fileName
                            val pageUrl = latestRelease?.htmlUrl ?: item.githubPageUrl ?: item.githubRepoUrl ?: resolvedRawUrl

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                                    .clickable { openUrlInBrowser(context, pageUrl) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = strings.extrasGithubLinkLabel,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = resolvedFileName,
                                        fontSize = 12.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = MiuixTheme.colorScheme.primary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Icon(
                                    imageVector = AppIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }

                            val dlLabel = if (busyAction == "download") {
                                if (downloadProgress in 0..100) {
                                    "${strings.extrasDownloadingBtn} ($downloadProgress%)"
                                } else {
                                    strings.extrasDownloadingBtn
                                }
                            } else if (latestRelease?.apkDownloadUrl != null) {
                                "${strings.extrasDownloadLatestBtn} (${latestRelease!!.tagName})"
                            } else {
                                strings.extrasDownloadBtn
                            }

                            TextButton(
                                text = dlLabel,
                                enabled = busyAction == null && resolvedRawUrl.isNotBlank(),
                                onClick = {
                                    busyAction = "download"
                                    downloadProgress = 0
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            downloadUrlToDownloads(
                                                context = context,
                                                urlStr = resolvedRawUrl,
                                                fileName = resolvedFileName,
                                                mimeType = "application/vnd.android.package-archive",
                                                onProgress = { pct ->
                                                    downloadProgress = pct
                                                },
                                            )
                                        }
                                        busyAction = null
                                        downloadProgress = -1
                                        if (res.isSuccess) {
                                            val savedName = res.getOrThrow()
                                            operationLog = "[APK] ${strings.extrasDownloadSuccess}$savedName"
                                            Toast.makeText(
                                                context,
                                                "${strings.extrasDownloadSuccess}$savedName",
                                                Toast.LENGTH_LONG,
                                            ).show()
                                        } else {
                                            val err = res.exceptionOrNull()?.message ?: "unknown error"
                                            operationLog = "[APK ERROR] $err"
                                            Toast.makeText(
                                                context,
                                                "${strings.extrasDownloadFailed}: $err",
                                                Toast.LENGTH_LONG,
                                            ).show()
                                        }
                                    }
                                },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                modifier = Modifier.fillMaxWidth(),
                            )

                            TextButton(
                                text = strings.extrasOpenBrowserBtn,
                                enabled = busyAction == null && pageUrl.isNotBlank(),
                                onClick = { openUrlInBrowser(context, pageUrl) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            // Module ZIP (bundled in APK assets)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Download/${item.fileName}",
                                        fontSize = 12.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "/data/adb/modules/${item.id}",
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }

                            TextButton(
                                text = if (busyAction == "export") strings.tempRootExportingBtn else strings.tempRootExportBtn,
                                enabled = busyAction == null,
                                onClick = {
                                    busyAction = "export"
                                    scope.launch {
                                        val exported = withContext(Dispatchers.IO) {
                                            exportBundledModuleToDownloads(context, item)
                                        }
                                        busyAction = null
                                        if (exported.isSuccess) {
                                            val savedName = exported.getOrThrow()
                                            operationLog = "[ZIP] ${strings.tempRootExportSuccess}$savedName"
                                            Toast.makeText(
                                                context,
                                                "${strings.tempRootExportSuccess}$savedName",
                                                Toast.LENGTH_LONG,
                                            ).show()
                                        } else {
                                            val errMsg = exported.exceptionOrNull()?.message ?: "unknown error"
                                            operationLog = "[ZIP ERROR] $errMsg"
                                            Toast.makeText(
                                                context,
                                                "${strings.tempRootExportFailed}: $errMsg",
                                                Toast.LENGTH_LONG,
                                            ).show()
                                        }
                                    }
                                },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                modifier = Modifier.fillMaxWidth(),
                            )

                            TextButton(
                                text = if (busyAction == "deploy") strings.tempRootDeployingBtn else strings.tempRootDeployBtn,
                                enabled = busyAction == null,
                                onClick = {
                                    busyAction = "deploy"
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            deployBundledModule(context, item)
                                        }
                                        busyAction = null
                                        operationLog = "=== ${item.titleProvider(strings)} (${item.version}) ===\n${res.log}"
                                        Toast.makeText(
                                            context,
                                            if (res.success) strings.tempRootDeploySuccess else strings.tempRootDeployFailed,
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )

                            val compApkUrl = item.companionApkRawUrl
                            val compApkName = item.companionApkFileName
                            if (!compApkUrl.isNullOrBlank() && !compApkName.isNullOrBlank()) {
                                val compPageUrl = item.companionApkPageUrl ?: compApkUrl
                                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                                        .clickable { openUrlInBrowser(context, compPageUrl) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = strings.extrasCompanionApkLabel,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = compApkName,
                                            fontSize = 12.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = MiuixTheme.colorScheme.primary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        imageVector = AppIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }

                                val compDlLabel = if (busyAction == "download") {
                                    if (downloadProgress in 0..100) {
                                        "${strings.extrasDownloadingBtn} ($downloadProgress%)"
                                    } else {
                                        strings.extrasDownloadingBtn
                                    }
                                } else {
                                    strings.extrasDownloadCompanionApkBtn
                                }

                                TextButton(
                                    text = compDlLabel,
                                    enabled = busyAction == null,
                                    onClick = {
                                        busyAction = "download"
                                        downloadProgress = 0
                                        scope.launch {
                                            val res = withContext(Dispatchers.IO) {
                                                downloadUrlToDownloads(
                                                    context = context,
                                                    urlStr = compApkUrl,
                                                    fileName = compApkName,
                                                    mimeType = "application/vnd.android.package-archive",
                                                    onProgress = { pct -> downloadProgress = pct },
                                                )
                                            }
                                            busyAction = null
                                            downloadProgress = -1
                                            if (res.isSuccess) {
                                                val savedName = res.getOrThrow()
                                                operationLog = "[APK] ${strings.extrasDownloadSuccess}$savedName"
                                                Toast.makeText(
                                                    context,
                                                    "${strings.extrasDownloadSuccess}$savedName",
                                                    Toast.LENGTH_LONG,
                                                ).show()
                                            } else {
                                                val err = res.exceptionOrNull()?.message ?: "unknown error"
                                                operationLog = "[APK ERROR] $err"
                                                Toast.makeText(
                                                    context,
                                                    "${strings.extrasDownloadFailed}: $err",
                                                    Toast.LENGTH_LONG,
                                                ).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }

            if (operationLog.isNotBlank()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SmallTitle(text = strings.tempRootLogSection)
                        TextButton(
                            text = strings.tempRootClearLogBtn,
                            onClick = { operationLog = "" },
                        )
                    }
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = operationLog,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            color = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun openUrlInBrowser(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

private fun readInstalledPackageVersion(context: Context, packageName: String): String? =
    runCatching {
        val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(packageName, 0)
        }
        pi.versionName?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

private fun compareExtraVersions(a: String, b: String): Int {
    val numsA = Regex("\\d+").findAll(a).mapNotNull { it.value.toIntOrNull() }.toList()
    val numsB = Regex("\\d+").findAll(b).mapNotNull { it.value.toIntOrNull() }.toList()
    val n = maxOf(numsA.size, numsB.size)
    for (i in 0 until n) {
        val va = numsA.getOrElse(i) { 0 }
        val vb = numsB.getOrElse(i) { 0 }
        if (va != vb) return va.compareTo(vb)
    }
    return 0
}

private fun fetchExtraLatestGitHubRelease(apiUrl: String): Result<ExtraGitHubReleaseInfo> {
    return runCatching {
        val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "OriginHooks-Android")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) error("HTTP $code")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name").trim().ifEmpty { error("Missing tag_name") }
            val name = json.optString("name").trim().ifEmpty { tag }
            val htmlUrl = json.optString("html_url").trim()
            val publishedRaw = json.optString("published_at").trim()
            val publishedDate = if (publishedRaw.length >= 10) publishedRaw.substring(0, 10) else ""
            var apkName: String? = null
            var apkUrl: String? = null
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val aName = asset.optString("name")
                    val aUrl = asset.optString("browser_download_url")
                    if (aName.endsWith(".apk", ignoreCase = true) && aUrl.isNotBlank()) {
                        apkName = aName
                        apkUrl = aUrl
                        break
                    }
                }
            }
            ExtraGitHubReleaseInfo(
                tagName = tag,
                releaseName = name,
                htmlUrl = htmlUrl,
                apkFileName = apkName,
                apkDownloadUrl = apkUrl,
                publishedDate = publishedDate,
            )
        } finally {
            conn.disconnect()
        }
    }
}

private fun downloadUrlToDownloads(
    context: Context,
    urlStr: String,
    fileName: String,
    mimeType: String,
    onProgress: (Int) -> Unit,
): Result<String> {
    return runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "OriginHooks-Android")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                error("HTTP $code")
            }
            val totalBytes = conn.contentLengthLong
            conn.inputStream.use { input ->
                saveStreamToDownloads(
                    context = context,
                    fileName = fileName,
                    mimeType = mimeType,
                ) { out ->
                    val buf = ByteArray(16 * 1024)
                    var readTotal = 0L
                    var lastPct = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        readTotal += n
                        if (totalBytes > 0L) {
                            val pct = ((readTotal * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                }
            }
            fileName
        } finally {
            conn.disconnect()
        }
    }
}

private fun exportBundledModuleToDownloads(
    context: Context,
    item: ExtraCatalogItem,
): Result<String> {
    val assetPath = item.assetPath ?: return Result.failure(IllegalStateException("Missing assetPath"))
    return runCatching {
        context.assets.open(assetPath).use { input ->
            saveStreamToDownloads(
                context = context,
                fileName = item.fileName,
                mimeType = "application/zip",
            ) { out ->
                input.copyTo(out)
            }
        }
        item.fileName
    }
}

private fun saveStreamToDownloads(
    context: Context,
    fileName: String,
    mimeType: String,
    writer: (java.io.OutputStream) -> Unit,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        runCatching {
            resolver.delete(
                collection,
                "${MediaStore.Downloads.DISPLAY_NAME} = ?",
                arrayOf(fileName),
            )
        }
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values)
            ?: error("MediaStore insert returned null")
        try {
            resolver.openOutputStream(uri)?.use(writer)
                ?: error("Cannot open output stream for Download")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    } else {
        @Suppress("DEPRECATION")
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!dir.exists()) dir.mkdirs()
        val outFile = File(dir, fileName)
        FileOutputStream(outFile).use(writer)
    }
}

private fun deployBundledModule(
    context: Context,
    item: ExtraCatalogItem,
): DeployResult {
    val assetPath = item.assetPath ?: return DeployResult(false, "Missing assetPath")
    val cachedZip = File(context.cacheDir, item.fileName)
    return runCatching {
        context.assets.open(assetPath).use { input ->
            FileOutputStream(cachedZip).use { output ->
                input.copyTo(output)
            }
        }
        val safeSrc = cachedZip.absolutePath.replace("'", "'\\''")
        val safeId = item.id.replace("'", "'\\''")
        val tmpZip = "/data/local/tmp/originhooks_mod_${item.id}.zip"

        // Note: NEVER uses recursive force-delete in root commands; only removes the single temp ZIP.
        val script = """
            SRC='$safeSrc'
            MOD_ID='$safeId'
            TMPZIP='$tmpZip'
            cp -f "${'$'}SRC" "${'$'}TMPZIP" || { echo "Khong the sao chep file zip tam"; exit 1; }
            chmod 0644 "${'$'}TMPZIP"

            KSUD=""
            if [ -x /data/adb/ksu/bin/ksud ]; then
                KSUD="/data/adb/ksu/bin/ksud"
            elif command -v ksud >/dev/null 2>&1; then
                KSUD="${'$'}(command -v ksud)"
            fi

            APD=""
            if [ -x /data/adb/ap/bin/apd ]; then
                APD="/data/adb/ap/bin/apd"
            elif command -v apd >/dev/null 2>&1; then
                APD="${'$'}(command -v apd)"
            fi

            RC=0
            if [ -n "${'$'}KSUD" ]; then
                echo "> Cai dat qua KernelSU (${'$'}KSUD module install)..."
                "${'$'}KSUD" module install "${'$'}TMPZIP"
                RC=${'$'}?
            elif [ -n "${'$'}APD" ]; then
                echo "> Cai dat qua APatch (${'$'}APD module install)..."
                "${'$'}APD" module install "${'$'}TMPZIP"
                RC=${'$'}?
            elif command -v magisk >/dev/null 2>&1; then
                echo "> Cai dat qua Magisk (magisk --install-module)..."
                magisk --install-module "${'$'}TMPZIP"
                RC=${'$'}?
            else
                echo "> Khong thay ksud/apd/magisk — giai nen truc tiep vao /data/adb/modules/${'$'}MOD_ID..."
                TARGET="/data/adb/modules/${'$'}MOD_ID"
                mkdir -p "${'$'}TARGET"
                unzip -o "${'$'}TMPZIP" -x "META-INF/*" -d "${'$'}TARGET"
                RC=${'$'}?
                if [ "${'$'}RC" -eq 0 ]; then
                    for f in service.sh late-load.sh post-fs-data.sh action.sh uninstall.sh start_temproot.sh stop_temproot.sh logdump.sh vrkiller bin/vfcs_boost core/bin/vfcs_boost core/bin/scr_snap; do
                        [ -f "${'$'}TARGET/${'$'}f" ] && chmod 0755 "${'$'}TARGET/${'$'}f"
                    done
                fi
            fi

            rm -f "${'$'}TMPZIP"
            exit ${'$'}RC
        """.trimIndent()

        val result = RootShellHelper.execScript(script, timeoutSec = 60L)
        val output = result.output.trim()
        cachedZip.delete()
        DeployResult(
            success = result.isSuccess,
            log = output.ifBlank { if (result.isSuccess) "OK (exit 0)" else "Failed (exit ${result.exitCode})" },
        )
    }.getOrElse { err ->
        cachedZip.delete()
        DeployResult(success = false, log = err.message ?: "Unknown deployment error")
    }
}

private data class DetectedKsuManager(
    val packageName: String,
    val label: String,
    val inScope: Boolean,
)

@Composable
private fun ExtraKsuHideJailbreakDetailScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scope = rememberCoroutineScope()
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var enabled by remember {
        mutableStateOf(HookPreferences.isExtraKsuHideJailbreakEnabled(context, service))
    }
    var detectedManagers by remember { mutableStateOf<List<DetectedKsuManager>>(emptyList()) }
    var scanning by remember { mutableStateOf(true) }
    var forceStopping by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        detectedManagers = withContext(Dispatchers.IO) {
            detectInstalledKsuManagers(context)
        }
        scanning = false
    }

    BackHandler(onBack = onBack)

    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.extrasKsuHideTitle,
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
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.extrasKsuHideToggleTitle,
                        summary = strings.extrasKsuHideToggleDesc,
                        checked = enabled,
                        onCheckedChange = { checked ->
                            enabled = checked
                            HookPreferences.setExtraKsuHideJailbreakEnabled(
                                context,
                                OriginHooksApplication.currentService,
                                checked,
                            )
                        },
                    )
                }
            }

            item {
                val warnRed = Color(0xFFDC2626)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(warnRed.copy(alpha = 0.10f))
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Text(
                            text = "⚠ ${strings.extrasKsuHideWarningTitle}",
                            style = MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.Bold,
                            color = warnRed,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = strings.extrasKsuHideWarningBody,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            item {
                SmallTitle(text = strings.extrasKsuHideDetectedSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    if (scanning) {
                        BasicComponent {
                            Text(
                                text = strings.sbDtLoadingApps,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    } else if (detectedManagers.isEmpty()) {
                        BasicComponent {
                            Text(
                                text = strings.extrasKsuHideNoManagerFound,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    } else {
                        detectedManagers.forEachIndexed { idx, mgr ->
                            if (idx > 0) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mgr.label,
                                        style = MiuixTheme.textStyles.body1,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = mgr.packageName,
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (mgr.inScope) {
                                        strings.extrasKsuHideScopeGranted
                                    } else {
                                        strings.extrasKsuHideScopeMissing
                                    },
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (mgr.inScope) activeGreen else warnAmber,
                                )
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Box(modifier = Modifier.padding(14.dp)) {
                            TextButton(
                                text = strings.extrasKsuHideForceStopBtn,
                                enabled = !forceStopping,
                                onClick = {
                                    forceStopping = true
                                    val pkgs = detectedManagers.map { it.packageName }
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            val cmds = pkgs.map { "am force-stop $it" }.toTypedArray()
                                            RootShellHelper.execCommands(*cmds)
                                        }
                                        forceStopping = false
                                        Toast.makeText(
                                            context,
                                            strings.extrasKsuHideForceStopDone,
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = strings.extrasPurposeSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Text(
                            text = strings.extrasKsuHideDesc,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider()
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = strings.extrasKsuHideNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

private fun detectInstalledKsuManagers(context: Context): List<DetectedKsuManager> {
    val pm = context.packageManager
    val grantedScopes = runCatching {
        OriginHooksApplication.currentService?.scope?.toSet().orEmpty()
    }.getOrDefault(emptySet())
    val knownSet = KsuHideJailbreakHook.KNOWN_MANAGER_PACKAGES.toHashSet()
    val found = LinkedHashMap<String, DetectedKsuManager>()

    runCatching {
        pm.getInstalledApplications(PackageManager.MATCH_ALL)
    }.getOrDefault(emptyList()).forEach { ai ->
        val pkg = ai.packageName ?: return@forEach
        val isKnown = pkg in knownSet
        val hasKsuLib = if (!isKnown && !ai.nativeLibraryDir.isNullOrBlank()) {
            runCatching { File(ai.nativeLibraryDir, "libkernelsu.so").exists() }.getOrDefault(false)
        } else {
            false
        }
        if (isKnown || hasKsuLib) {
            val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(pkg).ifBlank { pkg }
            found[pkg] = DetectedKsuManager(
                packageName = pkg,
                label = label,
                inScope = pkg in grantedScopes,
            )
        }
    }
    return found.values.sortedWith(
        compareByDescending<DetectedKsuManager> { it.inScope }
            .thenBy { it.label.lowercase() },
    )
}
