package com.nomi.app.ui.photos

import com.nomi.app.ui.settings.ToggleSetting
import androidx.compose.material.icons.filled.PhotoLibrary
import com.nomi.app.ui.settings.SettingsInfo
import com.nomi.app.ui.components.NomiDialog
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.filled.Storage
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nomi.app.data.local.entity.ReferenceObjectEntity
import com.nomi.app.domain.photo.MAX_REFERENCE_NAME_CHARS
import com.nomi.app.domain.photo.MAX_REFERENCE_OBJECTS
import com.nomi.app.domain.photo.isUsable
import com.nomi.app.ui.components.JournalChoices
import com.nomi.app.ui.components.NomiShapes
import com.nomi.app.ui.components.NomiSheet
import com.nomi.app.ui.components.NomiSheetHeader
import com.nomi.app.ui.components.NomiTextField
import com.nomi.app.ui.localization.nomiFormat
import com.nomi.app.ui.localization.nomiLocale
import com.nomi.app.ui.localization.nomiString
import com.nomi.app.ui.logging.asInput
import com.nomi.app.ui.logging.toAmountOrNull
import com.nomi.app.ui.settings.SettingsLink
import com.nomi.app.ui.settings.SettingsSubpageScaffold
import com.nomi.app.ui.settings.settingsGroup

data class PhotoStorage(val count: Int = 0, val bytes: Long = 0)

/** Everything about meal photos that is not one meal: their storage and what Nomi measures against. */
@Composable
internal fun PhotoSettingsScreen(
    objects: List<ReferenceObjectEntity>,
    storage: PhotoStorage,
    /** Null where the phone is too old to do it without a storage permission. */
    saveToGallery: Boolean?,
    onSaveToGallery: (Boolean) -> Unit,
    onDeletePhotos: () -> Unit,
    onBack: () -> Unit,
    onSave: (ReferenceObjectEntity) -> Unit,
    onDelete: (Long) -> Unit,
) {
    // Id 0 is an object that does not exist yet.
    var editedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val locale = nomiLocale()
    val size = Formatter.formatShortFileSize(LocalContext.current, storage.bytes)

    SettingsSubpageScaffold(title = nomiString("Meal photos"), onBack = onBack) { innerPadding ->
        LazyColumn(
            modifier = Modifier.padding(innerPadding).navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            saveToGallery?.let { checked ->
                settingsGroup(
                    key = "gallery",
                    rows = listOf {
                        ToggleSetting(
                            icon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                            title = nomiString("Save photos to gallery"),
                            supporting = nomiString("Photos you take in Nomi"),
                            checked = checked,
                            onCheckedChange = onSaveToGallery,
                            iconColor = MaterialTheme.colorScheme.primary,
                        )
                    },
                )
            }
            settingsGroup(
                title = { nomiString("Reference objects") },
                key = "references",
                rows = objects.map { reference ->
                    {
                        SettingsLink(
                            icon = { Icon(Icons.Default.Straighten, contentDescription = null) },
                            title = reference.name,
                            supporting = reference.heightMm?.let {
                                nomiFormat("{0} × {1} mm", reference.widthMm.asInput(locale), it.asInput(locale))
                            } ?: nomiFormat("{0} mm across", reference.widthMm.asInput(locale)),
                            onClick = { editedId = reference.id },
                            iconColor = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
            )
            item(key = "add") {
                Column(
                    Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        nomiString("Measure something you often have beside your plate, such as your fork or a bank card. When it's in the photo, Nomi uses its real size to estimate portions."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(
                        onClick = { editedId = 0L },
                        enabled = objects.size < MAX_REFERENCE_OBJECTS,
                        shape = NomiShapes.Action,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) { Text(nomiString("Add object")) }
                }
            }
            settingsGroup(
                title = { nomiString("Storage") },
                key = "storage",
                rows = listOf {
                    SettingsInfo(
                        icon = { Icon(Icons.Default.Storage, contentDescription = null) },
                        title = size,
                        supporting = nomiFormat("Photos on this phone: {0}", storage.count),
                        iconColor = MaterialTheme.colorScheme.primary,
                    )
                },
            )
            item(key = "delete") {
                Column(
                    Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        nomiString("Nomi's copies stay on this phone without location data. Backups don't include them, and deleting them here leaves your gallery alone."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = { confirmDelete = true },
                        enabled = storage.count > 0,
                        shape = NomiShapes.Action,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) { Text(nomiString("Delete all photos")) }
                }
            }
        }
    }

    if (confirmDelete) {
        NomiDialog(
            onDismissRequest = { confirmDelete = false },
            title = nomiString("Delete all meal photos?"),
            confirmLabel = nomiString("Delete"),
            onConfirm = { confirmDelete = false; onDeletePhotos() },
            dismissLabel = nomiString("Cancel"),
            destructive = true,
        ) { Text(nomiString("Your food log stays. Deleted photos can't be brought back.")) }
    }
    editedId?.let { id ->
        ReferenceObjectSheet(
            reference = objects.firstOrNull { it.id == id },
            onDismiss = { editedId = null },
            onSave = { editedId = null; onSave(it) },
            onDelete = { editedId = null; onDelete(id) },
        )
    }
}

@Composable
private fun ReferenceObjectSheet(
    reference: ReferenceObjectEntity?,
    onDismiss: () -> Unit,
    onSave: (ReferenceObjectEntity) -> Unit,
    onDelete: () -> Unit,
) {
    val locale = nomiLocale()
    var name by rememberSaveable { mutableStateOf(reference?.name.orEmpty()) }
    var round by rememberSaveable { mutableStateOf(reference != null && reference.heightMm == null) }
    var width by rememberSaveable { mutableStateOf(reference?.widthMm?.asInput(locale).orEmpty()) }
    var height by rememberSaveable { mutableStateOf(reference?.heightMm?.asInput(locale).orEmpty()) }
    val edited = ReferenceObjectEntity(
        id = reference?.id ?: 0,
        name = name.trim(),
        widthMm = width.toAmountOrNull() ?: 0.0,
        heightMm = if (round) null else height.toAmountOrNull() ?: 0.0,
        createdAtEpochMillis = reference?.createdAtEpochMillis ?: 0,
    )

    NomiSheet(onDismissRequest = onDismiss) {
        NomiSheetHeader(title = nomiString(if (reference == null) "New object" else "Edit object"))
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            NomiTextField(
                value = name,
                onValueChange = { name = it.take(MAX_REFERENCE_NAME_CHARS) },
                label = nomiString("Name"),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            JournalChoices(
                options = listOf(false, true),
                selected = round,
                label = { nomiString(if (it) "Round" else "Rectangular") },
                onSelect = { round = it },
            )
            MillimetreField(nomiString(if (round) "Diameter" else "Width"), width) { width = it }
            if (!round) MillimetreField(nomiString("Length"), height) { height = it }
            Text(
                nomiString("Between 5 and 2000 mm."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { onSave(edited) },
                enabled = edited.isUsable(),
                shape = NomiShapes.Action,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) { Text(nomiString("Save")) }
            if (reference != null) {
                TextButton(
                    onClick = onDelete,
                    shape = NomiShapes.Action,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) { Text(nomiString("Delete")) }
            }
        }
    }
}

@Composable
private fun MillimetreField(label: String, value: String, onValue: (String) -> Unit) {
    NomiTextField(
        value = value,
        onValueChange = onValue,
        label = label,
        suffix = "mm",
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}
