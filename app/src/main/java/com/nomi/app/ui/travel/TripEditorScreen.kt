package com.nomi.app.ui.travel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.nomi.app.data.local.entity.TripEntity
import com.nomi.app.domain.travel.COUNTRY_CODES
import com.nomi.app.domain.travel.MAX_TRIP_NAME_CHARS
import com.nomi.app.domain.travel.TRIP_RECOVERY_DAYS
import com.nomi.app.domain.travel.TripGoal
import com.nomi.app.domain.travel.TripProblem
import com.nomi.app.domain.travel.goal
import com.nomi.app.domain.travel.isActiveOn
import com.nomi.app.ui.components.JournalSearch
import com.nomi.app.ui.components.NomiDatePickerDialog
import com.nomi.app.ui.components.NomiDialog
import com.nomi.app.ui.components.NomiInlineError
import com.nomi.app.ui.components.NomiPickerField
import com.nomi.app.ui.components.NomiSelectionRow
import com.nomi.app.ui.components.NomiShapes
import com.nomi.app.ui.components.NomiSheet
import com.nomi.app.ui.components.NomiSheetHeader
import com.nomi.app.ui.components.NomiTextField
import com.nomi.app.ui.localization.nomiFormat
import com.nomi.app.ui.localization.nomiLocale
import com.nomi.app.ui.localization.nomiString
import com.nomi.app.ui.settings.SettingsSubpageScaffold
import java.text.Collator
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private enum class TripPicker { START, END, COUNTRY }

private enum class TripConfirmation { END, DELETE }

/** Creates a trip when [trip] is null, otherwise changes it. */
@Composable
internal fun TripEditorScreen(
    trip: TripEntity?,
    today: LocalDate,
    onBack: () -> Unit,
    onSave: (TripEntity, onResult: (TripProblem?) -> Unit) -> Unit,
    onEnd: (Long) -> Unit,
    onDelete: (Long) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(trip?.name.orEmpty()) }
    var start by rememberSaveable { mutableStateOf(trip?.startDate ?: today.toString()) }
    var end by rememberSaveable { mutableStateOf(trip?.endDate ?: today.plusDays(6).toString()) }
    var country by rememberSaveable { mutableStateOf(trip?.country.orEmpty()) }
    var goal by rememberSaveable { mutableStateOf(trip?.goal ?: TripGoal.HOLD) }
    var problem by rememberSaveable { mutableStateOf<TripProblem?>(null) }
    var picker by remember { mutableStateOf<TripPicker?>(null) }
    var confirmation by remember { mutableStateOf<TripConfirmation?>(null) }

    SettingsSubpageScaffold(
        title = nomiString(if (trip == null) "New trip" else "Edit trip"),
        onBack = onBack,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.padding(innerPadding).navigationBarsPadding().imePadding(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "name") {
                NomiTextField(
                    value = name,
                    onValueChange = { name = it.take(MAX_TRIP_NAME_CHARS); problem = null },
                    label = nomiString("Trip name"),
                    isError = problem == TripProblem.NAME,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item(key = "country") {
                NomiPickerField(
                    label = nomiString("Country"),
                    value = country.takeIf(String::isNotBlank)?.let { countryName(it) },
                    placeholder = nomiString("Choose a country"),
                    onClick = { picker = TripPicker.COUNTRY },
                    leadingIcon = Icons.Default.Public,
                    isError = problem == TripProblem.COUNTRY,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item(key = "dates") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    NomiPickerField(
                        label = nomiString("First day"),
                        value = mediumDate(LocalDate.parse(start)),
                        placeholder = "",
                        onClick = { picker = TripPicker.START },
                        leadingIcon = Icons.Default.CalendarMonth,
                        isError = problem == TripProblem.DATES || problem == TripProblem.OVERLAP,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    NomiPickerField(
                        label = nomiString("Last day"),
                        value = mediumDate(LocalDate.parse(end)),
                        placeholder = "",
                        onClick = { picker = TripPicker.END },
                        leadingIcon = Icons.Default.CalendarMonth,
                        isError = problem == TripProblem.DATES || problem == TripProblem.OVERLAP,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item(key = "goal") {
                Column(
                    modifier = Modifier.selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        nomiString("Target during the trip"),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    NomiSelectionRow(
                        title = nomiString("Hold my weight"),
                        description = nomiString("Eat as much as you burn. Your plan stays saved."),
                        icon = Icons.Default.Balance,
                        selected = goal == TripGoal.HOLD,
                        onClick = { goal = TripGoal.HOLD },
                    )
                    NomiSelectionRow(
                        title = nomiString("Keep my normal target"),
                        description = nomiString("Your daily target doesn't change."),
                        icon = Icons.Default.Flag,
                        selected = goal == TripGoal.NORMAL,
                        onClick = { goal = TripGoal.NORMAL },
                    )
                }
            }
            item(key = "explanation") {
                Text(
                    nomiFormat(
                        "Days you don't log won't break your streak. Adaptive TDEE skips the trip and the {0} days after it.",
                        TRIP_RECOVERY_DAYS,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            problem?.let { current ->
                item(key = "problem") { NomiInlineError(problemText(current)) }
            }
            item(key = "actions") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val edited = (trip ?: emptyTrip()).copy(
                                name = name.trim(),
                                startDate = start,
                                endDate = end,
                                country = country,
                                goalMode = goal.name,
                            )
                            onSave(edited) { result -> if (result == null) onBack() else problem = result }
                        },
                        shape = NomiShapes.Action,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) { Text(nomiString("Save trip")) }
                    if (trip != null && trip.isActiveOn(today) && trip.endDate != today.toString()) {
                        FilledTonalButton(
                            onClick = { confirmation = TripConfirmation.END },
                            shape = NomiShapes.Action,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        ) { Text(nomiString("End trip today")) }
                    }
                    if (trip != null) {
                        TextButton(
                            onClick = { confirmation = TripConfirmation.DELETE },
                            shape = NomiShapes.Action,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        ) { Text(nomiString("Delete trip")) }
                    }
                }
            }
        }
    }

    when (picker) {
        TripPicker.START -> TripDatePicker(LocalDate.parse(start), { picker = null }) { picked ->
            // Moving the start moves the whole trip, so its length survives the correction.
            val length = LocalDate.parse(end).toEpochDay() - LocalDate.parse(start).toEpochDay()
            start = picked.toString()
            end = picked.plusDays(length.coerceAtLeast(0)).toString()
            problem = null
        }
        TripPicker.END -> TripDatePicker(LocalDate.parse(end), { picker = null }) { picked ->
            end = picked.toString()
            problem = null
        }
        TripPicker.COUNTRY -> CountrySheet(
            selected = country,
            onDismiss = { picker = null },
            onSelect = { country = it; problem = null; picker = null },
        )
        null -> Unit
    }

    if (trip != null) when (confirmation) {
        TripConfirmation.END -> NomiDialog(
            onDismissRequest = { confirmation = null },
            title = nomiString("End this trip?"),
            confirmLabel = nomiString("End trip"),
            onConfirm = { confirmation = null; onEnd(trip.id); onBack() },
            dismissLabel = nomiString("Cancel"),
        ) { Text(nomiString("Today is its last day. Your normal target is back tomorrow.")) }
        TripConfirmation.DELETE -> NomiDialog(
            onDismissRequest = { confirmation = null },
            title = nomiString("Delete this trip?"),
            confirmLabel = nomiString("Delete"),
            onConfirm = { confirmation = null; onDelete(trip.id); onBack() },
            dismissLabel = nomiString("Cancel"),
            destructive = true,
        ) { Text(nomiString("Your food log stays. Only the trip is removed.")) }
        null -> Unit
    }
}

private fun emptyTrip() = TripEntity(
    name = "", startDate = "", endDate = "", country = "", goalMode = TripGoal.HOLD.name,
    createdAtEpochMillis = 0, updatedAtEpochMillis = 0,
)

@Composable
private fun problemText(problem: TripProblem): String = when (problem) {
    TripProblem.NAME -> nomiString("Give the trip a name.")
    TripProblem.COUNTRY -> nomiString("Choose a country.")
    TripProblem.DATES -> nomiString("The last day can't be before the first, and a trip can last up to a year.")
    TripProblem.OVERLAP -> nomiString("Another trip already covers some of these days.")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripDatePicker(initial: LocalDate, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )
    NomiDatePickerDialog(
        state = state,
        onDismissRequest = onDismiss,
        onConfirm = {
            state.selectedDateMillis?.let { onPicked(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
            onDismiss()
        },
        confirmLabel = nomiString("Select"),
        dismissLabel = nomiString("Cancel"),
        showModeToggle = false,
    )
}

@Composable
private fun CountrySheet(selected: String, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    val locale = nomiLocale()
    val countries = remember(locale) {
        val collator = Collator.getInstance(locale)
        COUNTRY_CODES.map { it to countryName(it, locale) }.sortedWith { a, b -> collator.compare(a.second, b.second) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    val shown = countries.filter { (code, name) ->
        query.isBlank() || name.contains(query.trim(), ignoreCase = true) || code.equals(query.trim(), ignoreCase = true)
    }
    NomiSheet(onDismissRequest = onDismiss) {
        NomiSheetHeader(title = nomiString("Choose a country"))
        JournalSearch(
            query = query,
            onChange = { query = it },
            label = nomiString("Search countries"),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(shown, key = { it.first }) { (code, name) ->
                NomiSelectionRow(title = name, selected = code == selected, onClick = { onSelect(code) })
            }
        }
    }
}
