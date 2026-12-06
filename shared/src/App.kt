package com.fankrits.mateprint

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fankrits.mateprint.resources.Res
import com.fankrits.mateprint.resources.ic_add
import com.fankrits.mateprint.resources.ic_arrow_back
import com.fankrits.mateprint.resources.ic_description
import com.fankrits.mateprint.resources.ic_home
import com.fankrits.mateprint.resources.ic_info
import com.fankrits.mateprint.resources.ic_print
import com.fankrits.mateprint.resources.ic_settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.reload.DevelopmentEntryPoint
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/** Bottom space scrollable screens keep clear so the floating dock never covers content. */
val DockInset = 104.dp

@Composable
fun MIcon(res: DrawableResource, description: String? = null, modifier: Modifier = Modifier) =
    Icon(painterResource(res), description, modifier)

/** Survives Android configuration changes. Holds the one PrintJobConfig everything else reads. */
class PrintViewModel(saved: Saved? = Store.load()) : ViewModel() {
    var config by mutableStateOf(PrintJobConfig(printerId = PdfPrinter.id)) // the one destination that works with nothing set up

    val profiles = mutableStateListOf(
        Profile("A4 draft B&W", PrintJobConfig(printerId = "office", color = false)),
        Profile(
            "58 mm receipt, dithered",
            PrintJobConfig(
                printerId = "receipt", paper = Papers.Roll58, marginMode = MarginMode.None, color = false,
                dither = Dither.Atkinson, dpi = 203,
            ),
        ),
    )

    /** Printers you added come first, then Save as PDF, then the samples. */
    val printers = mutableStateListOf(PdfPrinter, *DemoPrinters.toTypedArray())
    val printer: Printer? get() = printers.find { it.id == config.printerId }

    /** What gets printed. Starts as the sample; picking files replaces it. */
    var doc by mutableStateOf(SampleDoc)
        private set

    /** The job as it will really print right now: this document, these settings, this printer's limits. */
    val job: Job get() = planJob(config, printer?.caps, doc)

    init {
        saved?.let {
            printers.addAll(0, it.printers)
            it.profiles?.let { p -> profiles.clear(); profiles.addAll(p) }
            it.config?.let { c -> config = c.copy(pageRange = "") } // the sample is showing; a range typed last time was for another document
        }
        // A printer that was removed (or a settings file from another version) must not leave nothing selected.
        if (printers.none { it.id == config.printerId }) config = config.copy(printerId = printers.first().id)
    }

    private fun show(next: Doc) {
        val old = doc
        doc = next
        config = config.copy(pageRange = "") // a range typed for the last document means nothing for this one
        if (old !== SampleDoc) old.close()
    }

    /** Opens [files] as the document. Throws a readable error, leaving the current document alone, if they can't be opened. */
    suspend fun open(files: List<Picked>) {
        check(!busy) { "Wait for the current job to finish." }
        busy = true
        try {
            show(openDocument(files))
        } finally {
            busy = false
        }
    }

    /**
     * The settings a profile asks for. It moves you to its printer only if that is a real one (or Save as PDF): sample printers
     * can't print, so a profile must never strand you on one. The page range belongs to the document, not the profile.
     */
    fun settingsOf(p: Profile): PrintJobConfig {
        val own = printers.firstOrNull { it.id == p.config.printerId && !it.demo }
        return p.config.copy(printerId = own?.id ?: config.printerId, pageRange = config.pageRange)
    }

    /** What should survive closing the app: the printers you added (not the built-in ones), your profiles and the current settings. */
    fun saved() = Saved(printers.filter { !it.demo && !it.isPdf }, profiles.toList(), config)

    /** Forgets a printer you added. Samples and Save as PDF stay; if it was selected, Save as PDF takes over. */
    fun removePrinter(p: Printer) {
        if (p.demo || p.isPdf) return
        printers.remove(p)
        if (config.printerId == p.id) config = config.copy(printerId = PdfPrinter.id)
    }

    /** The document as a PDF, laid out with the current settings. Throws a readable error where PDFs can't be written. */
    suspend fun exportPdf(): ByteArray {
        check(!busy) { "Wait for the current job to finish." }
        val job = planJob(config, PdfCaps, doc) // the same plan the preview shows while Save as PDF is selected
        busy = true
        try {
            return withContext(Dispatchers.Default) { renderPdf(job, job.cfg.dpi) } ?: error("Saving PDFs isn't available on this platform yet.")
        } finally {
            busy = false
        }
    }

    private val link = platformPrinterLink()

    /** True while talking to a printer, so a second tap can't send the job twice. */
    var busy by mutableStateOf(false)
        private set

    /** Asks the printer at [address] what it is and what it can do, then adds and selects it. */
    suspend fun addPrinter(address: String): Printer {
        val l = checkNotNull(link) { "Adding printers isn't available on this platform yet." }
        val a = address.trim()
        busy = true
        try {
            val probe = l.probe(a)
            val added = Printer(a, probe.name, Transport.Wifi, a, Protocol.Ipp, probe.caps, probe.ipp)
            printers.removeAll { it.id == added.id }
            printers.add(0, added)
            config = config.copy(printerId = added.id)
            return added
        } finally {
            busy = false
        }
    }

    /** Sends the current job to the selected printer. Returns what to tell the user; throws a readable error. */
    suspend fun print(): String {
        val p = checkNotNull(printer) { "Pick a printer first." }
        val l = checkNotNull(link) { "Printing isn't available on this platform yet." }
        check(!busy) { "Wait for the current job to finish." }
        busy = true
        try {
            return l.print(p, doc, config)
        } finally {
            busy = false
        }
    }

    /** Home is always at the bottom; back pops one screen, so Preview -> Printers -> back returns to Preview. */
    val backStack = mutableStateListOf(Dest.Home)
    val dest: Dest get() = backStack.last()

    fun go(d: Dest) {
        if (d == Dest.Home) backStack.clear()
        if (d == Dest.Home || d != dest) backStack.add(d)
    }

    fun back() { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
}

enum class Dest(val title: String, val label: String, val icon: DrawableResource, val inDock: Boolean = true) {
    Home("MatePrint", "Home", Res.drawable.ic_home),
    Preview("Print preview", "Preview", Res.drawable.ic_description),
    Printers("Printers", "Printers", Res.drawable.ic_print),
    Features("Features", "Features", Res.drawable.ic_info, inDock = false), // reached from the info button on Home
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
@Preview
@DevelopmentEntryPoint
fun App() {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        val vm = viewModel { PrintViewModel() }
        val dest = vm.dest
        fun go(d: Dest) = vm.go(d)
        var inspected by remember { mutableStateOf<Printer?>(null) }
        var adding by remember { mutableStateOf(false) }
        val snackbar = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        // ponytail: deprecated, but its replacement (rememberBottomSheetState) isn't in material3 1.12.0-alpha03 yet.
        val sheetState = rememberStandardBottomSheetState(initialValue = SheetValue.PartiallyExpanded, skipHiddenState = true)
        val sheet = rememberBottomSheetScaffoldState(sheetState)
        fun say(msg: String) { scope.launch { snackbar.showSnackbar(msg, duration = SnackbarDuration.Long) } }

        val openFiles: (List<Picked>) -> Unit = { files ->
            if (files.isNotEmpty()) scope.launch {
                runCatching { vm.open(files) }
                    .onSuccess { go(Dest.Preview); say("Opened ${vm.doc.name} · ${vm.doc.count} ${if (vm.doc.count == 1) "page" else "pages"}") }
                    .onFailure { say(it.message ?: "Couldn't open that file.") }
            }
        }
        val pickImages = rememberFilePicker(PickKind.Image, ::say, openFiles)
        val pickDocuments = rememberFilePicker(PickKind.Document, ::say, openFiles)
        val saveFile = rememberFileSaver(::say) { name -> if (name != null) say("Saved $name") }
        fun exportPdf() {
            scope.launch {
                runCatching { vm.exportPdf() }
                    .onSuccess { saveFile(fileSafe(vm.doc.name) + ".pdf", it) }
                    .onFailure { say(it.message ?: "Couldn't create the PDF.") }
            }
        }

        // What was added or chosen survives closing the app.
        LaunchedEffect(vm) {
            snapshotFlow { vm.saved() }
                .collectLatest { saved -> delay(500); withContext(Dispatchers.Default) { Store.save(saved) } } // wait out a slider drag
        }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 840.dp // side panel instead of bottom sheet
            val sheetOpen = !wide && dest == Dest.Preview && sheetState.targetValue == SheetValue.Expanded
            // ponytail: BackHandler is deprecated for NavigationEventHandler, which needs another artifact; swap when this needs more than back.
            BackHandler(enabled = vm.backStack.size > 1) { vm.back() }
            BackHandler(enabled = sheetOpen) { scope.launch { sheetState.partialExpand() } } // registered last, so it wins
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(dest.title) },
                        navigationIcon = {
                            if (dest != Dest.Home) IconButton({ vm.back() }) { MIcon(Res.drawable.ic_arrow_back, "Back") }
                        },
                        actions = {
                            when {
                                dest == Dest.Home -> IconButton({ go(Dest.Features) }) { MIcon(Res.drawable.ic_info, "App features") }
                                dest == Dest.Printers -> IconButton({ adding = true }) { MIcon(Res.drawable.ic_add, "Add printer") }
                                dest == Dest.Preview && !wide -> IconButton({
                                    scope.launch { if (sheetOpen) sheetState.partialExpand() else sheetState.expand() }
                                }) { MIcon(Res.drawable.ic_settings, "Print settings") }
                            }
                        },
                    )
                },
            ) { pad ->
                Box(Modifier.padding(pad).fillMaxSize()) {
                    when (dest) {
                        Dest.Home -> HomeScreen(vm, { go(Dest.Printers) }, { go(Dest.Preview) }) {
                            when (it) {
                                Source.Photos -> pickImages()
                                Source.Documents -> pickDocuments()
                                Source.Web -> say("Web pages can't be printed yet. Save the page as a PDF, then open it under Documents.")
                            }
                        }
                        Dest.Preview -> PreviewScreen(vm, sheet, wide, { go(Dest.Printers) }) {
                            // One button, two meanings: a printer prints, "Save as PDF" asks where to put the file.
                            if (vm.printer?.isPdf == true) exportPdf()
                            else scope.launch { say(runCatching { vm.print() }.getOrElse { it.message ?: "Printing failed." }) }
                        }
                        Dest.Printers -> PrintersScreen(vm) { inspected = it }
                        Dest.Features -> FeaturesScreen()
                    }
                    // Keep messages clear of whatever sits at the bottom: the dock on Home, the settings sheet on Preview.
                    val snackbarLift = when {
                        dest == Dest.Home -> DockInset - 8.dp
                        dest == Dest.Preview && !wide -> SheetPeek + 8.dp
                        else -> 0.dp
                    }
                    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = snackbarLift))
                    // The dock is the home page's launcher; other screens use the back arrow instead.
                    AnimatedVisibility(
                        visible = dest == Dest.Home,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut(),
                    ) { Dock(dest, ::go) }
                }
            }
        }
        inspected?.let { p ->
            InspectorSheet(p, onRemove = { vm.removePrinter(p); inspected = null; say("Removed ${p.name}") }) { inspected = null }
        }
        if (adding) AddPrinterDialog(vm) { added ->
            adding = false
            added?.let { say("Added ${it.name}") }
        }
    }
}

/** M3 floating toolbar used as a dock: floats above the content instead of reserving a bar. Home only. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Dock(current: Dest, onSelect: (Dest) -> Unit, modifier: Modifier = Modifier) {
    HorizontalFloatingToolbar(expanded = true, modifier = modifier) {
        Dest.entries.filter { it.inDock }.forEach { d ->
            val selected = d == current
            Column(
                Modifier
                    .clip(CircleShape)
                    .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .selectable(selected, role = Role.Tab, onClick = { onSelect(d) })
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                MIcon(d.icon)
                Text(d.label, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
