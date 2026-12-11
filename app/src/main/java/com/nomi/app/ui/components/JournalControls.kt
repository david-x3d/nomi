package com.nomi.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nomi.app.ui.localization.nomiString
import com.nomi.app.ui.theme.nomiFadeMotionSpec

/** Keep every option in sight, including when a translation wraps to a second line. */
@Composable
internal fun <T> JournalChoices(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = options.size,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().selectableGroup()
            .background(colors.surfaceContainerLow, MaterialTheme.shapes.large).padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (row in options.chunked(columns)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                for (option in row) {
                    val active = option == selected
                    val tint by animateColorAsState(
                        if (active) colors.secondaryContainer else Color.Transparent,
                        nomiFadeMotionSpec(), label = "Selected option",
                    )
                    Box(
                        Modifier.weight(1f).clip(MaterialTheme.shapes.medium).background(tint)
                            .selectable(active, role = Role.RadioButton, onClick = { if (!active) onSelect(option) })
                            .heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label(option), textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (active) colors.onSecondaryContainer else colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun JournalSearch(
    query: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
) {
    val focus = LocalFocusManager.current
    NomiTextField(
        value = query, onValueChange = onChange, modifier = modifier,
        label = label, placeholder = placeholder, leadingIcon = Icons.Default.Search,
        trailingIcon = if (query.isEmpty()) null else {
            { IconButton(onClick = { onChange("") }) { Icon(Icons.Default.Close, nomiString("Clear")) } }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    )
}
