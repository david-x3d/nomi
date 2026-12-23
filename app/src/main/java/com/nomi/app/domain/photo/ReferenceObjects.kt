package com.nomi.app.domain.photo

import com.nomi.app.data.local.entity.ReferenceObjectEntity
import java.math.BigDecimal

const val MAX_REFERENCE_NAME_CHARS = 60
const val MAX_REFERENCE_OBJECTS = 20
val REFERENCE_SIZE_MM = 5.0..2_000.0

fun ReferenceObjectEntity.isUsable(): Boolean =
    name.isNotBlank() && name.length <= MAX_REFERENCE_NAME_CHARS &&
        widthMm in REFERENCE_SIZE_MM && (heightMm == null || heightMm in REFERENCE_SIZE_MM)

/** The measured size as the vision model reads it, e.g. "round, 180 mm in diameter". */
fun ReferenceObjectEntity.sizeInEnglish(): String =
    heightMm?.let { "${widthMm.millimetres()} x ${it.millimetres()} mm" }
        ?: "round, ${widthMm.millimetres()} mm in diameter"

fun Double.millimetres(): String =
    BigDecimal.valueOf(this).setScale(1, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
