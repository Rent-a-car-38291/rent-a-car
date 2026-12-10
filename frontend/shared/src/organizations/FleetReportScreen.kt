package com.avans.rentacar.organizations

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.avans.rentacar.api.Api
import com.avans.rentacar.api.ApiError
import com.avans.rentacar.components.AcidChip
import com.avans.rentacar.components.ErrorBanner
import com.avans.rentacar.components.OutlineCard
import com.avans.rentacar.components.PrimaryButton
import com.avans.rentacar.components.SecondaryButton
import com.avans.rentacar.files.rememberCsvSaver
import com.avans.rentacar.theme.AcidShapes
import com.avans.rentacar.theme.AcidTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val TableBreakpoint = 720.dp

@Composable
fun FleetReportScreen(api: Api, organizationId: Int, onBack: () -> Unit) {
    var rows by remember { mutableStateOf<List<ReportRow>?>(null) }
    var error by remember { mutableStateOf<ApiError?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var sort by remember { mutableStateOf(ReportSort()) }
    var downloading by remember { mutableStateOf(false) }
    val saver = rememberCsvSaver()
    val scope = rememberCoroutineScope()

    LaunchedEffect(organizationId, attempt) {
        error = null
        try {
            rows = api.report(organizationId)
        } catch (e: ApiError) {
            error = reportError(e)
        }
    }

    fun download() = scope.launch {
        downloading = true
        try {
            saver.save(reportFileName(organizationId), api.reportCsv(organizationId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            error = reportError(e)
        } catch (e: Exception) {
            error = ApiError("Couldn't save the CSV file. Try again.")
        } finally {
            downloading = false
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(AcidTheme.colors.bg)) {
        val wide = maxWidth >= TableBreakpoint
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val shown = rows?.sortedBy(sort)
            Header(organizationId, shown?.size, onBack)
            error?.let { ErrorBanner(it, api) { attempt++ } }
            when {
                shown == null -> if (error == null) Skeleton(wide)
                shown.isEmpty() -> Empty(onBack)
                else -> {
                    PrimaryButton(if (downloading) "Downloading…" else "Download CSV", { download() }, enabled = !downloading)
                    val onSort = { column: ReportColumn -> sort = sort.tap(column) }
                    if (wide) {
                        ReportTable(shown, sort, onSort)
                    } else {
                        SortChips(sort, onSort)
                        shown.forEach { ReportCard(it) }
                        ReportCard(totalsOf(shown), highlight = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(organizationId: Int, cars: Int?, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("fleet report", style = AcidTheme.type.headline)
            // shortcut: the id until the API lists my organizations (#154); show the name then
            val count = cars?.let { " · " + carCount(it) }.orEmpty()
            Text("organization #$organizationId$count", style = AcidTheme.type.mono, color = AcidTheme.colors.muted)
        }
        SecondaryButton("Back", onBack)
    }
}

@Composable
private fun Empty(onBack: () -> Unit) {
    Column(Modifier.padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("This organization has no cars yet.", style = AcidTheme.type.body)
        SecondaryButton("Back to the organization", onBack)
    }
}

private fun ReportColumn.heading(sort: ReportSort) =
    if (sort.column != this) label else "$label ${if (sort.descending) "↓" else "↑"}"

@Composable
private fun SortChips(sort: ReportSort, onSort: (ReportColumn) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("sort by", style = AcidTheme.type.mono, color = AcidTheme.colors.muted)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (column in ReportColumn.entries) AcidChip(column.heading(sort), sort.column == column, { onSort(column) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportCard(row: ReportRow, highlight: Boolean = false) {
    val c = AcidTheme.colors
    val fg = if (highlight) c.numberFg else c.fg
    val muted = if (highlight) c.numberFg else c.muted
    val shape = AcidShapes.card
    val frame = if (highlight) Modifier.background(c.numberBg, shape)
    else Modifier.background(c.surface, shape).border(AcidShapes.outline, c.fg, shape)
    Column(
        Modifier.fillMaxWidth().then(frame).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(ReportColumn.Brand.text(row), style = AcidTheme.type.title, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(row.licensePlate, style = AcidTheme.type.mono, color = muted)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (column in ReportColumn.entries.filter { it.numeric }) {
                Column(Modifier.widthIn(min = 88.dp)) {
                    Text(column.label, style = AcidTheme.type.mono, color = muted)
                    Text(column.text(row), style = AcidTheme.type.body, color = fg, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ReportTable(rows: List<ReportRow>, sort: ReportSort, onSort: (ReportColumn) -> Unit) {
    val c = AcidTheme.colors
    OutlineCard(Modifier.fillMaxWidth()) {
        TableLine(Modifier.padding(vertical = 4.dp)) { column ->
            val on = sort.column == column
            Cell(
                column, column.heading(sort), on, if (on) c.fg else c.muted, AcidTheme.type.mono,
                Modifier.heightIn(min = AcidShapes.minTouch)
                    .clickable(role = Role.Button, onClickLabel = "sort by ${column.label}") { onSort(column) }
                    .padding(vertical = 12.dp),
            )
        }
        for (row in rows) {
            HorizontalDivider(color = c.line)
            TableLine(Modifier.padding(vertical = 14.dp)) { Cell(it, it.text(row), bold = it == ReportColumn.Brand) }
        }
        HorizontalDivider(color = c.fg, thickness = AcidShapes.outline)
        val totals = totalsOf(rows)
        TableLine(Modifier.background(c.numberBg).padding(vertical = 14.dp)) { Cell(it, it.text(totals), bold = true, color = c.numberFg) }
    }
}

@Composable
private fun TableLine(modifier: Modifier, cell: @Composable (ReportColumn) -> Unit) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (column in ReportColumn.entries) Box(Modifier.weight(column.weight)) { cell(column) }
    }
}

@Composable
private fun Cell(
    column: ReportColumn,
    text: String,
    bold: Boolean = false,
    color: Color = AcidTheme.colors.fg,
    style: TextStyle = if (column == ReportColumn.Plate) AcidTheme.type.mono else AcidTheme.type.body,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        style = style,
        color = color,
        fontWeight = if (bold) FontWeight.Bold else null,
        textAlign = if (column.numeric) TextAlign.End else TextAlign.Start,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun Skeleton(wide: Boolean) {
    val photo = AcidTheme.colors.photo
    Box(Modifier.widthIn(max = 200.dp).fillMaxWidth().height(AcidShapes.minTouch).background(photo, AcidShapes.pill))
    repeat(if (wide) 1 else 3) {
        OutlineCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(if (wide) 5 else 2) { line ->
                    Box(Modifier.fillMaxWidth(if (line % 2 == 0) 0.9f else 0.6f).height(16.dp).background(photo, AcidShapes.badge))
                }
            }
        }
    }
}
