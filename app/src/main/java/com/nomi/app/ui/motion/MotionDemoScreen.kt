package com.nomi.app.ui.motion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nomi.app.ui.theme.NomiTheme

private const val ExampleInput = "2 eggs scrambled in butter, a slice of sourdough toast, half an avocado and an oat flat white"
private const val ExampleSummary = "2 eggs, sourdough toast, avocado, oat flat white"

@Composable
internal fun MotionDemoScreen(modifier: Modifier = Modifier, previewSummary: Boolean = false) {
    var draft by rememberSaveable { mutableStateOf(ExampleInput) }
    var revealing by rememberSaveable { mutableStateOf(false) }
    var summarized by rememberSaveable { mutableStateOf(previewSummary) }
    val focus = LocalFocusManager.current
    val ink = MaterialTheme.colorScheme.onSurface
    val style = MaterialTheme.typography.bodyLarge
    val showingSummary = revealing || summarized

    Surface(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.safeDrawingPadding().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Food summary", style = MaterialTheme.typography.headlineSmall)
            Box(Modifier.fillMaxWidth()) {
                // Both strings reserve their height while the live editor is visible.
                AmySummaryWipe(
                    original = draft,
                    summary = ExampleSummary,
                    reveal = showingSummary,
                    modifier = Modifier.alpha(if (showingSummary) 1f else 0f),
                    style = style,
                    onFinished = { revealing = false; summarized = true },
                )
                if (!showingSummary) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 3,
                        textStyle = style.copy(color = ink),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    )
                }
            }
            Button(
                enabled = !revealing && draft.isNotBlank(),
                onClick = {
                    focus.clearFocus()
                    if (summarized) {
                        draft = ExampleInput
                        summarized = false
                    } else {
                        revealing = true
                    }
                },
            ) {
                Text(if (summarized) "Reset" else "Summarize")
            }
        }
    }
}

@Preview(name = "Summary wipe – light", showBackground = true, widthDp = 390, heightDp = 360)
@Composable
private fun MotionDemoLight() {
    NomiTheme(darkTheme = false, dynamicColor = false) { MotionDemoScreen() }
}

@Preview(name = "Summary wipe – dark", showBackground = true, widthDp = 390, heightDp = 360)
@Composable
private fun MotionDemoDark() {
    NomiTheme(darkTheme = true, dynamicColor = false) { MotionDemoScreen() }
}
