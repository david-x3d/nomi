package com.nomi.app.ui.today

import androidx.compose.animation.core.snap
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Scale
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nomi.app.ui.feedback.rememberNomiHaptics
import com.nomi.app.ui.format.quantityDisplay
import com.nomi.app.ui.localization.nomiFormat
import com.nomi.app.ui.localization.nomiLocale
import com.nomi.app.ui.localization.nomiString
import com.nomi.app.ui.motion.AmySummaryWipe
import com.nomi.app.ui.theme.animationsAreDisabled
import com.nomi.app.ui.theme.nomiLayoutMotionSpec
import kotlin.math.roundToInt

/*
 * The logged rows of the Today page: the line itself, its swipe-to-delete wrapper and the short
 * undo window a deleted row keeps its place for.
 */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SwipeToDeleteFoodRow(
    entry: TodayFoodEntry,
    onOpenDetails: () -> Unit,
    onEditText: (Int) -> Unit,
    onDelete: () -> Unit,
    onDuplicate: () -> Unit,
    onFavorite: () -> Unit,
    onRevealFinished: () -> Unit,
) {
    val deleteLabel = nomiFormat("Delete {0}", entry.name)
    val duplicateLabel = nomiString("Duplicate")
    val detailsLabel = nomiFormat("Nutrition for {0}", entry.name)
    val editLabel = nomiFormat("Rewrite {0}", entry.name)
    val haptics = rememberNomiHaptics()
    var deleteRequested by remember(entry.id) { mutableStateOf(false) }
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.EndToStart -> {
                    if (!deleteRequested) {
                        deleteRequested = true
                        onDelete()
                        true
                    } else {
                        false
                    }
                }
                SwipeToDismissBoxValue.StartToEnd -> {
                    haptics.confirmed()
                    onDuplicate()
                    false
                }
                SwipeToDismissBoxValue.Settled -> false
            }
        },
        positionalThreshold = { distance -> distance * 0.32f },
    )
    val armedDelete = dismissState.targetValue == SwipeToDismissBoxValue.EndToStart
    val armedDuplicate = dismissState.targetValue == SwipeToDismissBoxValue.StartToEnd
    val armed = armedDelete || armedDuplicate
    val revealScale by animateFloatAsState(
        targetValue = if (armed) 1f else 0.82f,
        animationSpec = tween(durationMillis = 180),
        label = "Swipe reveal",
    )
    // The moment letting go would trigger the action is felt, so the swipe has a clear
    // threshold you can find without watching it.
    LaunchedEffect(armed) {
        if (armed) haptics.deleteArmed()
    }

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            val isDuplicate = dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            val containerColor = if (isDuplicate) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            }
            val contentColor = if (isDuplicate) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onErrorContainer
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 5.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(containerColor)
                    .padding(horizontal = 24.dp),
                contentAlignment = if (isDuplicate) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Row(
                    modifier = Modifier.graphicsLayer {
                        scaleX = revealScale
                        scaleY = revealScale
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isDuplicate) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            tint = contentColor,
                        )
                        Text(
                            text = duplicateLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = contentColor,
                        )
                    } else {
                        Text(
                            text = nomiString("Delete"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = contentColor,
                        )
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = null,
                            tint = contentColor,
                        )
                    }
                }
            }
        },
        modifier = Modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(label = editLabel) {
                    onEditText(entry.reeditableText().length)
                    true
                },
                CustomAccessibilityAction(label = detailsLabel) {
                    onOpenDetails()
                    true
                },
                CustomAccessibilityAction(label = duplicateLabel) {
                    onDuplicate()
                    true
                },
                CustomAccessibilityAction(label = deleteLabel) {
                    if (!deleteRequested) {
                        deleteRequested = true
                        onDelete()
                    }
                    true
                },
            )
        },
    ) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest) {
            NotesFoodRow(
                entry = entry,
                onOpenDetails = onOpenDetails,
                onEditText = onEditText,
                onDuplicate = onDuplicate,
                onFavorite = onFavorite,
                onRevealFinished = onRevealFinished,
                onDelete = onDelete,
            )
        }
    }
}

@Composable
internal fun InlineDeletedFoodRow(
    entry: TodayFoodEntry,
    onUndo: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = entry.name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
            )
            TextButton(onClick = onUndo) {
                Text(
                    text = nomiString("Undo"),
                    maxLines = 1,
                    softWrap = false,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
internal fun RestoringFoodRow(entry: TodayFoodEntry) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(
                text = nomiFormat("Restoring {0}", entry.name),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
            )
        }
    }
}

/**
 * A logged entry as a line of the page.
 *
 * The words behave like written text: touching them puts the caret where it was touched and
 * hands the line to the keyboard, so a wrong word is corrected where it stands. The calories
 * stay a separate target that opens the entry's details, and holding the line does the same,
 * because the numbers are a different subject from the sentence that produced them.
 */
@Composable
private fun NotesFoodRow(
    entry: TodayFoodEntry,
    onOpenDetails: () -> Unit,
    onEditText: (Int) -> Unit,
    onDuplicate: () -> Unit,
    onFavorite: () -> Unit,
    onRevealFinished: () -> Unit,
    onDelete: () -> Unit,
) {
    val haptics = rememberNomiHaptics()
    var actionCaret by remember(entry.id) { mutableStateOf<Int?>(null) }
    fun openQuickActions(caret: Int = entry.reeditableText().length) {
        haptics.selected()
        actionCaret = caret
    }
    fun closeQuickActions() {
        actionCaret = null
    }
    val finalDescription = remember(entry.name, entry.brand) { entry.rowDescription() }
    val originalDescription = entry.revealText?.trim()
        ?.takeIf { it.isNotBlank() && it != finalDescription }
    val reduceMotion = animationsAreDisabled()
    var revealComplete by rememberSaveable(entry.id, originalDescription) { mutableStateOf(false) }
    val showOriginal = originalDescription != null && !reduceMotion && !revealComplete
    val calorieAlpha by animateFloatAsState(
        targetValue = if (showOriginal) 0f else 1f,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 220, delayMillis = 130),
        label = "Reveal nutrient value",
    )
    val locale = nomiLocale()
    val isGrouped = entry.groupItems.size > 1
    val amountDisplay = remember(entry.amount, entry.unit, entry.grams, entry.amountText, locale) {
        entry.quantityDisplay(locale).withContext
    }
    val detailsLabel = nomiFormat("Nutrition for {0}", entry.name)
    val primaryClickLabel = nomiString("Quick actions")
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = primaryClickLabel,
                    onLongClickLabel = nomiString("Quick actions"),
                    onLongClick = {
                        haptics.held()
                        actionCaret = entry.reeditableText().length
                    },
                    onClick = {
                        openQuickActions()
                    },
                )
                .heightIn(min = 64.dp)
                .padding(horizontal = 24.dp, vertical = 14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f).animateContentSize(nomiLayoutMotionSpec()),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (showOriginal) {
                    AmySummaryWipe(
                        original = originalDescription,
                        summary = finalDescription,
                        reveal = true,
                        onFinished = {
                            revealComplete = true
                            onRevealFinished()
                        },
                    )
                } else {
                    var descriptionLayout by remember(entry.id) {
                        mutableStateOf<TextLayoutResult?>(null)
                    }
                    Text(
                        text = finalDescription,
                        modifier = Modifier
                            .pointerInput(entry.id, finalDescription) {
                                detectTapGestures(
                                    onLongPress = {
                                        haptics.held()
                                        actionCaret = entry.reeditableText().length
                                    },
                                    onTap = { position ->
                                        if (isGrouped) {
                                            openQuickActions()
                                        } else {
                                            val tapped = descriptionLayout
                                                ?.getOffsetForPosition(position) ?: finalDescription.length
                                            openQuickActions(entry.reeditableCaretForDescription(tapped))
                                        }
                                    },
                                )
                            },
                        onTextLayout = { descriptionLayout = it },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (entry.amountText.isNotBlank() || entry.amount > 0.0) {
                    var amountLayout by remember(entry.id) {
                        mutableStateOf<TextLayoutResult?>(null)
                    }
                    Text(
                        text = amountDisplay,
                        modifier = if (showOriginal) {
                            Modifier.graphicsLayer { alpha = 0f }.clearAndSetSemantics {}
                        } else Modifier.pointerInput(entry.id, amountDisplay) {
                            detectTapGestures(
                                onLongPress = {
                                    haptics.held()
                                    actionCaret = entry.reeditableText().length
                                },
                                onTap = { position ->
                                    if (isGrouped) {
                                        openQuickActions()
                                    } else {
                                        val tapped = amountLayout
                                            ?.getOffsetForPosition(position) ?: 0
                                        openQuickActions(entry.reeditableCaretForAmount(tapped))
                                    }
                                },
                            )
                        },
                        onTextLayout = { amountLayout = it },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = "${entry.calories.roundToInt()} kcal",
                // The calorie count is a direct shortcut to details.
                modifier = Modifier
                    .graphicsLayer {
                        alpha = calorieAlpha
                        translationY = (1f - calorieAlpha) * 5.dp.toPx()
                    }
                    .then(
                        if (showOriginal) Modifier.clearAndSetSemantics {} else Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = detailsLabel,
                            onClick = onOpenDetails,
                        ),
                    )
                    .heightIn(min = 44.dp)
                    .wrapContentHeight(Alignment.Top),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
            )
        }
        actionCaret?.let { caret ->
            FoodActionSheet(
                title = entry.name,
                icon = Icons.Default.RestaurantMenu,
                onDismiss = ::closeQuickActions,
            ) {
                FoodActionMenuItem(
                    icon = Icons.Default.Info,
                    label = nomiString("Nutrition details"),
                    onClick = {
                        closeQuickActions()
                        onOpenDetails()
                    },
                )
                FoodActionMenuItem(
                    icon = Icons.Default.Notes,
                    label = nomiString("Edit text"),
                    onClick = {
                        closeQuickActions()
                        onEditText(caret)
                    },
                )
                FoodActionMenuItem(
                    icon = Icons.Default.Refresh,
                    label = nomiString("Duplicate"),
                    onClick = {
                        closeQuickActions()
                        haptics.confirmed()
                        onDuplicate()
                    },
                )
                FoodActionMenuItem(
                    icon = Icons.Default.FavoriteBorder,
                    label = nomiString("Favorite"),
                    onClick = {
                        closeQuickActions()
                        haptics.confirmed()
                        onFavorite()
                    },
                )
                FoodActionMenuItem(
                    icon = Icons.Default.Delete,
                    label = nomiString("Delete"),
                    destructive = true,
                    onClick = {
                        closeQuickActions()
                        onDelete()
                    },
                )
            }
        }
    }
}
