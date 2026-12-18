// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.createPrefKeyForBooleanSettings
import helium314.keyboard.latin.utils.FoldableUtils
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SettingsActivity

@Composable
fun KeyboardScalePreference(
    name: String,
    baseKey: String,
    dimensions: List<String>,
    defaults: Array<Float>,
    range: ClosedFloatingPointRange<Float>,
    description: (Float) -> String,
    onDone: () -> Unit
) {
    if (defaults.size != 1.shl(dimensions.size))
        throw ArithmeticException("defaults size does not match with dimensions, expected ${1.shl(dimensions.size)}, got ${defaults.size}")

    val (variants, keys) = remember(dimensions, baseKey) { createVariantsAndKeys(dimensions, baseKey) }
    val foldedString = stringResource(R.string.folded)
    val ctx = LocalContext.current
    val prefs = ctx.prefs()

    val b = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0)
        Log.v("irrelevant", "stupid way to trigger recomposition on preference change")

    var checked by rememberSaveable(dimensions) {
        mutableStateOf(dimensions.map { FoldableUtils.isFoldable || !it.contains(foldedString) })
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        if (dimensions.size > 1) {
            dimensions.forEachIndexed { i, dimension ->
                // hide "folded" box for non-foldables
                if (FoldableUtils.isFoldable || !dimension.contains(foldedString)) {
                    DimensionCheckbox(checked[i], dimension) {
                        checked = checked.mapIndexed { j, c -> if (i == j) it else c }
                    }
                }
            }
        }

        variants.forEachIndexed { i, variant ->
            val key = keys[i]
            val initialValue = prefs.getFloat(key, defaults[i])
            var sliderPosition by rememberSaveable(initialValue) { mutableFloatStateOf(initialValue) }

            val forbiddenDimensions = dimensions.filterIndexed { index, _ -> !checked[index] }
            val visible = variant.split(SPLIT).none { it in forbiddenDimensions }

            AnimatedVisibility(visible, exit = fadeOut(), enter = fadeIn()) {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = variant.ifEmpty { stringResource(R.string.button_default) },
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (sliderPosition != defaults[i]) {
                                TextButton(
                                    onClick = {
                                        prefs.edit { remove(key) }
                                        sliderPosition = defaults[i]
                                        onDone()
                                    },
                                    modifier = Modifier.padding(end = 8.dp)
                                ) {
                                    Text(stringResource(R.string.button_default))
                                }
                            }
                            Text(
                                text = description(sliderPosition),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Slider(
                        value = sliderPosition,
                        onValueChange = {
                            sliderPosition = it
                            if (sliderPosition == defaults[i]) {
                                prefs.edit { remove(key) }
                            } else {
                                prefs.edit { putFloat(key, sliderPosition) }
                            }
                            onDone()
                        },
                        valueRange = range,
                        onValueChangeFinished = {
                            // Already handled real-time in onValueChange
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun DimensionCheckbox(checked: Boolean, dimension: String, onCheckedChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = { onCheckedChange(it) }
        )
        Text(dimension)
    }
}

private fun createVariantsAndKeys(dimensions: List<String>, baseKey: String): Pair<List<String>, List<String>> {
    val variants = mutableListOf("")
    val keys = mutableListOf(createPrefKeyForBooleanSettings(baseKey, 0, dimensions.size))
    var i = 1
    dimensions.forEach { dimension ->
        variants.toList().forEach { variant ->
            if (variant.isEmpty()) variants.add(dimension)
            else variants.add(variant + SPLIT + dimension)
            keys.add(createPrefKeyForBooleanSettings(baseKey, i, dimensions.size))
            i++
        }
    }
    return variants to keys
}

private const val SPLIT = " / "
