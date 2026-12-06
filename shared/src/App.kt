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
import kotlinx.coroutines.launch
import org.jetbrains.compose.reload.DevelopmentEntryPoint
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/** Bottom space scrollable screens keep clear so the floating dock never covers content. */
val DockInset = 104.dp

@Composable
fun MIcon(res: DrawableResource, description: String? = null, modifier: Modifier = Modifier) =
    Icon(painterResource(res), description, modifier)

/** Survives Android configuration changes. Holds the one PrintJobConfig everything else reads. */
class PrintViewModel : ViewModel() {
    var config by mutableStateOf(PrintJobConfig(printerId = DemoPrinters.first().id))

    // ponytail: in-memory only, persist with DataStore when profiles should survive a restart.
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

    /** Printers you added come first; the samples stay below them. */
    val printers = mutableStateListOf(*DemoPrinters.toTypedArray())
    val printer: Printer? get() = printers.find { it.id == config.printerId }

    // ponytail: added printers live in memory only. Persist them (DataStore) with the profiles.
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
        busy = true
        try {
            return l.print(p, config)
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
                        Dest.Home -> HomeScreen(vm, { go(Dest.Printers) }) {
                            go(Dest.Preview)
                            say("$it: file picking isn't built yet, showing the sample document.")
                        }
                        Dest.Preview -> PreviewScreen(vm, sheet, wide, { go(Dest.Printers) }) {
                            scope.launch { say(runCatching { vm.print() }.getOrElse { it.message ?: "Printing failed." }) }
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
        inspected?.let { InspectorSheet(it) { inspected = null } }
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
