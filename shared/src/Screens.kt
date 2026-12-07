package com.fankrits.mateprint

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fankrits.mateprint.resources.Res
import com.fankrits.mateprint.resources.ic_article
import com.fankrits.mateprint.resources.ic_check_circle
import com.fankrits.mateprint.resources.ic_chevron_right
import com.fankrits.mateprint.resources.ic_description
import com.fankrits.mateprint.resources.ic_info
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
            supportingContent = { Text(printer?.address ?: "Tap to choose one", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingContent = action ?: { MIcon(Res.drawable.ic_chevron_right) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        ) { Text(printer?.name ?: "No printer selected") }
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

@Composable
private fun PrinterWarnings(warnings: List<String>, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = c.errorContainer, contentColor = c.onErrorContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            warnings.forEach {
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
}

@Composable
fun HomeScreen(vm: PrintViewModel, onPrinters: () -> Unit, onPreview: () -> Unit, onSource: (Source) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        PrinterHeader(vm.printer, onPrinters)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
            // What will print, with a way back to its preview.
            vm.doc?.let { doc ->
                ListItem(
                    modifier = Modifier.clickable(onClick = onPreview),
                    overlineContent = { Text("Current document") },
                    supportingContent = { Text(pagesText(doc.count)) },
                    trailingContent = { MIcon(Res.drawable.ic_chevron_right) },
                ) { Text(doc.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
            }
            Source.entries.forEach { source ->
                ListItem(
                    modifier = Modifier.clickable { onSource(source) },
                    leadingContent = {
                        Surface(Modifier.size(56.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                            Box(contentAlignment = Alignment.Center) { MIcon(source.icon) }
                        }
                    },
                    trailingContent = { MIcon(Res.drawable.ic_chevron_right) },
                ) { Text(source.title, style = MaterialTheme.typography.titleLarge) }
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
fun PreviewScreen(vm: PrintViewModel, sheet: BottomSheetScaffoldState, wide: Boolean, onPrinters: () -> Unit, onCancel: (() -> Unit)? = null, onPrint: () -> Unit) {
    LaunchedEffect(vm.printer?.id) { vm.checkPrinter() }
    if (wide) {
        Row(Modifier.fillMaxSize()) {
            PreviewBody(vm, onPrinters, onCancel, onPrint, Modifier.weight(1f))
            Surface(Modifier.width(380.dp).fillMaxHeight(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                SettingsPanel(vm, Modifier.padding(top = 16.dp))
            }
        }
    } else {
        BottomSheetScaffold(
            scaffoldState = sheet,
            sheetPeekHeight = SheetPeek,
            sheetContent = { SettingsPanel(vm) },
        ) { pad -> PreviewBody(vm, onPrinters, onCancel, onPrint, Modifier.padding(pad)) }
    }
}

@Composable
private fun PreviewBody(vm: PrintViewModel, onPrinters: () -> Unit, onCancel: (() -> Unit)?, onPrint: () -> Unit, modifier: Modifier = Modifier) {
    val printer = vm.printer
    val doc = vm.doc ?: return
    val job = vm.job ?: return // what will really print: this document, these settings, this printer's limits
    val hints = preflightHints(vm.config, printer?.caps, doc, printer?.ipp?.mediaReady.orEmpty(), printer?.ipp?.media.orEmpty())
    val sheets = job.sheets

    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PrinterHeader(printer, onPrinters) {
            val file = printer?.isPdf == true
            if (vm.busy && !file && onCancel != null) {
                TextButton(onClick = onCancel) { Text("Cancel") }
            } else {
                Button(onClick = onPrint, enabled = printer != null && !vm.busy) {
                    Text(if (file) (if (vm.busy) "Exporting…" else "Export") else (if (vm.busy) "Sending…" else "Print"))
                }
            }
        }
        if (hints.isNotEmpty()) Hints(hints, Modifier.padding(horizontal = 16.dp))
        if (vm.warnings.isNotEmpty()) PrinterWarnings(vm.warnings, Modifier.padding(horizontal = 16.dp))
        Text(
            "${doc.name} · $sheets ${if (sheets == 1) "sheet" else "sheets"}" +
                if (job.pageNumbers.size != doc.count) " · ${job.pageNumbers.size} of ${pagesText(doc.count)}" else "",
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
                    if (selected) MIcon(Res.drawable.ic_check_circle, "Selected", Modifier.size(18.dp))
                }
                Text(if (p.builtIn) p.address else "${p.transport.label} · ${p.address}", style = MaterialTheme.typography.bodyMedium)
                if (!p.builtIn) Text("${p.protocol.label} · ${if (p.caps.thermal) "Thermal" else "Page printer"}", style = MaterialTheme.typography.bodySmall)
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
    var found by remember { mutableStateOf<List<Found>?>(null) } // null while searching
    var search by remember { mutableIntStateOf(0) }
    LaunchedEffect(search) { found = null; found = vm.discover() }
    fun add(a: String) = scope.launch {
        runCatching { vm.addPrinter(a) }
            .onSuccess { onClose(it) }
            .onFailure { error = it.message ?: "Couldn't add the printer." }
    }
    AlertDialog(
        onDismissRequest = { if (!vm.busy) onClose(null) },
        title = { Text("Add printer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Printers on this Wi-Fi", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    TextButton(enabled = found != null && !vm.busy, onClick = { search++ }) { Text("Search again") }
                }
                when (val f = found) {
                    null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    else -> if (f.isEmpty()) Text("None found. Enter the address below instead.", style = MaterialTheme.typography.bodyMedium)
                    else f.forEach { p ->
                        ListItem(
                            supportingContent = { Text(p.address) },
                            modifier = Modifier.clickable(enabled = !vm.busy) { add(p.address) },
                        ) { Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
                Text("Or enter the printer's IP address or host name.", style = MaterialTheme.typography.bodyMedium)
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
                onClick = { add(address) },
            ) { Text("Add") }
        },
        dismissButton = { TextButton(enabled = !vm.busy, onClick = { onClose(null) }) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InspectorSheet(p: Printer, vm: PrintViewModel, onRemove: () -> Unit, onDismiss: () -> Unit) {
    var showQueue by remember(p.id) { mutableStateOf(false) }
    var acting by remember(p.id) { mutableStateOf(false) }
    var confirmPurge by remember(p.id) { mutableStateOf(false) }
    var reload by remember(p.id) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val controls = p.ipp?.let { ipp ->
        buildList {
            if (Control.Identify.operation in ipp.operations && ipp.identify) add(Control.Identify)
            if (Control.Pause.operation in ipp.operations) add(Control.Pause)
            if (Control.Resume.operation in ipp.operations) add(Control.Resume)
            if (Control.PurgeJobs.operation in ipp.operations) add(Control.PurgeJobs)
        }
    }.orEmpty()
    fun runControl(action: Control) {
        if (acting) return
        acting = true
        scope.launch {
            val msg = try {
                vm.control(p, action)
            } finally {
                acting = false
            }
            reload++
            snackbar.showSnackbar(msg, duration = SnackbarDuration.Long)
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Box(Modifier.fillMaxWidth()) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(p.name, style = MaterialTheme.typography.headlineSmall)
                if (p.isPdf) {
                    Detail("Output", "One PDF page per sheet, saved where you choose")
                    // The honest limit of laying pages out ourselves: everything is drawn as a picture.
                    Detail("Text", "Pages are saved as pictures, so text in the PDF can't be selected or searched")
                } else if (p.protocol == Protocol.System) {
                    Detail("Output", "The finished pages go to your device's own print dialog, which lists every printer it knows")
                    Detail("Set there", "Printer, copies, sides, and the paper in the tray")
                } else {
                    Detail("Connection", p.transport.label)
                    Detail("Address", p.address)
                    Detail("Language", p.protocol.label)
                    Detail("Type", if (p.caps.thermal) "Thermal (1-bit head)" else "Page printer")
                    p.ipp?.let { ipp ->
                        ipp.info?.let { Detail("About", it) }
                        ipp.location?.let { Detail("Location", it) }
                        ipp.moreInfo?.let { Detail("Web page", it) }
                        if (ipp.ippVersions.isNotEmpty()) Detail("IPP", ipp.ippVersions.joinToString(", "))
                    }
                }
                // Save as PDF and the print dialog are built in; only a printer you added can go.
                if (!p.builtIn) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (p.ipp != null && "get-jobs" in p.ipp.operations) {
                            TextButton(onClick = { showQueue = true }) { Text("Print queue") }
                        }
                        TextButton(onClick = onRemove, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Remove this printer") }
                    }
                }
                var status by remember(p.id) { mutableStateOf<PrinterStatus?>(null) }
                LaunchedEffect(p.id, reload) { status = vm.status(p) }
                status?.let { s ->
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Status", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { reload++ }) { Text("Refresh") }
                    }
                    val now = buildString {
                        append(s.phase.label)
                        if (s.accepting == false) append(if (isEmpty()) "Not accepting jobs" else " · not accepting jobs")
                    }
                    if (now.isNotEmpty()) Detail("Now", now)
                    s.problems.forEach { Detail("Note", it.replaceFirstChar(Char::uppercase)) }
                    s.supplies.forEach { SupplyBar(it) }
                }
                if (controls.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Text("Control", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        controls.forEach { c ->
                            OutlinedButton(
                                enabled = !acting,
                                onClick = { if (c == Control.PurgeJobs) confirmPurge = true else runControl(c) },
                            ) { Text(c.label) }
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text("Feature support", style = MaterialTheme.typography.titleMedium)
                featureRows(p.caps, p.ipp).forEach { r ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.name, style = MaterialTheme.typography.bodyLarge)
                            Text(r.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        SupportBadge(r.support)
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(8.dp))
        }
    }
    if (confirmPurge) {
        AlertDialog(
            onDismissRequest = { confirmPurge = false },
            title = { Text("Clear the queue?") },
            text = { Text("This removes every job waiting on the printer, including other people's.") },
            confirmButton = {
                TextButton(onClick = { confirmPurge = false; runControl(Control.PurgeJobs) }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmPurge = false }) { Text("Cancel") }
            },
        )
    }
    if (showQueue) QueueSheet(p, vm) { showQueue = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(p: Printer, vm: PrintViewModel, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var reload by remember { mutableIntStateOf(0) }
    var state by remember(p.id) { mutableStateOf<Result<List<QueueJob>>?>(null) }
    var acting by remember { mutableStateOf(false) }
    LaunchedEffect(p.id, reload) { state = vm.jobs(p) }
    val ops = p.ipp?.operations.orEmpty()
    fun act(action: Control, jobId: Int) {
        if (acting) return
        acting = true
        scope.launch {
            val msg = try {
                vm.control(p, action, jobId)
            } finally {
                acting = false
            }
            reload++
            snackbar.showSnackbar(msg, duration = SnackbarDuration.Long)
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Box(Modifier.fillMaxWidth()) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Print queue", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                    TextButton(enabled = !acting, onClick = { reload++ }) { Text("Refresh") }
                }
                when (val r = state) {
                    null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    else -> r.fold(
                        onFailure = { e ->
                            Text(e.message ?: "Couldn't load the print queue.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        },
                        onSuccess = { list ->
                            if (list.isEmpty()) {
                                Text("Nothing is waiting.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                list.forEach { job ->
                                    val subtitle = buildString {
                                        append(job.phase.label)
                                        job.pages?.let { append(" · $it ${if (it == 1) "page" else "pages"}") }
                                        if (job.problems.isNotEmpty()) append(" · ${job.problems.joinToString(", ")}")
                                    }
                                    val actions = buildList {
                                        if ((job.phase == JobPhase.Pending || job.phase == JobPhase.Processing) && Control.HoldJob.operation in ops) add(Control.HoldJob)
                                        if (job.phase == JobPhase.Held && Control.ReleaseJob.operation in ops) add(Control.ReleaseJob)
                                        if (job.phase.active && Control.CancelJob.operation in ops) add(Control.CancelJob)
                                    }
                                    ListItem(
                                        supportingContent = { Text(subtitle) },
                                        trailingContent = if (actions.isEmpty()) null else {
                                            {
                                                Row {
                                                    actions.forEach { a ->
                                                        TextButton(enabled = !acting, onClick = { act(a, job.id) }) { Text(a.label) }
                                                    }
                                                }
                                            }
                                        },
                                    ) { Text(job.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                }
                            }
                        },
                    )
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(8.dp))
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
private fun SupplyBar(s: Supply) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Row {
            Text(s.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(s.percent?.let { "$it%" } ?: if (s.low) "Low" else "OK", style = MaterialTheme.typography.bodyMedium, color = if (s.low) c.error else c.onSurfaceVariant)
        }
        // A bar only when the printer gave a number; colour from the printer, grey when it didn't say.
        s.percent?.let { LinearProgressIndicator(progress = { it / 100f }, Modifier.fillMaxWidth(), color = s.colorHex?.let(::hexColor) ?: c.primary, trackColor = c.surfaceVariant) }
    }
}

private fun hexColor(h: String) = Color(h.removePrefix("#").toLong(16) or 0xFF000000)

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
