package com.nomi.app.ui.onboarding

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import com.nomi.app.ai.model.AiProviderKind
import com.nomi.app.ui.components.NomiSecureWindow
import com.nomi.app.ui.feedback.rememberNomiHaptics
import com.nomi.app.ui.localization.nomiFormat
import com.nomi.app.ui.localization.nomiString
import com.nomi.app.ui.settings.AiKeyField
import com.nomi.app.ui.settings.EXA_KEY_PAGE_URL
import com.nomi.app.ui.settings.KeyPageLink
import com.nomi.app.ui.settings.StoredKeyField
import com.nomi.app.ui.settings.keyPageName
import com.nomi.app.ui.settings.keyPageUrl
import com.nomi.app.ui.settings.localizedDisplayName

@Composable
internal fun AiKeyScreen(
    provider: AiProviderKind,
    onProviderChange: (AiProviderKind) -> Unit,
    readKeyPresence: suspend (AiProviderKind) -> Pair<Boolean, Boolean>,
    onConnectKeys: ConnectAiKeys,
    onContinue: () -> Unit,
) {
    NomiSecureWindow()
    val uriHandler = LocalUriHandler.current
    val haptics = rememberNomiHaptics()
    val usesExa = provider != AiProviderKind.OPEN_ROUTER
    // Keep typed credentials in memory and clear them when their destination changes.
    var primaryKey by remember(provider) { mutableStateOf("") }
    // The Exa key goes to Exa whichever model reads its results, so switching keeps it.
    var exaKey by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var failure by remember(provider) { mutableStateOf<String?>(null) }
    var failedField by remember(provider) { mutableStateOf<AiKeyField?>(null) }
    var stored by remember(provider) { mutableStateOf(false to false) }
    LaunchedEffect(provider) { stored = readKeyPresence(provider) }

    val (primaryStored, exaStored) = stored
    val ready = (primaryStored || primaryKey.isNotBlank()) &&
        (!usesExa || exaStored || exaKey.isNotBlank())

    fun submit() {
        if (checking || !ready) return
        checking = true
        failure = null
        failedField = null
        onConnectKeys(provider, primaryKey, exaKey) { success, message, field ->
            checking = false
            if (success) {
                primaryKey = ""
                exaKey = ""
                haptics.confirmed()
                onContinue()
            } else {
                haptics.failed()
                failure = message
                failedField = field
            }
        }
    }

    QuestionPage(
        title = nomiString("Connect your AI keys"),
        supportingText = nomiString("Choose OpenAI or Gemini with an Exa key for nutrition research, or OpenRouter with one API key."),
        error = failure,
        onContinue = ::submit,
        continueLabel = if (checking) nomiString("Checking…") else nomiString("Check and save keys"),
        continueEnabled = !checking && ready,
        secondaryAction = {
            TextButton(
                onClick = onContinue,
                enabled = !checking,
                modifier = Modifier.testTag("onboarding_skip_ai_key"),
            ) { Text(nomiString("Skip for now")) }
        },
    ) {
        val choices = listOf(AiProviderKind.OPEN_AI, AiProviderKind.GEMINI, AiProviderKind.OPEN_ROUTER)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            choices.forEachIndexed { index, choice ->
                SegmentedButton(
                    selected = provider == choice,
                    onClick = {
                        haptics.selected()
                        onProviderChange(choice)
                    },
                    enabled = !checking,
                    shape = SegmentedButtonDefaults.itemShape(index, choices.size),
                    label = {
                        // "Google Gemini" does not fit a third of a phone's width.
                        Text(
                            if (choice == AiProviderKind.GEMINI) "Gemini" else choice.localizedDisplayName(),
                            maxLines = 1,
                        )
                    },
                )
            }
        }
        StoredKeyField(
            value = primaryKey,
            onValueChange = {
                primaryKey = it
                failure = null
                failedField = null
            },
            name = nomiFormat("{0} API key", provider.localizedDisplayName()),
            stored = primaryStored,
            enabled = !checking,
            isError = failedField == AiKeyField.PRIMARY,
            imeAction = if (usesExa) ImeAction.Next else ImeAction.Done,
            onDone = { if (!usesExa) submit() },
            modifier = Modifier.testTag(
                when (provider) {
                    AiProviderKind.OPEN_AI -> "onboarding_openai_key"
                    AiProviderKind.GEMINI -> "onboarding_gemini_key"
                    else -> "onboarding_openrouter_key"
                },
            ),
        )
        provider.keyPageUrl()?.let { url ->
            KeyPageLink(
                label = nomiFormat("Get a key from {0}", provider.keyPageName()),
                onClick = { runCatching { uriHandler.openUri(url) } },
            )
        }
        if (usesExa) {
            StoredKeyField(
                value = exaKey,
                onValueChange = {
                    exaKey = it
                    failure = null
                    failedField = null
                },
                name = nomiString("Exa API key"),
                stored = exaStored,
                enabled = !checking,
                isError = failedField == AiKeyField.SEARCH,
                imeAction = ImeAction.Done,
                onDone = ::submit,
                modifier = Modifier.testTag("onboarding_exa_key"),
            )
            KeyPageLink(
                label = nomiFormat("Get a key from {0}", "Exa"),
                onClick = { runCatching { uriHandler.openUri(EXA_KEY_PAGE_URL) } },
            )
        }
        Text(
            text = nomiString(
                "The keys are stored encrypted on this phone and are only sent to their " +
                    "providers. You can switch to another provider in Settings.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
