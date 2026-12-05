package com.nomi.app.ui.update

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nomi.app.ui.components.NomiDialog
import com.nomi.app.ui.localization.nomiFormat
import com.nomi.app.ui.localization.nomiString
import com.nomi.app.update.UpdateAvailability

@Composable
fun UpdateAvailableDialog(
    availability: UpdateAvailability.Available,
    canDownload: Boolean,
    downloading: Boolean,
    failed: Boolean,
    onConfirm: () -> Unit,
    onViewUpdate: () -> Unit,
    onDismiss: () -> Unit,
) {
    NomiDialog(
        onDismissRequest = onDismiss,
        icon = Icons.Default.SystemUpdate,
        title = nomiString("Nomi update available"),
        subtitle = nomiFormat("Nomi {0} is available.", availability.version),
        confirmLabel = if (canDownload) nomiString("Install update") else nomiString("View update"),
        onConfirm = onConfirm,
        confirmEnabled = !downloading,
        dismissLabel = nomiString("Later"),
        onDismissAction = onDismiss,
        contentSpacing = 12.dp,
    ) {
        if (downloading) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 28.dp))
        }
        if (failed) {
            Column(Modifier.padding(horizontal = 28.dp)) {
                Text(
                    text = nomiString("Could not prepare the update."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = onViewUpdate) { Text(nomiString("View update")) }
            }
        }
        if (availability.summary.isNotBlank()) {
            // A release body is untrusted text from the internet: bounded height, and it scrolls
            // rather than growing the dialog past the screen.
            Column(
                modifier = Modifier
                    .heightIn(max = 180.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 28.dp),
            ) {
                Text(
                    text = availability.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
