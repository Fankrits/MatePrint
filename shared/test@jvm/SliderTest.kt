package com.fankrits.mateprint

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/** A slider in the settings panel is dragged the way a person does it, on the real panel; the thumb has to go with the pointer. */
@OptIn(ExperimentalTestApi::class)
class SliderTest {
    @Test
    fun the_thumb_follows_a_drag_of_the_contrast_slider() = runComposeUiTest {
        val vm = testViewModel()
        setContent { MaterialTheme { SettingsPanel(vm) } }
        val contrast = SemanticsMatcher("is the Contrast slider") {
            it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.range == -100f..100f
        }
        val slider = onAllNodes(contrast)[0].also { it.performScrollTo() }
        fun thumb() = slider.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)!!.current

        // Each step is its own call: events inside one call are only delivered when it ends.
        slider.performMouseInput { moveTo(center) }
        slider.performMouseInput { press() }
        slider.performMouseInput { moveTo(center + Offset(60f, 0f)) }
        waitForIdle()
        assertTrue(vm.config.contrast > 0, "the setting did not change: ${vm.config.contrast}")
        // The thumb moves smoothly and the setting is rounded, so they differ by less than one step.
        assertTrue(abs(thumb() - vm.config.contrast) < 1f, "the thumb stayed at ${thumb()} while the setting went to ${vm.config.contrast}")

        slider.performMouseInput { moveTo(center + Offset(120f, 0f)) }
        slider.performMouseInput { release() }
        waitForIdle()
        assertTrue(abs(thumb() - vm.config.contrast) < 1f, "after letting go the thumb is at ${thumb()}, the setting at ${vm.config.contrast}")
        assertTrue(thumb() > 20f, "the thumb ended at ${thumb()}")
    }
}
