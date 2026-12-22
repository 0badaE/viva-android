package com.noop.ui.viva

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.noop.data.DemoSeeder
import com.noop.data.DemoValue
import com.noop.data.DemoValues
import com.noop.ui.AppViewModel
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val groups = listOf(
    "Scores" to listOf(DemoValue.RECOVERY, DemoValue.SLEEP, DemoValue.STRAIN, DemoValue.STRESS),
    "Viva Age" to listOf(DemoValue.VIVA_AGE, DemoValue.PACE),
    "Viva Age habits (averages)" to DemoValue.entries.filter { it.habit != null },
    "Last night's sleep" to listOf(DemoValue.ASLEEP, DemoValue.NEED, DemoValue.EFFICIENCY, DemoValue.CONSISTENCY),
    "Vitals" to listOf(
        DemoValue.HRV, DemoValue.RESTING_HR, DemoValue.RESPIRATORY_RATE, DemoValue.BLOOD_OXYGEN, DemoValue.SKIN_TEMP,
    ),
    "Activity and strap" to listOf(DemoValue.STEPS, DemoValue.CALORIES, DemoValue.BATTERY),
)

/** Demo build only: choose the numbers the demo shows for today. Each change is stored as it is made. */
@Composable
fun VivaDemoNumbersScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var numbers by remember { mutableStateOf<Map<DemoValue, Double>>(emptyMap()) }
    suspend fun reload() {
        val chosen = DemoValues.chosen(context)
        val fresh = withContext(Dispatchers.Default) {
            val age = loadVivaAgeState(viewModel, vivaLoaderKey(viewModel.vivaDays.value), context) as? VivaAgeState.Ready
            DemoSeeder.today(chosen) + age?.result?.let(::vivaAgeNumbers).orEmpty()
        }
        // A newer choice has its own reload on the way; showing this one would pull the slider back.
        if (DemoValues.chosen(context) == chosen) numbers = fresh
    }
    val days by viewModel.vivaDays.collectAsStateWithLifecycle()
    LaunchedEffect(days) { reload() }

    // The view model's scope, so leaving the page straight after a change does not lose it.
    fun store() {
        viewModel.viewModelScope.launch {
            withContext(Dispatchers.Default) { DemoSeeder.rewriteToday(viewModel.repo) { DemoValues.chosen(context) } }
            // Home skips re-reading Stress while the daily rows are unchanged, and a stress edit changes none of them.
            viewModel.todayCardsLoadedSig = null
            reload()
        }
    }

    VivaDetailScaffold(title = "Demo Numbers", onBack = onBack) {
        Text(
            "Type a number or drag its slider. Each one changes only itself, and one past its limit goes to the limit.",
            style = VivaFont.caption, color = VivaStyle.textSecondary, modifier = Modifier.padding(horizontal = 4.dp),
        )
        groups.forEach { (title, values) ->
            VivaCard(title = title) {
                values.forEach { value ->
                    numbers[value]?.let { number ->
                        NumberRow(value, number) { DemoValues.choose(context, value, it); store() }
                    }
                }
            }
        }
        VivaCardButton("Reset to the original numbers") { DemoValues.reset(context); store() }
    }
}

/** The numbers the Viva Age page shows for [r]: the age, its pace and the six-month habit averages. */
private fun vivaAgeNumbers(r: com.noop.analytics.VivaAge.Result): Map<DemoValue, Double> = buildMap {
    put(DemoValue.VIVA_AGE, r.age)
    put(DemoValue.PACE, r.pace)
    DemoValue.entries.forEach { v -> r.sixMonth.values[v.habit]?.let { put(v, it) } }
}

/** A box to type the exact number in, over a slider for a quick one. */
@Composable
private fun NumberRow(value: DemoValue, number: Double, onChoose: (Double) -> Unit) {
    var shown by remember(number) { mutableStateOf(number) }
    var text by remember(shown) { mutableStateOf(demoNumberText(value, shown)) }
    var typing by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    fun commit() {
        val typed = parseDemoNumber(value, text)
        if (typed != null && text != demoNumberText(value, shown)) { shown = typed; onChoose(typed) }
        text = demoNumberText(value, shown)
    }
    // Back out of the page mid-edit keeps what was typed, as closing the keyboard does.
    val commitNow by rememberUpdatedState(::commit)
    DisposableEffect(Unit) { onDispose { if (typing) commitNow() } }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VivaCardTitle(value.label, Modifier.weight(1f))
            BasicTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                textStyle = VivaFont.valueSmall.copy(color = VivaStyle.textPrimary, textAlign = TextAlign.End),
                cursorBrush = SolidColor(VivaStyle.textPrimary),
                keyboardOptions = KeyboardOptions(keyboardType = if (value.isTime) KeyboardType.Text else KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                modifier = Modifier
                    .width(84.dp)
                    .background(VivaStyle.inset, RoundedCornerShape(VivaStyle.tileRadius))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .onFocusChanged { if (typing && !it.isFocused) commit(); typing = it.isFocused }
                    .semantics { contentDescription = value.label },
            )
            Text(value.unit, Modifier.width(30.dp), style = VivaFont.unit, color = VivaStyle.textSecondary)
        }
        Slider(
            value = shown.toFloat(),
            onValueChange = { shown = ((it / value.step).roundToInt() * value.step).coerceIn(value.min, value.max) },
            onValueChangeFinished = { onChoose(shown) },
            valueRange = value.min.toFloat()..value.max.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = VivaStyle.textPrimary, activeTrackColor = VivaStyle.strain, inactiveTrackColor = VivaStyle.textTertiary,
            ),
            modifier = Modifier.semantics {
                contentDescription = value.label
                stateDescription = "${demoNumberText(value, shown)} ${value.unit}"
            },
        )
    }
}

private val DemoValue.minutesPerUnit: Double?
    get() = if (this == DemoValue.ASLEEP || this == DemoValue.NEED) 1.0 else if (unit == "h") 60.0 else null
private val DemoValue.isTime get() = minutesPerUnit != null

/** [number] as the box shows it: h:mm for a length of time, else plain digits. */
internal fun demoNumberText(value: DemoValue, number: Double): String {
    value.minutesPerUnit?.let { return VivaAgeText.hours(number * it / 60) }
    return if (value.step < 1.0) "%.1f".format(Locale.US, number) else number.roundToInt().toString()
}

/** The number typed in the box, held to [value]'s limits; a time may be h:mm or hours (7:30 or 7.5). Null when it is no number. */
internal fun parseDemoNumber(value: DemoValue, text: String): Double? {
    val parts = text.trim().replace(',', '.').split(':')
    val number = parts[0].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
    val perUnit = value.minutesPerUnit
    val typed = when {
        perUnit == null -> number.takeIf { parts.size == 1 }
        parts.size == 1 -> number * 60 / perUnit
        else -> parts[1].toIntOrNull()?.takeIf { parts.size == 2 && it in 0..59 }?.let { (number * 60 + it) / perUnit }
    }
    return typed?.coerceIn(value.min, value.max)
}
