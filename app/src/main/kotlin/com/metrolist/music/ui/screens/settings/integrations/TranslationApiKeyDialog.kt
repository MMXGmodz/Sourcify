package com.metrolist.music.ui.screens.settings.integrations

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.metrolist.music.R
import com.metrolist.music.lyrics.isValidTranslationUrl
import kotlinx.coroutines.launch

@Composable
internal fun TranslationApiKeyDialog(
    provider: String,
    hasKey: Boolean,
    initialUrl: String,
    onSave: suspend (key: String?, url: String) -> Boolean,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    // Never prefill a stored key or put typed credentials in saved instance state.
    val key = remember(provider) { TextFieldState() }
    var url by remember(provider, initialUrl) { mutableStateOf(initialUrl) }
    var deleting by remember(provider) { mutableStateOf(false) }
    var saving by remember(provider) { mutableStateOf(false) }
    var failed by remember(provider) { mutableStateOf(false) }
    val validUrl = provider != "Custom" || isValidTranslationUrl(url.trim())

    AlertDialog(
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("$provider · ${stringResource(R.string.ai_api_key)}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (deleting) {
                    Text(stringResource(R.string.api_key_delete_confirm))
                } else {
                    if (provider == "Custom") {
                        OutlinedTextField(
                            value = url,
                            onValueChange = { url = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.ai_base_url)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            singleLine = true,
                            enabled = !saving,
                            isError = url.isNotBlank() && !validUrl,
                        )
                        if (url.isNotBlank() && !validUrl) {
                            Text(stringResource(R.string.api_key_url_error), color = MaterialTheme.colorScheme.error)
                        }
                    }
                    OutlinedSecureTextField(
                        state = key,
                        modifier = Modifier.fillMaxWidth(),
                        textObfuscationMode = TextObfuscationMode.Hidden,
                        enabled = !saving,
                        label = { Text(stringResource(if (hasKey) R.string.api_key_replace else R.string.ai_api_key)) },
                    )
                    TranslationProviderHelp(provider)
                    if (hasKey) {
                        TextButton(enabled = !saving, onClick = { failed = false; deleting = true }) {
                            Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                if (failed) Text(stringResource(R.string.api_key_error), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && (deleting || (validUrl && key.text.isNotBlank())),
                onClick = {
                    saving = true
                    failed = false
                    scope.launch {
                        val success = if (deleting) onSave(null, initialUrl) else onSave(key.text.toString().trim(), url.trim())
                        saving = false
                        if (success) onDismiss() else failed = true
                    }
                },
            ) {
                if (deleting) Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                else Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
internal fun TranslationProviderHelp(provider: String) {
    val resource = when (provider) {
        "OpenRouter" -> R.string.ai_provider_openrouter_help
        "OpenAI" -> R.string.ai_provider_openai_help
        "Perplexity" -> R.string.ai_provider_perplexity_help
        "Claude" -> R.string.ai_provider_claude_help
        "Gemini" -> R.string.ai_provider_gemini_help
        "XAi" -> R.string.ai_provider_xai_help
        "Mistral" -> R.string.ai_provider_mistral_help
        "Inception" -> R.string.ai_provider_inception_help
        "DeepL" -> R.string.ai_provider_deepl_help
        else -> return
    }
    val help = stringResource(resource)
    val color = MaterialTheme.colorScheme.primary
    val link = remember(help) { Regex("""https://[^\s]+""").find(help) }
    Text(
        buildAnnotatedString {
            append("$provider · ")
            val offset = length
            append(help)
            if (link != null) {
                val style = SpanStyle(color = color, textDecoration = TextDecoration.Underline)
                addLink(LinkAnnotation.Url(link.value, TextLinkStyles(style = style)),
                    offset + link.range.first, offset + link.range.last + 1)
            }
        },
        style = MaterialTheme.typography.bodyMedium,
    )
}
