package com.nomi.app.ui.travel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Luggage
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nomi.app.data.local.entity.TripEntity
import com.nomi.app.domain.travel.TripGoal
import com.nomi.app.domain.travel.firstDay
import com.nomi.app.domain.travel.goal
import com.nomi.app.domain.travel.isActiveOn
import com.nomi.app.domain.travel.lastDay
import com.nomi.app.ui.components.NomiShapes
import com.nomi.app.ui.localization.nomiFormat
import com.nomi.app.ui.localization.nomiLocale
import com.nomi.app.ui.localization.nomiString
import com.nomi.app.ui.settings.SettingsLink
import com.nomi.app.ui.settings.SettingsSubpageScaffold
import com.nomi.app.ui.settings.settingsGroup
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Every trip, the running one first. */
@Composable
internal fun TripsScreen(
    trips: List<TripEntity>,
    today: LocalDate,
    onBack: () -> Unit,
    onOpen: (Long) -> Unit,
    onNew: () -> Unit,
) {
    val running = trips.filter { it.isActiveOn(today) }
    val upcoming = trips.filter { it.firstDay > today }.sortedBy(TripEntity::startDate)
    val past = trips.filter { it.lastDay < today }.sortedByDescending(TripEntity::startDate)
    SettingsSubpageScaffold(
        title = nomiString("Trips"),
        onBack = onBack,
        bottomBar = {
            Button(
                onClick = onNew,
                shape = NomiShapes.Action,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .heightIn(min = 56.dp),
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(nomiString("Plan a trip"))
            }
        },
    ) { innerPadding ->
        LazyColumn(contentPadding = innerPadding) {
            if (trips.isEmpty()) item(key = "empty") { NoTrips() }
            tripGroup("running", { nomiString("Now") }, running, today, onOpen)
            tripGroup("upcoming", { nomiString("Upcoming") }, upcoming, today, onOpen)
            tripGroup("past", { nomiString("Past") }, past, today, onOpen)
            item(key = "end") { Spacer(Modifier.height(16.dp)) }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.tripGroup(
    key: String,
    title: @Composable () -> String,
    trips: List<TripEntity>,
    today: LocalDate,
    onOpen: (Long) -> Unit,
) {
    if (trips.isEmpty()) return
    settingsGroup(title = title, key = key, rows = trips.map { trip ->
        {
            SettingsLink(
                icon = { Icon(Icons.Default.Luggage, contentDescription = null) },
                title = trip.name,
                supporting = "${countryName(trip.country)} · ${tripDates(trip)}",
                status = if (trip.isActiveOn(today)) {
                    val day = ChronoUnit.DAYS.between(trip.firstDay, today) + 1
                    val days = ChronoUnit.DAYS.between(trip.firstDay, trip.lastDay) + 1
                    nomiFormat("Day {0} of {1}", day, days) + " · " + goalLabel(trip.goal)
                } else {
                    null
                },
                supportingColor = MaterialTheme.colorScheme.primary,
                onClick = { onOpen(trip.id) },
                iconColor = if (trip.isActiveOn(today)) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.secondary
                },
            )
        }
    })
}

@Composable
private fun NoTrips() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(PaddingValues(horizontal = 32.dp, vertical = 56.dp)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            Icons.Default.Luggage,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(nomiString("No trips yet"), style = MaterialTheme.typography.titleLarge)
        Text(
            nomiString("On a trip, days you don't log won't break your streak, and Nomi looks food up in the country you're in."),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun goalLabel(goal: TripGoal): String = when (goal) {
    TripGoal.HOLD -> nomiString("Holding your weight")
    TripGoal.NORMAL -> nomiString("Normal target")
}

@Composable
internal fun countryName(code: String): String = countryName(code, nomiLocale())

internal fun countryName(code: String, locale: Locale): String =
    runCatching { Locale.Builder().setRegion(code).build().getDisplayCountry(locale) }
        .getOrNull()?.ifBlank { null } ?: code

@Composable
internal fun tripDates(trip: TripEntity): String =
    "${mediumDate(trip.firstDay)} – ${mediumDate(trip.lastDay)}"

@Composable
internal fun mediumDate(date: LocalDate): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(nomiLocale()))
