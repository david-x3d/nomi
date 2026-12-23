package com.nomi.app.ui.today

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nomi.app.ui.capture.BarcodeCaptureScreen
import com.nomi.app.ui.capture.PhotoCaptureScreen
import com.nomi.app.ui.capture.PhotoCaptureSubject
import com.nomi.app.ui.localization.nomiString
import com.nomi.app.ui.components.JournalChoices

/** Renders the active inline capture; its state and effects are owned separately. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun InlineTodayCapture(
    capture: TodayCaptureState,
    onQuickMethod: (AddFoodMethod) -> Unit,
    onInlinePhotoSelected: (Uri, String, PhotoCaptureSubject) -> Unit,
    onInlineBarcodeDetected: (String) -> Unit,
) {
    if (capture.showBarcode) {
        BarcodeCaptureScreen(
            inline = true,
            onBack = { capture.showBarcode = false },
            onBarcodeDetected = { barcode ->
                capture.showBarcode = false
                onInlineBarcodeDetected(barcode)
            },
            onManualEntry = {
                capture.showBarcode = false
                onQuickMethod(AddFoodMethod.TYPE)
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    } else capture.subject?.let { subject ->
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (subject != PhotoCaptureSubject.MENU) {
                JournalChoices(
                    listOf(PhotoCaptureSubject.MEAL, PhotoCaptureSubject.BUFFET, PhotoCaptureSubject.NUTRITION_LABEL),
                    subject,
                    {
                        when (it) {
                            PhotoCaptureSubject.MEAL -> nomiString("Photo")
                            PhotoCaptureSubject.BUFFET -> nomiString("Buffet")
                            else -> nomiString("Nutrition label")
                        }
                    },
                    { capture.subject = it },
                )
            }
            PhotoCaptureScreen(
                subject = subject,
                inline = true,
                onBack = { capture.subject = null },
                onPhotoSelected = { uri, mimeType ->
                    capture.subject = null
                    onInlinePhotoSelected(uri, mimeType, subject)
                },
                onManualEntry = {
                    capture.subject = null
                    onQuickMethod(AddFoodMethod.TYPE)
                },
            )
        }
    }
}
