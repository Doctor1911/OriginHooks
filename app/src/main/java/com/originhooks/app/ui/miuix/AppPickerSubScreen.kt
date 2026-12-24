package com.originhooks.app.ui.miuix

import android.content.Context
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.originhooks.app.model.AppUiStyle
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.theme.LocalUiStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.Switch
import top.yukonga.miuix.kmp.basic.Text
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.ui.adaptive.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import com.originhooks.app.ui.adaptive.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

data class PickerAppItem(
    val packageName: String,
    val label: String,
    val isSystem: Boolean = false,
    val badgeText: String? = null,
    val filterFlag: Boolean = false,
)

private val sharedAppPickerIconCache = LruCache<String, ImageBitmap>(160)

/**
 * Clean single-row Miuix navigation entry that opens a dedicated full-screen App Picker.
 */
@Composable
fun AppPickerEntryRow(
    title: String,
    summary: String,
    valueText: String? = null,
    onClick: () -> Unit,
) {
    val isMaterial = LocalUiStyle.current == AppUiStyle.MATERIAL
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = if (isMaterial) 18.dp else 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = if (isMaterial) MaterialTheme.typography.bodyLarge else MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = if (isMaterial) MaterialTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (summary.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = if (isMaterial) MaterialTheme.typography.bodySmall else MiuixTheme.textStyles.footnote1,
                    color = if (isMaterial) MaterialTheme.colorScheme.onSurfaceVariant else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!valueText.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            if (isMaterial) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = valueText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            } else {
                Text(
                    text = valueText,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = AppIcons.ChevronRight,
            contentDescription = null,
            tint = if (isMaterial) MaterialTheme.colorScheme.onSurfaceVariant else MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * Dedicated full-screen pure-Miuix Multi-Select App Picker sub-screen.
 */
@Composable
fun MultiAppPickerSubScreen(
    title: String,
    searchHint: String,
    selectedPackages: Set<String>,
    loadApps: suspend (Context) -> List<PickerAppItem>,
    onTogglePackage: (String, Boolean) -> Unit,
    onBack: () -> Unit,
    filterToggleTitle: String? = null,
    filterToggleSummary: String? = null,
    filterToggleDefault: Boolean = false,
    filterPredicate: ((PickerAppItem, Boolean, Boolean) -> Boolean)? = null,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var searchQuery by remember { mutableStateOf("") }
    var filterToggleOn by remember { mutableStateOf(filterToggleDefault) }
    var isLoading by remember { mutableStateOf(true) }
    var allApps by remember { mutableStateOf<List<PickerAppItem>>(emptyList()) }

    BackHandler(onBack = onBack)

    LaunchedEffect(Unit) {
        allApps = withContext(Dispatchers.IO) { loadApps(context) }
        isLoading = false
    }

    val filteredApps = remember(allApps, selectedPackages, searchQuery, filterToggleOn) {
        val q = searchQuery.trim().lowercase()
        allApps
            .filter { item ->
                val isSelected = item.packageName in selectedPackages
                val passFilter = filterPredicate?.invoke(item, filterToggleOn, isSelected) ?: true
                val passQuery = q.isEmpty() ||
                    item.label.lowercase().contains(q) ||
                    item.packageName.lowercase().contains(q)
                passFilter && passQuery
            }
            .sortedWith(
                compareByDescending<PickerAppItem> { it.packageName in selectedPackages }
                    .thenByDescending { it.badgeText != null }
                    .thenBy { it.label.lowercase() },
            )
    }

    val activeGreen = Color(0xFF2E9E5B)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = "$title (${selectedPackages.size})",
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
                top = innerPadding.calculateTopPadding() + 10.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "picker_controls") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    PickerSearchBar(
                        query = searchQuery,
                        hint = searchHint,
                        onQueryChange = { searchQuery = it },
                    )
                    if (filterToggleTitle != null) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = filterToggleTitle,
                            summary = filterToggleSummary,
                            checked = filterToggleOn,
                            onCheckedChange = { filterToggleOn = it },
                        )
                    }
                }
            }

            if (isLoading) {
                item(key = "picker_loading") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        BasicComponent {
                            Text(
                                text = strings.fcmLoadingApps,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            } else if (filteredApps.isEmpty()) {
                item(key = "picker_empty") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        BasicComponent {
                            Text(
                                text = strings.fcmNoAppsFound,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            } else {
                items(items = filteredApps, key = { it.packageName }) { item ->
                    val checked = item.packageName in selectedPackages
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onTogglePackage(item.packageName, !checked) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SharedAppIcon(packageName = item.packageName)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = item.label,
                                        style = MiuixTheme.textStyles.body1,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (!item.badgeText.isNullOrBlank()) {
                                        Spacer(Modifier.width(6.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(activeGreen.copy(alpha = 0.14f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = item.badgeText,
                                                style = MiuixTheme.textStyles.footnote2,
                                                fontWeight = FontWeight.SemiBold,
                                                color = activeGreen,
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = item.packageName,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Switch(
                                checked = checked,
                                onCheckedChange = { onTogglePackage(item.packageName, it) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dedicated full-screen pure-Miuix Single-Select App Picker sub-screen.
 */
@Composable
fun SingleAppPickerSubScreen(
    title: String,
    searchHint: String,
    selectedPackage: String,
    loadApps: suspend (Context) -> List<PickerAppItem>,
    onSelectPackage: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var searchQuery by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(true) }
    var allApps by remember { mutableStateOf<List<PickerAppItem>>(emptyList()) }

    BackHandler(onBack = onBack)

    LaunchedEffect(Unit) {
        allApps = withContext(Dispatchers.IO) { loadApps(context) }
        isLoading = false
    }

    val filteredApps = remember(allApps, selectedPackage, searchQuery) {
        val q = searchQuery.trim().lowercase()
        allApps
            .filter { item ->
                q.isEmpty() ||
                    item.label.lowercase().contains(q) ||
                    item.packageName.lowercase().contains(q)
            }
            .sortedWith(
                compareByDescending<PickerAppItem> { it.packageName == selectedPackage }
                    .thenBy { it.label.lowercase() },
            )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = title,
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
                top = innerPadding.calculateTopPadding() + 10.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "single_picker_search") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    PickerSearchBar(
                        query = searchQuery,
                        hint = searchHint,
                        onQueryChange = { searchQuery = it },
                    )
                }
            }

            if (isLoading) {
                item(key = "single_picker_loading") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        BasicComponent {
                            Text(
                                text = strings.fcmLoadingApps,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            } else if (filteredApps.isEmpty()) {
                item(key = "single_picker_empty") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        BasicComponent {
                            Text(
                                text = strings.fcmNoAppsFound,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            } else {
                items(items = filteredApps, key = { it.packageName }) { item ->
                    val isSelected = item.packageName == selectedPackage
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectPackage(item.packageName)
                                    onBack()
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SharedAppIcon(packageName = item.packageName)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.label,
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = item.packageName,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (isSelected) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "✓",
                                    style = MiuixTheme.textStyles.title3,
                                    fontWeight = FontWeight.Bold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerSearchBar(
    query: String,
    hint: String,
    onQueryChange: (String) -> Unit,
) {
    val strings = LocalAppStrings.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .border(
                width = 1.dp,
                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                shape = RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = AppIcons.Search,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = hint,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MiuixTheme.textStyles.body2.copy(
                    color = MiuixTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onQueryChange("") }
                    .padding(4.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Close,
                    contentDescription = strings.cancel,
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun SharedAppIcon(packageName: String) {
    val context = LocalContext.current
    val bmp by produceState<ImageBitmap?>(
        initialValue = sharedAppPickerIconCache.get(packageName),
        key1 = packageName,
    ) {
        if (value == null) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    context.packageManager.getApplicationIcon(packageName)
                        .toBitmap(96, 96)
                        .asImageBitmap()
                }.getOrNull()
            }
            if (loaded != null) {
                sharedAppPickerIconCache.put(packageName, loaded)
                value = loaded
            }
        }
    }
    if (bmp != null) {
        Image(
            bitmap = bmp!!,
            contentDescription = null,
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp)),
        )
    } else {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
        )
    }
}
