package com.fankrits.mateprint

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.BottomSheetScaffoldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fankrits.mateprint.resources.Res
import com.fankrits.mateprint.resources.ic_article
import com.fankrits.mateprint.resources.ic_check_circle
import com.fankrits.mateprint.resources.ic_chevron_right
import com.fankrits.mateprint.resources.ic_description
import com.fankrits.mateprint.resources.ic_info
import com.fankrits.mateprint.resources.ic_language
import com.fankrits.mateprint.resources.ic_photo_library
import com.fankrits.mateprint.resources.ic_print
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource

// ───────────────────────── Shared pieces ─────────────────────────

/** The selected printer as a tappable card, optionally with an action (Print, or Export for Save as PDF). Tap = pick another printer. */
@Composable
private fun PrinterHeader(printer: Printer?, onClick: () -> Unit, action: (@Composable () -> Unit)? = null) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        ListItem(
            leadingContent = { MIcon(if (printer?.isPdf == true) Res.drawable.ic_description else Res.drawable.ic_print) },
            headlineContent = { Text(printer?.name ?: "No printer selected") },
            supportingContent = { Text(printer?.address ?: "Tap to choose one", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingContent = action ?: { MIcon(Res.drawable.ic_chevron_right) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}

@Composable
private fun Hints(hints: List<String>, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            hints.forEach {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MIcon(Res.drawable.ic_info, modifier = Modifier.size(20.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

// ───────────────────────── Home ─────────────────────────

/** Where a document can come from. */
enum class Source(val title: String, val icon: DrawableResource) {
    Photos("Photos & images", Res.drawable.ic_photo_library),
    Documents("Documents (PDF)", Res.drawable.ic_article),
    Web("Web pages", Res.drawable.ic_language),
}

@Composable
fun HomeScreen(vm: PrintViewModel, onPrinters: () -> Unit, onPreview: () -> Unit, onSource: (Source) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        PrinterHeader(vm.printer, onPrinters)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = DockInset)) {
            // What will print, with a way back to its preview.
            val doc = vm.doc
            ListItem(
                modifier = Modifier.clickable(onClick = onPreview),
                overlineContent = { Text("Current document") },
                headlineContent = { Text(doc.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(if (doc === SampleDoc) "Sample · ${doc.count} pages. Choose a file below to print your own." else pagesText(doc.count)) },
                trailingContent = { MIcon(Res.drawable.ic_chevron_right) },
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Source.entries.forEach { source ->
                ListItem(
                    modifier = Modifier.clickable { onSource(source) },
                    leadingContent = {
                        Surface(Modifier.size(56.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                            Box(contentAlignment = Alignment.Center) { MIcon(source.icon) }
                        }
                    },
                    headlineContent = { Text(source.title, style = MaterialTheme.typography.titleLarge) },
                    trailingContent = { MIcon(Res.drawable.ic_chevron_right) },
                )
            }
        }
    }
}

// ───────────────────────── Print preview ─────────────────────────

/** Visible height of the collapsed settings sheet: drag handle + the three one-tap rows. */
val SheetPeek = 232.dp

/**
 * Phones: preview on top, settings in a standard (non-modal) bottom sheet so the preview stays visible
 * while you change things. Wide windows: settings become a side panel instead.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreviewScreen(vm: PrintViewModel, sheet: BottomSheetScaffoldState, wide: Boolean, onPrinters: () -> Unit, onPrint: () -> Unit) {
    if (wide) {
        Row(Modifier.fillMaxSize()) {
            PreviewBody(vm, onPrinters, onPrint, Modifier.weight(1f))
            Surface(Modifier.width(380.dp).fillMaxHeight(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                SettingsPanel(vm, Modifier.padding(top = 16.dp))
            }
        }
    } else {
        BottomSheetScaffold(
            scaffoldState = sheet,
            sheetPeekHeight = SheetPeek,
            sheetContent = { SettingsPanel(vm) },
        ) { pad -> PreviewBody(vm, onPrinters, onPrint, Modifier.padding(pad)) }
    }
}

@Composable
private fun PreviewBody(vm: PrintViewModel, onPrinters: () -> Unit, onPrint: () -> Unit, modifier: Modifier = Modifier) {
    val printer = vm.printer
    val job = vm.job // what will really print: this document, these settings, this printer's limits
    val hints = preflightHints(vm.config, printer?.caps, vm.doc)
    val sheets = job.sheets

    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PrinterHeader(printer, onPrinters) {
            val file = printer?.isPdf == true
            Button(onClick = onPrint, enabled = printer != null && !vm.busy) {
                Text(if (file) (if (vm.busy) "Exporting…" else "Export") else (if (vm.busy) "Sending…" else "Print"))
            }
        }
        if (hints.isNotEmpty()) Hints(hints, Modifier.padding(horizontal = 16.dp))
        Text(
            "${vm.doc.name} · $sheets ${if (sheets == 1) "sheet" else "sheets"}" +
                if (job.pageNumbers.size != vm.doc.count) " · ${job.pageNumbers.size} of ${pagesText(vm.doc.count)}" else "",
            Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        // The pages get whatever height the header and hints leave, so they always sit fully above the sheet.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val pageHeight = (maxHeight - 8.dp).coerceIn(120.dp, 420.dp)
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(sheets) { s ->
                    Box(contentAlignment = Alignment.BottomCenter) {
                        SheetPreview(job, s, pageHeight)
                        Surface(Modifier.padding(bottom = 12.dp), shape = CircleShape, color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f), contentColor = MaterialTheme.colorScheme.inverseOnSurface) {
                            Text("${s + 1} / $sheets", Modifier.padding(horizontal = 14.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────── Printers ─────────────────────────

private fun pagesText(n: Int) = "$n ${if (n == 1) "page" else "pages"}"

@Composable
fun PrintersScreen(vm: PrintViewModel, onInspect: (Printer) -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                Text(
                    "Tap + to add a network printer by its address; its capabilities are read from the printer itself. " +
                        "Save as PDF works like a printer: choose it, set up the pages, then tap Export. " +
                        "Printers marked Sample are placeholders. Automatic discovery, USB and Bluetooth aren't wired up yet.",
                    Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        items(vm.printers, key = { it.id }) { p ->
            PrinterCard(p, p.id == vm.config.printerId, { vm.config = vm.config.copy(printerId = p.id) }, { onInspect(p) })
        }
    }
}

@Composable
private fun PrinterCard(p: Printer, selected: Boolean, onSelect: () -> Unit, onInspect: () -> Unit) {
    val c = MaterialTheme.colorScheme
    OutlinedCard(
        onClick = onSelect,
        colors = CardDefaults.outlinedCardColors(containerColor = if (selected) c.primaryContainer else c.surface),
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) c.primary else c.outlineVariant),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium)
                    if (p.demo) Text("Sample", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                    if (selected) MIcon(Res.drawable.ic_check_circle, "Selected", Modifier.size(18.dp))
                }
                Text(if (p.isPdf) p.address else "${p.transport.label} · ${p.address}", style = MaterialTheme.typography.bodyMedium)
                if (!p.isPdf) Text("${p.protocol.label} · ${if (p.caps.thermal) "Thermal" else "Page printer"}", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onInspect) { Text("Details") }
        }
    }
}

/** Asks for an address, then reads the printer's capabilities from the printer before adding it. */
@Composable
fun AddPrinterDialog(vm: PrintViewModel, onClose: (Printer?) -> Unit) {
    var address by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!vm.busy) onClose(null) },
        title = { Text("Add printer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Enter the printer's IP address or host name. Your device must be on the same network.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it; error = null },
                    label = { Text("Address") },
                    placeholder = { Text("192.168.1.20") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = { error?.let { Text(it) } },
                    enabled = !vm.busy,
                )
                if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = address.isNotBlank() && !vm.busy,
                onClick = {
                    scope.launch {
                        runCatching { vm.addPrinter(address) }
                            .onSuccess { onClose(it) }
                            .onFailure { error = it.message ?: "Couldn't add the printer." }
                    }
                },
            ) { Text("Add") }
        },
        dismissButton = { TextButton(enabled = !vm.busy, onClick = { onClose(null) }) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InspectorSheet(p: Printer, onRemove: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(p.name, style = MaterialTheme.typography.headlineSmall)
            if (p.isPdf) {
                Detail("Output", "One PDF page per sheet, saved where you choose")
                // The honest limit of laying pages out ourselves: everything is drawn as a picture.
                Detail("Text", "Pages are saved as pictures, so text in the PDF can't be selected or searched")
            } else {
                Detail("Connection", p.transport.label)
                Detail("Address", p.address)
                Detail("Language", p.protocol.label)
                if (p.demo) Detail("Source", "Sample data, not a real printer")
                Detail("Type", if (p.caps.thermal) "Thermal (1-bit head)" else "Page printer")
            }
            // Samples and Save as PDF are built in; only a printer you added can go. Kept up here so it isn't buried under the feature list.
            if (!p.demo && !p.isPdf) {
                TextButton(onClick = onRemove, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Remove this printer") }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Feature support", style = MaterialTheme.typography.titleMedium)
            featureRows(p.caps).forEach { r ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.name, style = MaterialTheme.typography.bodyLarge)
                        Text(r.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SupportBadge(r.support)
                }
            }
        }
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(0.35f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(0.65f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SupportBadge(s: Support) {
    val c = MaterialTheme.colorScheme
    val (bg, fg) = when (s) {
        Support.Native -> c.primaryContainer to c.onPrimaryContainer
        Support.AppSide -> c.tertiaryContainer to c.onTertiaryContainer
        Support.Unsupported -> c.surfaceVariant to c.onSurfaceVariant
    }
    Surface(color = bg, contentColor = fg, shape = CircleShape) {
        Text(s.label, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}

// ───────────────────────── Features ─────────────────────────

private val FeatureGroups = listOf(
    "Input" to listOf(
        "PDF" to true, "Photos & images (several at once)" to true, "Web pages (save as PDF first)" to false,
        "Plain text / Markdown" to false, "Share sheet & PrintService" to false,
    ),
    "Connections" to listOf(
        "Wi-Fi / LAN: add by address" to true, "Wi-Fi / LAN: automatic discovery (mDNS)" to false, "USB OTG: permission flow, bulk I/O" to false, "Bluetooth: RFCOMM / BLE" to false,
    ),
    "Languages" to listOf(
        "IPP / PWG-Raster (Android & desktop)" to true, "JetDirect raw" to false, "ESC/POS" to false, "TSPL" to false,
    ),
    "Controls" to listOf(
        "Paper, orientation, margins" to true,
        "Fit / Fill / 100%, any number of pages per sheet, spacing" to true,
        "Copies, page range, duplex" to true,
        "Color, dithering, contrast, brightness" to true,
        "Thermal density & cut" to true,
        "Pre-flight compatibility hints" to true,
        "Saved profiles, added printers and settings" to true,
        "Live preview of every sheet" to true,
        "Save as PDF (a printer in the list, same settings, then Export)" to true,
    ),
)

@Composable
fun FeaturesScreen() {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(FeatureGroups, key = { it.first }) { (title, rows) ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    rows.forEach { (name, built) ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                if (built) "Built" else "Planned",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (built) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
