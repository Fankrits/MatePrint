package com.fankrits.mateprint

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fankrits.mateprint.resources.Res
import com.fankrits.mateprint.resources.ic_add
import com.fankrits.mateprint.resources.ic_close
import com.fankrits.mateprint.resources.ic_remove
import org.jetbrains.compose.resources.painterResource
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.roundToInt
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.sp

/** Tap selects the profile; the X on a selected one deselects it; hold for Rename / Delete. */
@Composable
private fun ProfileChip(vm: PrintViewModel, p: Profile, selected: Boolean) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) } // the release that ends a long press must not also count as a tap
    val holdMs = LocalViewConfiguration.current.longPressTimeoutMillis
    LaunchedEffect(pressed) { if (pressed) { delay(holdMs); held = true; menu = true } }
    Box {
        InputChip(
            selected = selected,
            modifier = Modifier.semantics {
                customActions = listOf(
                    CustomAccessibilityAction(tr("Rename")) { renaming = true; true },
                    CustomAccessibilityAction(tr("Delete")) { vm.profiles.remove(p); true },
                )
            },
            onClick = { if (held) held = false else vm.config = vm.settingsOf(p) },
            label = { Text(p.name) },
            interactionSource = source,
            trailingIcon = if (!selected) null else ({
                Icon(painterResource(Res.drawable.ic_close), tr("Deselect %s", p.name), Modifier.size(InputChipDefaults.IconSize).clickable { vm.deselectProfile() })
            }),
        )
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text(tr("Rename")) }, onClick = { menu = false; renaming = true })
            DropdownMenuItem({ Text(tr("Delete")) }, onClick = { menu = false; vm.profiles.remove(p) })
        }
    }
    if (renaming) {
        var name by remember { mutableStateOf(p.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(tr("Rename")) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    vm.profiles.indexOf(p).takeIf { it >= 0 }?.let { vm.profiles[it] = p.copy(name = name.trim()) }
                    renaming = false
                }) { Text(tr("Save")) }
            },
            dismissButton = { TextButton({ renaming = false }) { Text(tr("Cancel")) } },
        )
    }
}

/**
 * All print settings in one scrolling panel. The first three rows (profiles, paper, color/duplex) are the
 * common one-tap controls; they're what the collapsed bottom sheet shows. Everything else sits below.
 * Edits go straight into [PrintViewModel.config], so the preview behind the sheet updates live.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsPanel(vm: PrintViewModel, modifier: Modifier = Modifier) {
    val cfg = vm.config
    val printer = vm.printer
    val caps = printer?.caps
    val eff = cfg.effectiveFor(caps)
    val local = caps?.local == true // Save as PDF and the print dialog: copies and sides are not ours to set
    fun edit(f: PrintJobConfig.() -> PrintJobConfig) { vm.config = vm.config.f() }
    // Options this printer can't do are not offered at all, so there is nothing to warn about.
    val canDuplex = !local && caps?.duplex != false
    val canBorderless = caps?.borderless != false
    val canColor = caps?.color != false
    // A saved profile or an earlier printer may have left an unsupported value in; snap it to what this printer does.
    LaunchedEffect(cfg, caps) { eff.copy(hardMarginMm = cfg.hardMarginMm).let { if (it != cfg) vm.config = it } }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.profiles) { p -> ProfileChip(vm, p, selected = vm.settingsOf(p) == cfg) }
            item {
                AssistChip(
                    onClick = {
                        if (vm.profiles.none { it.config == cfg }) vm.profiles.add(Profile("${printer?.title ?: tr("Any printer")} · ${eff.summary()}", cfg))
                    },
                    leadingIcon = { Icon(painterResource(Res.drawable.ic_add), null, Modifier.size(AssistChipDefaults.IconSize)) },
                    label = { Text(tr("Save current")) },
                )
            }
        }

        val papers = if (caps == null) Papers.all else (caps.paper + Papers.all.filter { caps.offers(it) }).distinct() // its own sizes first, then the ones it can make up
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(papers) { p -> FilterChip(selected = p == cfg.paper, onClick = { edit { copy(paper = p) } }, label = { Text(p.name) }) }
        }
        if (caps != null && caps.mediaTypes.isNotEmpty()) ChipChoice(tr("Paper type"), listOf(null) + caps.mediaTypes, cfg.mediaType, { it?.pretty() ?: tr("Printer default") }, scroll = true) { edit { copy(mediaType = it) } }
        if (caps != null && caps.trays.isNotEmpty()) ChipChoice(tr("Paper tray"), listOf(null) + caps.trays, cfg.tray, { it?.pretty() ?: tr("Automatic") }, scroll = true) { edit { copy(tray = it) } }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(2f), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                if (canColor) ToggleButton(eff.color, { edit { copy(color = true) } }, Modifier.weight(1f), shapes = ButtonGroupDefaults.connectedLeadingButtonShapes()) { Text(tr("Color")) }
                if (canColor) ToggleButton(!eff.color, { edit { copy(color = false) } }, Modifier.weight(1f), shapes = ButtonGroupDefaults.connectedTrailingButtonShapes()) { Text(tr("B&W")) }
            }
            if (canDuplex) ToggleButton(cfg.duplex, { edit { copy(duplex = it) } }, Modifier.weight(1f)) { Text(tr("Duplex")) }
        }
        // Only worth asking when the printer can flip either way.
        if (cfg.duplex && caps != null && caps.longEdge && caps.shortEdge) SegmentedChoice(tr("Flip on"), listOf(false, true), eff.shortEdge, { if (it) tr("Short edge") else tr("Long edge") }) { edit { copy(shortEdge = it) } }

        HorizontalDivider()

        Heading(tr("Layout"))
        if (!local) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Copies"), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            FilledTonalIconButton(onClick = { edit { copy(copies = copies - 1) } }, enabled = cfg.copies > 1) { MIcon(Res.drawable.ic_remove, tr("Fewer copies")) }
            Text("${cfg.copies}", Modifier.widthIn(min = 44.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            FilledTonalIconButton(onClick = { edit { copy(copies = copies + 1) } }, enabled = cfg.copies < (caps?.maxCopies ?: 99)) { MIcon(Res.drawable.ic_add, tr("More copies")) }
        }
        if (!local && caps?.collate == true && cfg.copies > 1) SwitchRow(tr("Collate copies"), cfg.collate) { edit { copy(collate = it) } }
        FinishingRow(caps, cfg.finishing) { edit { copy(finishing = it) } }
        PagesPerSheet(cfg.pagesPerSheet) { edit { copy(pagesPerSheet = it) } }
        if (cfg.pagesPerSheet > 1) {
            LabeledSlider(tr("Spacing"), cfg.gapMm, 0f..20f, "${cfg.gapMm.roundToInt()} mm") { edit { copy(gapMm = it.roundToInt().toFloat()) } }
        }
        ChipChoice(tr("Image size"), ImageSizes.all.filter { canBorderless || it != ImageSizes.FullPage }, cfg.imageSize, { tr(it.name) }, scroll = true) { edit { copy(imageSize = it) } }
        SegmentedChoice(tr("Scaling"), Scaling.entries, cfg.scaling, { it.label }) { edit { copy(scaling = it) } }
        SegmentedChoice(tr("Orientation"), Orientation.entries, cfg.orientation, { it.label }) { edit { copy(orientation = it) } }
        SegmentedChoice(tr("Margins"), MarginMode.entries.filter { canBorderless || it != MarginMode.None }, cfg.marginMode, { it.label }) { edit { copy(marginMode = it) } }
        if (cfg.marginMode == MarginMode.Custom) {
            LabeledSlider(tr("Margin"), cfg.customMarginMm, ceil(eff.hardMarginMm)..30f, "${cfg.customMarginMm.roundToInt()} mm") { edit { copy(customMarginMm = it.roundToInt().toFloat()) } }
        }
        ChipChoice(tr("Position"), Position.entries, cfg.position, { it.label }, scroll = true) { edit { copy(position = it) } }
        OutlinedTextField(
            value = cfg.pageRange,
            onValueChange = { edit { copy(pageRange = it) } },
            label = { Text(tr("Page range")) },
            placeholder = { Text(tr("All pages, or e.g. 1-3, 5")) },
            textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr), // "1-3, 5" must not be reordered in Arabic
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Heading(tr("Quality"))
        if (caps != null && caps.qualities.isNotEmpty()) ChipChoice(tr("Print quality"), listOf(null) + caps.qualities, cfg.quality, { it?.label ?: tr("Printer default") }) { edit { copy(quality = it) } }
        ChipChoice(tr("Resolution"), caps?.dpi ?: listOf(203, 300, 600, 1200), eff.dpi, { "$it dpi" }) { edit { copy(dpi = it) } }
        LabeledSlider(tr("Contrast"), cfg.contrast.toFloat(), -100f..100f, "${cfg.contrast}", default = PrintJobConfig().contrast.toFloat()) { edit { copy(contrast = it.roundToInt()) } }
        LabeledSlider(tr("Brightness"), cfg.brightness.toFloat(), -100f..100f, "${cfg.brightness}", default = PrintJobConfig().brightness.toFloat()) { edit { copy(brightness = it.roundToInt()) } }

        if (caps?.thermal == true) {
            Heading(tr("Thermal"))
            LabeledSlider(tr("Density"), cfg.density.toFloat(), 1f..8f, "${cfg.density}", steps = 6) { edit { copy(density = it.roundToInt()) } }
            SwitchRow(tr("Cut after printing"), cfg.cutAfter) { edit { copy(cutAfter = it) } }
        }
        if (printer?.ipp?.pinSupported == true) PinField(vm.pin, printer.ipp.pinMaxLength) { vm.pin = it }
    }
}

/** "bypass-tray" -> "Bypass tray". */
private val trayNumber = Regex("tray-(\\d+)")

private fun String.pretty() = trayNumber.matchEntire(this)?.let { tr("Tray %s", it.groupValues[1]) }
    ?: tr(replace('-', ' ').replaceFirstChar { it.uppercase() }) // what the printer calls it; translated when we know the word

/** The paper types and trays printers most often report, as [pretty] spells them. Not used anywhere: marking them lets scripts/i18n.py demand a translation of each. */
@Suppress("unused")
private val printerWords = listOf(
    mark("Stationery"), mark("Stationery inkjet"), mark("Stationery letterhead"), mark("Stationery lightweight"), mark("Stationery heavyweight"),
    mark("Stationery coated"), mark("Stationery fine"), mark("Stationery preprinted"), mark("Stationery prepunched"),
    mark("Photographic"), mark("Photographic glossy"), mark("Photographic matte"), mark("Photographic satin"), mark("Photographic semi gloss"),
    mark("Photographic high gloss"), mark("Photographic film"), mark("Labels"), mark("Envelope"), mark("Cardstock"), mark("Transparency"),
    mark("Letterhead"), mark("Plastic"), mark("Other"), mark("Paper"), mark("Roll"), mark("Continuous"), mark("Self adhesive"), mark("Multi part form"),
    mark("Disc"), mark("Main"), mark("Alternate"), mark("Large capacity"), mark("Manual"), mark("Middle"), mark("Side"), mark("Photo"),
    mark("By pass tray"), mark("Rear"),
)

@Composable
private fun FinishingRow(caps: PrinterCapabilities?, selected: Int?, onSelect: (Int?) -> Unit) {
    if (caps == null || caps.finishings.isEmpty()) return
    ChipChoice(tr("Finishing"), listOf(null) + caps.finishings, selected, { it?.let(::finishingLabel) ?: tr("None") }, onSelect = onSelect)
}

@Composable
private fun Heading(text: String) =
    Text(text, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipChoice(label: String, options: List<T>, selected: T, name: (T) -> String, scroll: Boolean = false, enabled: (T) -> Boolean = { true }, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        val chip: @Composable (T) -> Unit = { o -> FilterChip(selected = o == selected, onClick = { onSelect(o) }, enabled = enabled(o), label = { Text(name(o)) }) }
        // Long lists scroll sideways like the paper row (one row, never wrapping); short ones wrap so every option stays visible.
        if (scroll) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(options) { chip(it) } }
        else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { options.forEach { chip(it) } }
    }
}

private const val PAGES_SLIDER_MAX = 16

/** A draggable bar like Contrast for 1 to [PAGES_SLIDER_MAX] pages, and Custom for a typed number up to [MAX_PAGES_PER_SHEET]. */
@Composable
private fun PagesPerSheet(value: Int, onChange: (Int) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    val showCustom = custom || value > PAGES_SLIDER_MAX // a bigger count (a saved profile, say) opens in Custom
    var text by remember(value) { mutableStateOf(value.toString()) } // what is typed, which may be empty or 0 on the way to a number
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LabeledSlider(tr("Pages per sheet"), value.coerceAtMost(PAGES_SLIDER_MAX).toFloat(), 1f..PAGES_SLIDER_MAX.toFloat(), "$value", steps = PAGES_SLIDER_MAX - 2) {
            custom = false
            onChange(it.roundToInt())
        }
        if (showCustom) {
            OutlinedTextField(
                value = text,
                onValueChange = { typed ->
                    text = typed.filter { it.isDigit() }.take(2)
                    text.toIntOrNull()?.takeIf { it in 1..MAX_PAGES_PER_SHEET }?.let(onChange) // an empty or 0 field changes nothing yet
                },
                label = { Text(tr("Custom number of pages")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = text.toIntOrNull()?.let { it in 1..MAX_PAGES_PER_SHEET } != true,
                supportingText = { Text(tr("1 to %s on one sheet", MAX_PAGES_PER_SHEET)) },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            TextButton(onClick = { custom = true }) { Text(tr("Custom")) }
        }
    }
}

/** A segment's label shrinks, to 10 sp at the least, before it would be cut off mid-word ("Benutzerdefiniert" in three segments on a phone). */
internal val SegmentLabelSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp)

@Composable
private fun <T> SegmentedChoice(label: String, options: List<T>, selected: T, name: (T) -> String, enabled: (T) -> Boolean = { true }, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, o ->
                SegmentedButton(
                    selected = o == selected,
                    onClick = { onSelect(o) },
                    enabled = enabled(o),
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    label = { Text(name(o), maxLines = 1, autoSize = SegmentLabelSize) },
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, null)
    }
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, text: String, steps: Int = 0, default: Float? = null, onChange: (Float) -> Unit) {
    Column {
        // The row keeps one height with or without Reset, so the slider below doesn't jump when it appears.
        Row(Modifier.heightIn(min = if (default != null) 40.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            if (default != null && value != default) TextButton({ onChange(default) }) { Text(tr("Reset")) }
            Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val state = remember(range, steps) { SliderState(value, steps, range) }
        // The caller owns the value: changes made elsewhere (a loaded profile, a reset) are copied in when no finger is down...
        SideEffect { if (!state.isDragging && state.value != value) state.value = value }
        // ...and a drag moves the thumb itself, because the copy above is skipped while dragging.
        Slider(state, onValueChange = { state.value = it; onChange(it) })
    }
}

@Composable
private fun PinField(pin: String, maxLength: Int, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = pin,
        onValueChange = { typed ->
            val digits = typed.filter { it.isDigit() }
            onChange(if (maxLength > 0) digits.take(maxLength) else digits)
        },
        label = { Text(tr("PIN to release at the printer")) },
        supportingText = { Text(tr("The job waits on the printer until you type this PIN there.")) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth(),
    )
}
