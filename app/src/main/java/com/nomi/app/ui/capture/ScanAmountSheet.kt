package com.nomi.app.ui.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Scale
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nomi.app.ui.components.NomiInlineError
import com.nomi.app.ui.components.NomiShapes
import com.nomi.app.ui.components.NomiSheet
import com.nomi.app.ui.components.NomiSheetHeader
import com.nomi.app.ui.components.NomiTextField
import com.nomi.app.ui.feedback.rememberNomiHaptics
import com.nomi.app.ui.localization.nomiString
import com.nomi.app.ui.settings.settingsPageColor

@Composable
internal fun ScanAmountSheet(
    state: ScanAmountUiState,
    onAmountChanged: (String) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberNomiHaptics()
    val canAdd = state.parsedAmount != null && state.error == null
    val add = {
        if (canAdd) {
            haptics.sent()
            onAdd()
        }
    }

    NomiSheet(
        onDismissRequest = onDismiss,
        containerColor = settingsPageColor(),
        modifier = Modifier.testTag("scan_amount_sheet"),
    ) {
        NomiSheetHeader(title = state.productName, icon = Icons.Default.Scale)
        Column(
            modifier = Modifier.fillMaxWidth().imePadding().padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            NomiTextField(
                value = state.amount,
                onValueChange = onAmountChanged,
                label = nomiString("Amount eaten"),
                suffix = state.unit,
                isError = state.amount.isNotBlank() && state.parsedAmount == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
            )
            state.error?.let { NomiInlineError(it) }
            Button(
                onClick = add,
                enabled = canAdd,
                shape = NomiShapes.Action,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Text(nomiString("Add food"))
            }
        }
    }
}
