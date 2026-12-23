package com.nomi.app.ui.logging

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nomi.app.ai.model.ParsedFoodItem
import com.nomi.app.ai.model.PhotoAmountOption
import com.nomi.app.ai.model.PhotoAmountQuestion
import com.nomi.app.ui.components.NomiTextField
import com.nomi.app.ui.localization.nomiFormat
import com.nomi.app.ui.localization.nomiLocale
import com.nomi.app.ui.localization.nomiString
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

/** What can be corrected about a photographed plate before it is logged. */
data class PhotoDraftActions(
    val onAddSidePhoto: () -> Unit = {},
    val onAmountChanged: (index: Int, amount: Double) -> Unit = { _, _ -> },
    /** Null skips the question. */
    val onAnswer: (PhotoAmountOption?) -> Unit = {},
)

/** One field per recognized food. Gone once the words were edited, because then they count. */
@Composable
internal fun PhotoAmounts(state: FoodLoggingUiState.PhotoReview, actions: PhotoDraftActions) {
    if (!state.isEdited) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.recognizedItems.forEachIndexed { index, item ->
                // A new reading of the plate starts its fields afresh, a typed amount keeps its own.
                key(index, item.name, state.hasSidePhoto) {
                    PhotoAmountRow(item) { actions.onAmountChanged(index, it) }
                }
            }
        }
    }
    OutlinedButton(
        onClick = actions.onAddSidePhoto,
        enabled = !state.isEdited,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Icon(Icons.Outlined.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(8.dp))
        Text(nomiString(if (state.hasSidePhoto) "Retake side photo" else "Add side photo"))
    }
    if (!state.hasSidePhoto) {
        Text(
            nomiString("A photo from the side shows how high the food is piled."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PhotoAmountRow(item: ParsedFoodItem, onAmount: (Double) -> Unit) {
    val locale = nomiLocale()
    var text by rememberSaveable {
        mutableStateOf((item.gramsEquivalent ?: item.quantity)?.asInput(locale).orEmpty())
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(item.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        NomiTextField(
            value = text,
            onValueChange = { typed ->
                text = typed
                typed.toAmountOrNull()?.let(onAmount)
            },
            isError = text.toAmountOrNull() == null,
            suffix = if (item.gramsEquivalent != null) "g" else item.unit.orEmpty(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.width(132.dp),
        )
    }
}

/** The one question a photo may ask. The answers are taps, and none is required. */
@Composable
internal fun PhotoQuestionCard(question: PhotoAmountQuestion, onAnswer: (PhotoAmountOption?) -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(question.text, style = MaterialTheme.typography.titleMedium)
            question.options.forEach { option ->
                FilledTonalButton(
                    onClick = { onAnswer(option) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(option.label) }
            }
            TextButton(onClick = { onAnswer(null) }, modifier = Modifier.align(Alignment.End)) {
                Text(nomiString("Skip"))
            }
        }
    }
}

/** A typed amount with either decimal mark; null while it is empty, zero or not a number. */
internal fun String.toAmountOrNull(): Double? =
    trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }

internal fun Double.asInput(locale: Locale): String =
    NumberFormat.getNumberInstance(locale).apply {
        isGroupingUsed = false
        maximumFractionDigits = 1
    }.format(BigDecimal.valueOf(this).setScale(1, RoundingMode.HALF_UP))
