package com.nomi.app.integration.photos

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Android 10 and later take a photo from its own app without any storage permission. */
val canSaveToGallery: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

/** Copies a photo the user just took into the gallery. False when it could not be stored. */
suspend fun saveToGallery(context: Context, photo: Uri): Boolean = withContext(Dispatchers.IO) {
    if (!canSaveToGallery) return@withContext false
    val resolver = context.contentResolver
    var target: Uri? = null
    runCatching {
        val row = checkNotNull(
            resolver.insert(
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "Nomi-${System.currentTimeMillis()}.jpg")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Nomi")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                },
            ),
        )
        target = row
        checkNotNull(resolver.openInputStream(photo)).use { input ->
            checkNotNull(resolver.openOutputStream(row)).use { input.copyTo(it) }
        }
        resolver.update(row, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        true
    }.getOrElse {
        // A half-written picture must not show up in the gallery.
        target?.let { row -> runCatching { resolver.delete(row, null, null) } }
        false
    }
}
