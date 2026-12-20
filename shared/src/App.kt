package com.fankrits.mateprint

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fankrits.mateprint.resources.Res
import com.fankrits.mateprint.resources.ic_add
import com.fankrits.mateprint.resources.ic_arrow_back
import com.fankrits.mateprint.resources.ic_settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.reload.DevelopmentEntryPoint
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

@Composable
fun MIcon(res: DrawableResource, description: String? = null, modifier: Modifier = Modifier) =
    Icon(painterResource(res), description, modifier)

/** Survives Android configuration changes. Holds the one PrintJobConfig everything else reads. */
class PrintViewModel(
    saved: Saved? = Store.load(),
    private val link: PrinterLink? = platformPrinterLink(),
    private val system: SystemPrint? = platformSystemPrint(),
) : ViewModel() {
    private var _config by mutableStateOf(PrintJobConfig(printerId = PdfPrinter.id)) // the one destination that works with nothing set up
    var config: PrintJobConfig
        get() = _config
        set(value) {
            if (value.printerId != _config.printerId) pin = ""
            _config = value
        }

    var themeMode by mutableStateOf(ThemeMode.System)
    var palette by mutableStateOf(Palette.Material)
    var language by mutableStateOf<String?>(null)

    /** Transient release PIN for printers that support PIN printing; never saved, cleared after printing or switching printers. */
    var pin by mutableStateOf("")

    val profiles = mutableStateListOf<Profile>()

    /** Printers you added come first, then the system print dialog (where there is one), then Save as PDF. */
    val printers = mutableStateListOf(*listOfNotNull(SystemPrinter.takeIf { system != null }, PdfPrinter).toTypedArray())
    val printer: Printer? get() = printers.find { it.id == config.printerId }

    /** What gets printed; null until a file is opened. */
    var doc by mutableStateOf<Doc?>(null)
        private set

    /** The job as it will really print right now: this document, these settings, this printer's limits. */
    val job: Job? get() = doc?.let { planJob(config, printer?.caps, it) }

    init {
        saved?.let {
            printers.addAll(0, it.printers)
            it.profiles?.let { p -> profiles.clear(); profiles.addAll(p) }
            it.themeMode?.let { m -> themeMode = m }
            it.palette?.let { c -> palette = c }
            language = it.language?.takeIf { c -> Languages.any { l -> l.code == c } }
            it.config?.let { c -> config = c.copy(pageRange = "") } // no document is open yet; a range typed last time was for another one
        }
        // A printer that was removed (or a settings file from another version) must not leave nothing selected.
        if (printers.none { it.id == config.printerId }) config = config.copy(printerId = PdfPrinter.id)
    }

    private fun show(next: Doc) {
        val old = doc
        doc = next
        config = config.copy(pageRange = "") // a range typed for the last document means nothing for this one
        old?.close()
    }

    /**
     * Opens [files] as the document, or after its pages when [append] is set and a document is already open.
     * Throws a readable error, leaving the current document alone, if they can't be opened.
     */
    suspend fun open(files: List<Picked>, append: Boolean = false, password: String? = null, fonts: FontFamily.Resolver? = null) {
        check(!busy) { tr("Wait for the current job to finish.") }
        busy = true
        try {
            val next = openDocument(files, password, fonts)
            doc.takeIf { append }?.let { doc = it + next } ?: show(next)
        } finally {
            busy = false
        }
    }

    /**
     * The settings a profile asks for. It moves you to its printer only if that one still exists: a profile
     * must never strand you on a printer that was removed. The page range belongs to the document, not the profile.
     */
    fun settingsOf(p: Profile): PrintJobConfig {
        val own = printers.firstOrNull { it.id == p.config.printerId }
        return p.config.copy(printerId = own?.id ?: config.printerId, pageRange = config.pageRange)
    }

    /** Un-applies the selected profile: back to a printer's plain defaults, keeping the printer and the page range. */
    fun deselectProfile() { config = PrintJobConfig(printerId = config.printerId, pageRange = config.pageRange) }

    /** What should survive closing the app: the printers you added (not the built-in ones), your profiles and the current settings. */
    fun saved() = Saved(printers.filter { !it.builtIn }, profiles.toList(), config, themeMode, palette, language)

    /** Forgets a printer you added. Save as PDF stays; if it was selected, Save as PDF takes over. */
    fun removePrinter(p: Printer) {
        if (p.builtIn) return
        printers.remove(p)
        if (config.printerId == p.id) config = config.copy(printerId = PdfPrinter.id)
    }

    /** The document as a PDF, laid out with the current settings. Throws a readable error where PDFs can't be written. */
    suspend fun exportPdf(): ByteArray {
        check(!busy) { tr("Wait for the current job to finish.") }
        val job = planJob(config, PdfCaps, checkNotNull(doc) { tr("Open a file first.") }) // the same plan the preview shows while Save as PDF is selected
        busy = true
        try {
            return pdf(job)
        } finally {
            busy = false
        }
    }

    private suspend fun pdf(job: Job): ByteArray =
        withContext(Dispatchers.Default) { renderPdf(job, job.cfg.dpi) } ?: error(tr("Saving PDFs isn't available on this platform yet."))

    /** Asks the printer again what it can do, so one added by an older version gets the newer settings. Keeps what it had, quietly, if it can't be reached. */
    suspend fun refresh(p: Printer) {
        val l = link ?: return
        if (p.builtIn) return
        val probe = runCatching { l.probe(p.address) }.getOrNull() ?: return
        val i = printers.indexOfFirst { it.id == p.id }
        if (i >= 0) printers[i] = printers[i].copy(name = probe.name, caps = probe.caps, ipp = probe.ipp)
    }

    /** Live state and supplies for [p]; null for built-in printers, without a link, or when the printer doesn't answer. */
    suspend fun status(p: Printer): PrinterStatus? =
        if (p.builtIn || p.protocol == Protocol.System) null else runCatching { link?.status(p) }.getOrNull()

    /** Problems reported by the currently selected printer, shown as non-blocking warnings before printing. */
    var warnings by mutableStateOf<List<String>>(emptyList())
        private set

    /** Refreshes [warnings] from the selected printer's live status; silent when unreachable or built-in. */
    suspend fun checkPrinter() {
        val p = printer ?: run { warnings = emptyList(); return }
        warnings = emptyList()
        val s = status(p) ?: return
        if (printer?.id != p.id) return
        warnings = buildList {
            s.problems.forEach { add(tr("The printer says %s.", it)) }
            if (s.accepting == false) add(tr("It isn't accepting jobs."))
            s.supplies.filter { it.percent == 0 }.forEach { add(tr("A supply is empty: %s.", it.name)) }
        }
    }


    /** Current print queue for [p]. Failure holds a readable error when the printer can't be reached. */
    suspend fun jobs(p: Printer): Result<List<QueueJob>> = runCatching {
        check(!p.builtIn && p.protocol != Protocol.System) { tr("%s doesn't have a print queue.", p.title) }
        checkNotNull(link) { tr("This platform can't read print queues.") }.jobs(p)
    }

    /** Sends a queue or printer [action] to [p], returning a sentence to show the user. */
    suspend fun control(p: Printer, a: Control, id: Int? = null): String = runCatching {
        checkNotNull(link) { tr("This platform can't control printers.") }.control(p, a, id)
    }.getOrElse { it.message ?: tr("%s failed.", a.label) }

    /** Whether this platform can talk to printers by address: where it can't, the + on the Printers screen has nothing to offer. */
    val canAddPrinters get() = link != null

    /** True while talking to a printer, so a second tap can't send the job twice. */
    var busy by mutableStateOf(false)
        private set

    /** Printers found on the network that aren't in the list yet. */
    suspend fun discover(): List<Found> {
        val l = link ?: return emptyList()
        // Compared by canonical address: a printer typed in as "ipp://host" is the one found as "host".
        fun same(a: String, b: String) = a == b || runCatching { l.canonical(a) == l.canonical(b) }.getOrDefault(false)
        return l.discover().filter { f -> printers.none { same(it.address, f.address) } }
    }

    /** Asks the printer at [address] what it is and what it can do, then adds and selects it. */
    suspend fun addPrinter(address: String): Printer {
        val l = checkNotNull(link) { tr("Adding printers isn't available on this platform yet.") }
        val a = l.canonical(address)
        busy = true
        try {
            val probe = l.probe(a)
            val added = Printer(a, probe.name, Transport.Wifi, a, Protocol.Ipp, probe.caps, probe.ipp)
            // The same printer added before under another spelling (an older version kept what was typed) is replaced, not doubled.
            printers.removeAll { !it.builtIn && (it.id == a || runCatching { l.canonical(it.address) == a }.getOrDefault(false)) }
            printers.add(0, added)
            config = config.copy(printerId = added.id)
            return added
        } finally {
            busy = false
        }
    }

    /** Sends the current job to the selected printer. Returns what to tell the user; throws a readable error. */
    suspend fun print(): String {
        val p = checkNotNull(printer) { tr("Pick a printer first.") }
        val d = checkNotNull(doc) { tr("Open a file first.") }
        check(!busy) { tr("Wait for the current job to finish.") }
        busy = true
        val pinToUse = pin.takeIf { it.isNotEmpty() }
        try {
            if (p.protocol == Protocol.System) {
                val job = planJob(config, p.caps, d)
                return checkNotNull(system) { tr("This device has no print dialog to open.") }.print(job, pdf(job))
            }
            return checkNotNull(link) { tr("Printing isn't available on this platform yet.") }.print(p, d, config, pinToUse)
        } finally {
            pin = ""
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

enum class Dest(private val en: String) {
    Home(mark("MatePrint")),
    Preview(mark("Print preview")),
    Printers(mark("Printers")),
    Settings(mark("Settings"));

    val title: String get() = tr(en)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
@Preview
@DevelopmentEntryPoint
fun App() {
    val vm = viewModel { PrintViewModel() }
    val code = resolveLanguage(vm.language, deviceLanguage())
    LaunchedEffect(code) { I18n.table = loadTranslations(code) }
    MateTheme(vm.themeMode, vm.palette, layoutDirectionOf(code)) {
        val dest = vm.dest
        fun go(d: Dest) = vm.go(d)
        var inspected by remember { mutableStateOf<Printer?>(null) }
        var adding by remember { mutableStateOf(false) }
        var printJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
        val snackbar = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val sheetState = rememberBottomSheetState(initialValue = SheetValue.PartiallyExpanded, enabledValues = setOf(SheetValue.PartiallyExpanded, SheetValue.Expanded))
        val sheet = rememberBottomSheetScaffoldState(sheetState)
        fun say(msg: String) { scope.launch { snackbar.showSnackbar(msg, duration = SnackbarDuration.Long) } }

        // Set by the + on Preview, cleared by every pick from Home, so a cancelled picker can't leak into the next one.
        var appending by remember { mutableStateOf(false) }
        val fonts = LocalFontFamilyResolver.current
        var locked by remember { mutableStateOf<Locked?>(null) }
        fun openWith(files: List<Picked>, password: String?) {
            if (files.isNotEmpty()) scope.launch {
                val before = vm.doc?.count ?: 0
                runCatching { vm.open(files, appending, password, fonts) }
                    .onSuccess {
                        go(Dest.Preview)
                        val d = checkNotNull(vm.doc)
                        val pages = pagesText(d.count)
                        say(if (appending) tr("Added %s · %s in total", d.count - before, pages) else tr("Opened %s · %s", d.name, pages))
                    }
                    .onFailure { if (it is PasswordNeeded) locked = Locked(files, it.wrong) else say(it.message ?: tr("Couldn't open that file.")) }
            }
        }
        val openFiles: (List<Picked>) -> Unit = { openWith(it, null) }
        locked?.let { l -> key(l) { PasswordDialog(l.files[0].name, l.wrong, onDismiss = { locked = null }) { pw -> locked = null; openWith(l.files, pw) } } } // a new dialog for each try: an empty field, and the wrong-password note
        LaunchedEffect(incoming) {
            if (incoming.isNotEmpty()) { appending = false; openFiles(incoming); incoming = emptyList() }
        }
        val pickImages = rememberFilePicker(PickKind.Image, ::say, openFiles)
        val pickDocuments = rememberFilePicker(PickKind.Document, ::say, openFiles)
        fun pick(source: Source, append: Boolean) {
            appending = append
            when (source) {
                Source.Photos -> pickImages()
                Source.Documents -> pickDocuments()
            }
        }
        val saveFile = rememberFileSaver(::say) { name -> if (name != null) say(tr("Saved %s", name)) }
        fun exportPdf() {
            scope.launch {
                runCatching { vm.exportPdf() }
                    .onSuccess { saveFile(fileSafe(vm.doc?.name.orEmpty()) + ".pdf", it) }
                    .onFailure { say(it.message ?: tr("Couldn't create the PDF.")) }
            }
        }

        // A printer saved by an older version is asked again what it can do, once per choice, so it offers what the printer does today.
        LaunchedEffect(vm.printer?.id) { vm.printer?.let { vm.refresh(it) } }

        // What was added or chosen survives closing the app.
        LaunchedEffect(vm) {
            snapshotFlow { vm.saved() }
                .collectLatest { saved -> delay(500); withContext(Dispatchers.Default) { Store.save(saved) } } // wait out a slider drag
        }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 840.dp // side panel instead of bottom sheet
            val sheetOpen = !wide && dest == Dest.Preview && sheetState.targetValue == SheetValue.Expanded
            NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), isBackEnabled = vm.backStack.size > 1) { vm.back() }
            // Registered last, so it wins: back closes the open settings sheet before it leaves the screen.
            NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), isBackEnabled = sheetOpen) { scope.launch { sheetState.partialExpand() } }
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(dest.title) },
                        navigationIcon = {
                            if (dest != Dest.Home) IconButton({ vm.back() }) { MIcon(Res.drawable.ic_arrow_back, tr("Back")) }
                        },
                        actions = {
                            when {
                                dest == Dest.Home -> IconButton({ go(Dest.Settings) }) { MIcon(Res.drawable.ic_settings, tr("Settings")) }
                                dest == Dest.Printers && vm.canAddPrinters -> IconButton({ adding = true }) { MIcon(Res.drawable.ic_add, tr("Add printer")) }
                                dest == Dest.Preview -> Box {
                                    var menu by remember { mutableStateOf(false) }
                                    IconButton({ menu = true }) { MIcon(Res.drawable.ic_add, tr("Add more files")) }
                                    DropdownMenu(menu, { menu = false }) {
                                        Source.entries.forEach { s -> DropdownMenuItem({ Text(s.title) }, { menu = false; pick(s, append = true) }) }
                                    }
                                }
                            }
                        },
                    )
                },
            ) { pad ->
                Box(Modifier.padding(pad).fillMaxSize()) {
                    when (dest) {
                        Dest.Home -> HomeScreen(vm, { go(Dest.Printers) }, { go(Dest.Preview) }) { pick(it, append = false) }
                        Dest.Preview -> if (vm.doc != null) PreviewScreen(vm, sheet, wide, { go(Dest.Printers) }, onCancel = { printJob?.cancel() }) {
                            // One button, two meanings: a printer prints, "Save as PDF" asks where to put the file.
                            if (vm.printer?.isPdf == true) exportPdf()
                            else printJob = scope.launch {
                                try {
                                    say(runCatching { vm.print() }.getOrElse {
                                        if (it is kotlinx.coroutines.CancellationException) tr("Canceled") else it.message ?: tr("Printing failed.")
                                    })
                                } finally {
                                    printJob = null
                                }
                            }
                        }
                        Dest.Printers -> PrintersScreen(vm) { inspected = it }
                        Dest.Settings -> AppSettingsScreen(vm)
                    }
                    // Keep messages clear of the settings sheet on Preview.
                    val snackbarLift = if (dest == Dest.Preview && !wide) SheetPeek + 8.dp else 0.dp
                    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = snackbarLift))
                }
            }
        }
        inspected?.let { p ->
            InspectorSheet(p, vm, onRemove = { vm.removePrinter(p); inspected = null; say(tr("Removed %s", p.title)) }) { inspected = null }
        }
        if (adding) AddPrinterDialog(vm) { added ->
            adding = false
            added?.let { say(tr("Added %s", it.title)) }
        }
    }
}
