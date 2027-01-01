package com.originhooks.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.data.DevTestFilter
import com.originhooks.app.data.DevTestRecord
import com.originhooks.app.data.DevTestStatus
import com.originhooks.app.data.DevTestStore
import com.originhooks.app.model.FeatureRuntimeState

private val QaOkColor = Color(0xFF10B981)
private val QaFailColor = Color(0xFFEF4444)
private val QaNoteColor = Color(0xFFF59E0B)
private val QaNeutralTint = Color(0xFF64748B)

@Composable
fun DevTestSummaryBar(
    allDevItems: List<FeatureRuntimeState>,
    records: Map<String, DevTestRecord>,
    selectedFilter: DevTestFilter,
    onSelectFilter: (DevTestFilter) -> Unit,
    subTextColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current

    val okCount = allDevItems.count { records[it.feature.id]?.status == DevTestStatus.OK }
    val failCount = allDevItems.count { records[it.feature.id]?.status == DevTestStatus.FAIL }
    val untestedCount = allDevItems.size - okCount - failCount

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                QaStatDot(text = "✓ $okCount", color = QaOkColor)
                QaStatDot(text = "✕ $failCount", color = QaFailColor)
                QaStatDot(text = "○ $untestedCount", color = subTextColor)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(accentColor.copy(alpha = 0.14f))
                    .clickable {
                        DevTestStore.persistAndExportAsync(context, records, strings)
                        val report = DevTestStore.buildPlainTextSummary(records, strings)
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("OriginHooks Dev Test", report))
                        Toast.makeText(context, strings.devTestCopiedToast, Toast.LENGTH_SHORT).show()
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = strings.devTestCopyReport,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            QaFilterChip(
                label = "${strings.devTestAll} (${allDevItems.size})",
                selected = selectedFilter == DevTestFilter.ALL,
                selectedColor = accentColor,
                unselectedTextColor = subTextColor,
                onClick = { onSelectFilter(DevTestFilter.ALL) },
            )
            QaFilterChip(
                label = "${strings.devTestUntested} ($untestedCount)",
                selected = selectedFilter == DevTestFilter.UNTESTED,
                selectedColor = QaNeutralTint,
                unselectedTextColor = subTextColor,
                onClick = { onSelectFilter(DevTestFilter.UNTESTED) },
            )
            QaFilterChip(
                label = "${strings.devTestOk} ($okCount)",
                selected = selectedFilter == DevTestFilter.OK,
                selectedColor = QaOkColor,
                unselectedTextColor = subTextColor,
                onClick = { onSelectFilter(DevTestFilter.OK) },
            )
            QaFilterChip(
                label = "${strings.devTestFail} ($failCount)",
                selected = selectedFilter == DevTestFilter.FAIL,
                selectedColor = QaFailColor,
                unselectedTextColor = subTextColor,
                onClick = { onSelectFilter(DevTestFilter.FAIL) },
            )
        }

        Text(
            text = "${strings.devTestSavedPathHint}: /sdcard/${DevTestStore.PUBLIC_RELATIVE_DISPLAY}",
            fontSize = 11.sp,
            color = subTextColor.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun DevTestItemActionStrip(
    record: DevTestRecord,
    subTextColor: Color,
    onSetStatus: (DevTestStatus) -> Unit,
    onOpenNote: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val isOk = record.status == DevTestStatus.OK
    val isFail = record.status == DevTestStatus.FAIL
    val hasNote = record.note.isNotBlank()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QaStatusPill(
                label = "✓ ${strings.devTestOk}",
                selected = isOk,
                activeColor = QaOkColor,
                inactiveTextColor = subTextColor,
                onClick = {
                    onSetStatus(if (isOk) DevTestStatus.UNTESTED else DevTestStatus.OK)
                },
            )
            QaStatusPill(
                label = "✕ ${strings.devTestFail}",
                selected = isFail,
                activeColor = QaFailColor,
                inactiveTextColor = subTextColor,
                onClick = {
                    onSetStatus(if (isFail) DevTestStatus.UNTESTED else DevTestStatus.FAIL)
                },
            )
            Spacer(Modifier.weight(1f))
            QaStatusPill(
                label = if (hasNote) "✎ ${strings.devTestNote} ●" else "✎ ${strings.devTestNote}",
                selected = hasNote,
                activeColor = QaNoteColor,
                inactiveTextColor = subTextColor,
                onClick = onOpenNote,
            )
        }
        if (hasNote) {
            val noteTint = when (record.status) {
                DevTestStatus.FAIL -> QaFailColor
                DevTestStatus.OK -> QaOkColor
                DevTestStatus.UNTESTED -> QaNoteColor
            }
            Text(
                text = "“${record.note}”",
                fontSize = 11.5.sp,
                color = noteTint.copy(alpha = 0.92f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onOpenNote)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
fun DevTestNoteDialog(
    featureTitle: String,
    initialNote: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    var text by remember(initialNote) { mutableStateOf(initialNote) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "${strings.devTestNoteTitle}: $featureTitle",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(strings.devTestNoteHint) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }) {
                Text(strings.devTestSave, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            Row {
                if (initialNote.isNotBlank()) {
                    TextButton(onClick = { onSave("") }) {
                        Text(strings.devTestClearNote, color = QaFailColor)
                    }
                    Spacer(Modifier.width(4.dp))
                }
                TextButton(onClick = onDismiss) {
                    Text(strings.cancel)
                }
            }
        },
    )
}

fun filterDevTestItems(
    items: List<FeatureRuntimeState>,
    records: Map<String, DevTestRecord>,
    filter: DevTestFilter,
): List<FeatureRuntimeState> = when (filter) {
    DevTestFilter.ALL -> items
    DevTestFilter.OK -> items.filter { records[it.feature.id]?.status == DevTestStatus.OK }
    DevTestFilter.FAIL -> items.filter { records[it.feature.id]?.status == DevTestStatus.FAIL }
    DevTestFilter.UNTESTED -> items.filter {
        (records[it.feature.id]?.status ?: DevTestStatus.UNTESTED) == DevTestStatus.UNTESTED
    }
}

@Composable
private fun QaStatDot(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = color,
        )
    }
}

@Composable
private fun QaFilterChip(
    label: String,
    selected: Boolean,
    selectedColor: Color,
    unselectedTextColor: Color,
    onClick: () -> Unit,
) {
    val bg = if (selected) selectedColor.copy(alpha = 0.18f) else Color.Transparent
    val border = if (selected) selectedColor.copy(alpha = 0.65f) else unselectedTextColor.copy(alpha = 0.28f)
    val fg = if (selected) selectedColor else unselectedTextColor

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
        )
    }
}

@Composable
private fun QaStatusPill(
    label: String,
    selected: Boolean,
    activeColor: Color,
    inactiveTextColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) activeColor.copy(alpha = 0.18f) else Color.Transparent,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) activeColor.copy(alpha = 0.78f) else inactiveTextColor.copy(alpha = 0.30f),
        ),
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) activeColor else inactiveTextColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}
