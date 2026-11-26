package com.studyapp.android.core.ui

import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

/** Controlled slider using the current Material state API. */
@Composable fun StudySlider(value: Float, onValueChange: (Float)->Unit, modifier: Modifier=Modifier, valueRange: ClosedFloatingPointRange<Float> = 0f..1f, steps: Int=0, onValueChangeFinished: (() -> Unit)?=null) {
    val state=remember(steps,valueRange) { SliderState(value,steps,valueRange) }
    SideEffect { state.value=value }
    Slider(state=state,onValueChange={ state.value=it;onValueChange(it) },onValueChangeFinished=onValueChangeFinished,modifier=modifier)
}
