package com.nomi.app.ui.photos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nomi.app.integration.logging.PendingLoggingStatus
import com.nomi.app.ui.app.MealPlate
import com.nomi.app.ui.app.PlateFood
import com.nomi.app.ui.components.NomiCard
import com.nomi.app.ui.components.NomiDialog
import com.nomi.app.ui.components.NomiShapes
import com.nomi.app.ui.components.NomiTextField
import com.nomi.app.ui.localization.nomiFormat
import com.nomi.app.ui.localization.nomiLocale
import com.nomi.app.ui.localization.nomiString
import com.nomi.app.ui.logging.asInput
import com.nomi.app.ui.logging.toAmountOrNull
import kotlin.math.roundToInt

data class PlateActions(
    val onAddLeftovers: (plateId: String) -> Unit = {},
    val onRemoveLeftovers: (plateId: String) -> Unit = {},
    val onDelete: (plateId: String) -> Unit = {},
    val onAmount: (logId: Long, amount: Double) -> Unit = { _, _ -> },
    val onAddPlate: () -> Unit = {},
)

/** One photographed plate: what was on it, what came back, and what can still be changed. */
@Composable
internal fun PlateCard(plate: MealPlate, number: Int, count: Int, actions: PlateActions) {
    var editing by remember { mutableStateOf<PlateFood?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val locale = nomiLocale()

    NomiCard(contentPadding = PaddingValues(18.dp), spacing = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (count > 1) nomiFormat("Plate {0}", number) else nomiString("Your plate"),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Text(
                nomiFormat("{0} kcal", plate.calories.roundToInt()),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            IconButton(onClick = { confirmDelete = true }) {
                Icon(Icons.Default.Delete, contentDescription = nomiString("Delete plate"))
            }
        }

        if (plate.photo != null || plate.leftoverPhoto != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                plate.photo?.let {
                    StoredPhoto(it, nomiString("Before eating"), Modifier.weight(1f).aspectRatio(4f / 3f))
                }
                plate.leftoverPhoto?.let {
                    StoredPhoto(it, nomiString("Leftovers"), Modifier.weight(1f).aspectRatio(4f / 3f))
                }
            }
        }

        plate.foods.forEach { food ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = nomiString("Change amount"),
                    ) { editing = food },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(food.name, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "${food.amount.asInput(locale)} ${food.unit}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (food.served != null && food.leftover != null) {
                        Text(
                            if (food.setByHand) {
                                nomiString("Set by hand")
                            } else {
                                nomiFormat(
                                    "Served {0}, left over {1}",
                                    "${food.served.asInput(locale)} ${food.leftoverUnit}",
                                    "${food.leftover.asInput(locale)} ${food.leftoverUnit}",
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
                Text(nomiFormat("{0} kcal", food.calories.roundToInt()), style = MaterialTheme.typography.bodyMedium)
            }
        }

        when (plate.leftoverStatus) {
            null -> Unit
            PendingLoggingStatus.PROCESSING -> LeftoverStatus(nomiString("Working out what's left…"))
            PendingLoggingStatus.QUEUED_OFFLINE ->
                LeftoverStatus(nomiString("The leftovers are taken off when you're back online."))
            else -> LeftoverStatus(nomiString("The leftover photo couldn't be read. Try again from Today or take a new one."))
        }

        val again = plate.hasLeftovers || plate.leftoverStatus != null
        FilledTonalButton(
            onClick = { actions.onAddLeftovers(plate.id) },
            shape = NomiShapes.Action,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Icon(Icons.Outlined.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(nomiString(if (again) "Retake leftover photo" else "Photograph leftovers"))
        }
        if (plate.hasLeftovers) {
            TextButton(
                onClick = { actions.onRemoveLeftovers(plate.id) },
                shape = NomiShapes.Action,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(nomiString("I ate everything")) }
        }
    }

    editing?.let { food ->
        AmountDialog(food, onDismiss = { editing = null }) { amount ->
            editing = null
            actions.onAmount(food.logId, amount)
        }
    }
    if (confirmDelete) {
        NomiDialog(
            onDismissRequest = { confirmDelete = false },
            title = nomiString("Delete this plate?"),
            confirmLabel = nomiString("Delete"),
            onConfirm = { confirmDelete = false; actions.onDelete(plate.id) },
            dismissLabel = nomiString("Cancel"),
            destructive = true,
        ) { Text(nomiString("Its foods and photos are removed. The other plates stay.")) }
    }
}

@Composable
internal fun AddPlateButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = NomiShapes.Action,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        Icon(Icons.Outlined.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(8.dp))
        Text(nomiString("Add another plate"))
    }
}

@Composable
private fun LeftoverStatus(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun AmountDialog(food: PlateFood, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    val locale = nomiLocale()
    var text by rememberSaveable { mutableStateOf(food.amount.asInput(locale)) }
    NomiDialog(
        onDismissRequest = onDismiss,
        title = food.name,
        confirmLabel = nomiString("Save"),
        onConfirm = { text.toAmountOrNull()?.let(onSave) },
        confirmEnabled = text.toAmountOrNull() != null,
        dismissLabel = nomiString("Cancel"),
    ) {
        NomiTextField(
            value = text,
            onValueChange = { text = it },
            label = nomiString("Amount eaten"),
            suffix = food.unit,
            isError = text.toAmountOrNull() == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        if (food.leftover != null) {
            Text(
                nomiString("Your amount stays, even if you photograph the leftovers again."),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
