package com.nomi.app.ui.app

import com.nomi.app.domain.photo.PhotoJob
import com.nomi.app.ui.logging.FoodLoggingUiState
import kotlinx.coroutines.flow.MutableStateFlow

/** The editable draft is distinct from the immutable request or save currently using it. */
internal class LoggingDraft {
    val mutableLoggingState = MutableStateFlow<FoodLoggingUiState>(FoodLoggingUiState.Input())
    val mutableEditedEntryId = MutableStateFlow<Long?>(null)
    var lastLoggingText = ""
    var destination: LogDestination? = null
    /** The photographed plate this draft came from, until it is saved, queued or dropped. */
    var plate: PhotoJob? = null
}
