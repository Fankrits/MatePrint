package com.fankrits.mateprint

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fankrits.mateprint.resources.Res
import com.fankrits.mateprint.resources.ic_add
import com.fankrits.mateprint.resources.ic_close
import com.fankrits.mateprint.resources.ic_remove
import org.jetbrains.compose.resources.painterResource
import kotlin.math.roundToInt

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
    fun edit(f: PrintJobConfig.() -> PrintJobConfig) { vm.config = vm.config.f() }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.profiles) { p ->
                InputChip(
                    selected = p.config == cfg,
                    onClick = { vm.config = p.config },
                    label = { Text(p.name) },
                    trailingIcon = {
                        Icon(painterResource(Res.drawable.ic_close), "Delete profile", Modifier.size(InputChipDefaults.IconSize).clickable { vm.profiles.remove(p) })
                    },
                )
            }
            item {
                AssistChip(
                    onClick = {
                        if (vm.profiles.none { it.config == cfg }) vm.profiles.add(Profile("${printer?.name ?: "Any printer"} · ${eff.summary()}", cfg))
                    },
                    leadingIcon = { Icon(painterResource(Res.drawable.ic_add), null, Modifier.size(AssistChipDefaults.IconSize)) },
                    label = { Text("Save current") },
                )
            }
        }

        // Sizes this printer offers come first; the rest stay selectable and get a pre-flight hint.
        val papers = if (caps == null) Papers.all else Papers.all.sortedBy { it !in caps.paper }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(papers) { p -> FilterChip(selected = p == cfg.paper, onClick = { edit { copy(paper = p) } }, label = { Text(p.name) }) }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(2f), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                ToggleButton(cfg.color, { edit { copy(color = true) } }, Modifier.weight(1f), shapes = ButtonGroupDefaults.connectedLeadingButtonShapes()) { Text("Color") }
                ToggleButton(!cfg.color, { edit { copy(color = false) } }, Modifier.weight(1f), shapes = ButtonGroupDefaults.connectedTrailingButtonShapes()) { Text("B&W") }
            }
            ToggleButton(cfg.duplex, { edit { copy(duplex = it) } }, Modifier.weight(1f)) { Text("Duplex") }
        }

        HorizontalDivider()

        Heading("Layout")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Copies", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            FilledTonalIconButton(onClick = { edit { copy(copies = copies - 1) } }, enabled = cfg.copies > 1) { MIcon(Res.drawable.ic_remove, "Fewer copies") }
            Text("${cfg.copies}", Modifier.widthIn(min = 44.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            FilledTonalIconButton(onClick = { edit { copy(copies = copies + 1) } }, enabled = cfg.copies < 99) { MIcon(Res.drawable.ic_add, "More copies") }
        }
        SegmentedChoice("Pages per sheet", listOf(1, 2, 4), cfg.pagesPerSheet, { "$it" }) { edit { copy(pagesPerSheet = it) } }
        ChipChoice("Image size", ImageSizes.all, cfg.imageSize, { it.name }, scroll = true) { edit { copy(imageSize = it) } }
        SegmentedChoice("Scaling", Scaling.entries, cfg.scaling, { it.label }) { edit { copy(scaling = it) } }
        SegmentedChoice("Orientation", Orientation.entries, cfg.orientation, { it.label }) { edit { copy(orientation = it) } }
        SegmentedChoice("Margins", MarginMode.entries, cfg.marginMode, { it.label }) { edit { copy(marginMode = it) } }
        if (cfg.marginMode == MarginMode.Custom) {
            LabeledSlider("Margin", cfg.customMarginMm, 0f..30f, "${cfg.customMarginMm.roundToInt()} mm") { edit { copy(customMarginMm = it.roundToInt().toFloat()) } }
        }
        ChipChoice("Position", Position.entries, cfg.position, { it.label }, scroll = true) { edit { copy(position = it) } }
        OutlinedTextField(
            value = cfg.pageRange,
            onValueChange = { edit { copy(pageRange = it) } },
            label = { Text("Page range") },
            placeholder = { Text("All pages, or e.g. 1-3, 5") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Heading("Quality")
        ChipChoice("Resolution", listOf(203, 300, 600, 1200), cfg.dpi, { "$it dpi" }) { edit { copy(dpi = it) } }
        if (!eff.color) ChipChoice("Dithering", Dither.entries, cfg.dither, { it.label }) { edit { copy(dither = it) } }
        LabeledSlider("Contrast", cfg.contrast.toFloat(), -100f..100f, "${cfg.contrast}") { edit { copy(contrast = it.roundToInt()) } }
        LabeledSlider("Brightness", cfg.brightness.toFloat(), -100f..100f, "${cfg.brightness}") { edit { copy(brightness = it.roundToInt()) } }

        if (caps?.thermal == true) {
            Heading("Thermal")
            LabeledSlider("Density", cfg.density.toFloat(), 1f..8f, "${cfg.density}", steps = 6) { edit { copy(density = it.roundToInt()) } }
            SwitchRow("Cut after printing", cfg.cutAfter) { edit { copy(cutAfter = it) } }
        }
    }
}

@Composable
private fun Heading(text: String) =
    Text(text, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipChoice(label: String, options: List<T>, selected: T, name: (T) -> String, scroll: Boolean = false, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        val chip: @Composable (T) -> Unit = { o -> FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(name(o)) }) }
        // Long lists scroll sideways like the paper row; short ones wrap so every option stays visible.
        if (scroll) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(options) { chip(it) } }
        else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { options.forEach { chip(it) } }
    }
}

@Composable
private fun <T> SegmentedChoice(label: String, options: List<T>, selected: T, name: (T) -> String, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, o ->
                SegmentedButton(
                    selected = o == selected,
                    onClick = { onSelect(o) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    label = { Text(name(o), maxLines = 1) },
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, null)
    }
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, text: String, steps: Int = 0, onChange: (Float) -> Unit) {
    Column {
        Row {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value, onChange, valueRange = range, steps = steps)
    }
}
