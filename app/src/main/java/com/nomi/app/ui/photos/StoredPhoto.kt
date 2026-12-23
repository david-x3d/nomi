package com.nomi.app.ui.photos

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import java.io.File

/** A photo from Nomi's private storage. */
@Composable
internal fun StoredPhoto(file: File, description: String, modifier: Modifier = Modifier) {
    AsyncImage(
        model = file,
        contentDescription = description,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
}
