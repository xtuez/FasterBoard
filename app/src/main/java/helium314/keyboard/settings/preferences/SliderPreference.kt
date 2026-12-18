// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SettingsActivity

@Suppress("UNCHECKED_CAST") // it's sort of checked
@Composable
/** Slider preference for Int or Float (weird casting stuff, but should be fine) */
fun <T: Number> SliderPreference(
    name: String,
    modifier: Modifier = Modifier,
    key: String,
    description: @Composable (T) -> String,
    default: T,
    range: ClosedFloatingPointRange<Float>,
    stepSize: Int? = null,
    onValueChanged: (Float?) -> Unit = { },
    onConfirmed: (T) -> Unit = { },
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val b = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0)
        Log.v("irrelevant", "stupid way to trigger recomposition on preference change")
    val initialValue = if (default is Int || default is Float)
        getPrefOfType(prefs, key, default)
    else throw IllegalArgumentException("only float and int are supported")

    var sliderValue by rememberSaveable(initialValue) { mutableFloatStateOf(initialValue.toFloat()) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (sliderValue != default.toFloat()) {
                    TextButton(
                        onClick = {
                            prefs.edit { remove(key) }
                            sliderValue = default.toFloat()
                            onConfirmed(default)
                            onValueChanged(default.toFloat())
                        },
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text(stringResource(R.string.button_default))
                    }
                }
                Text(
                    text = description((if (default is Int) sliderValue.toInt() else sliderValue) as T),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        val intermediateSteps = stepSize?.let {
            ((range.endInclusive - range.start) / it - 1).toInt()
        } ?: 0

        Slider(
            value = sliderValue,
            onValueChange = {
                sliderValue = it
                val finalValue = (if (default is Int) sliderValue.toInt() else sliderValue) as T
                if (default is Int) {
                    prefs.edit { putInt(key, sliderValue.toInt()) }
                } else {
                    prefs.edit { putFloat(key, sliderValue) }
                }
                onConfirmed(finalValue)
            },
            onValueChangeFinished = {
                onValueChanged(sliderValue)
            },
            valueRange = range,
            steps = intermediateSteps
        )
    }
}

@Composable
fun InlineSliderPreference(
    name: String,
    key: String,
    default: Int,
    range: ClosedFloatingPointRange<Float> = 0f..100f,
    modifier: Modifier = Modifier,
    description: @Composable (Int) -> String = { "$it%" },
    onConfirmed: (Int) -> Unit = { },
) {
    SliderPreference(
        name = name,
        modifier = modifier,
        key = key,
        description = description,
        default = default,
        range = range,
        onConfirmed = onConfirmed
    )
}
