package com.metrolist.music.ui.screens.settings.integrations

import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import com.metrolist.music.LocalPlayerAwareWindowInsets
import com.metrolist.music.R
import com.metrolist.music.constants.AiProviderKey
import com.metrolist.music.lyrics.isValidTranslationUrl
import com.metrolist.music.lyrics.translationApiKeys
import com.metrolist.music.lyrics.translationProviders
import com.metrolist.music.spotify.SpotifyAccount
import com.metrolist.music.ui.component.EnumDialog
import com.metrolist.music.ui.component.Material3SettingsGroup
import com.metrolist.music.ui.component.Material3SettingsItem
import com.metrolist.music.ui.menu.SpotifyImportSetupDialog
import com.metrolist.music.ui.screens.settings.SettingsPage
import com.metrolist.music.ui.utils.backToMain
import com.metrolist.music.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ApiKeysScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val active by rememberPreference(AiProviderKey, "OpenRouter")
    val keys = translationApiKeys.keys
    var editing by remember { mutableStateOf<String?>(null) }
    var spotify by remember { mutableStateOf(false) }
    var assign by remember { mutableStateOf(false) }
    var assignment by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(context) { translationApiKeys.load(context) }
    SettingsPage(
        stringResource(R.string.api_keys_title), navController::navigateUp,
        bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding(),
        onBackToMain = navController::backToMain,
    ) {
        Material3SettingsGroup(
            title = stringResource(R.string.api_keys_translation),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.translate),
                    title = { Text(stringResource(R.string.api_keys_provider_settings)) },
                    description = { Text(stringResource(R.string.api_keys_active, active)) },
                    trailingContent = { Icon(painterResource(R.drawable.arrow_forward), null) },
                    onClick = { navController.navigate("settings/ai") },
                ),
            ),
        )
        Text(stringResource(R.string.api_keys_info), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        when {
            translationApiKeys.failed -> {
                Text(stringResource(R.string.api_key_load_error), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { scope.launch { translationApiKeys.load(context) } }) {
                    Text(stringResource(R.string.retry))
                }
            }
            !translationApiKeys.ready -> LinearProgressIndicator(Modifier.fillMaxWidth())
            else -> {
                if (keys.hasUnassigned) {
                    Text(stringResource(R.string.api_key_unassigned))
                    TextButton(onClick = { assign = true }) { Text(stringResource(R.string.api_key_assign)) }
                }
                Material3SettingsGroup(items = translationProviders.map { provider ->
                    val saved = keys.key(provider).isNotBlank()
                    Material3SettingsItem(
                        icon = painterResource(if (saved) R.drawable.lock else R.drawable.key),
                        title = { Text(if (provider == active) stringResource(R.string.api_keys_active, provider) else provider) },
                        description = { Text(stringResource(if (saved) R.string.api_key_saved else R.string.not_set)) },
                        trailingContent = { Icon(painterResource(R.drawable.edit), null) },
                        isHighlighted = provider == active,
                        onClick = { editing = provider },
                    )
                })
            }
        }
        Material3SettingsGroup(items = listOf(
            Material3SettingsItem(
                icon = painterResource(R.drawable.key),
                title = { Text(stringResource(R.string.spotify_client_id)) },
                description = { Text(stringResource(R.string.spotify_import_title)) },
                onClick = { spotify = true },
            ),
        ))
    }
    editing?.let { EditTranslationKey(it) { editing = null } }
    if (assign) {
        EnumDialog(
            title = stringResource(R.string.api_key_assign),
            current = "",
            values = translationProviders.filter { it != "DeepL" && keys.key(it).isEmpty() } + "delete",
            valueText = { if (it == "delete") stringResource(R.string.delete) else it },
            onDismiss = { assign = false },
            onSelect = { provider ->
                assign = false
                assignment = provider
            },
        )
    }
    assignment?.let { target ->
        val deleting = target == "delete"
        var url by remember { mutableStateOf("") }
        var failed by remember { mutableStateOf(false) }
        var saving by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!saving) assignment = null },
            title = { Text(stringResource(R.string.api_key_assign)) },
            text = {
                androidx.compose.foundation.layout.Column {
                    Text(if (deleting) stringResource(R.string.api_key_delete_confirm)
                        else stringResource(R.string.api_key_assign_confirm, target))
                    if (target == "Custom") {
                        OutlinedTextField(
                            value = url, onValueChange = { url = it }, singleLine = true,
                            label = { Text(stringResource(R.string.ai_base_url)) },
                            isError = url.isNotBlank() && !isValidTranslationUrl(url.trim()),
                        )
                    }
                    if (failed) Text(stringResource(R.string.api_key_error), color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = !saving && (target != "Custom" || isValidTranslationUrl(url.trim())), onClick = {
                    saving = true
                    scope.launch {
                        failed = !translationApiKeys.edit(context) {
                            it.assignLegacy(if (deleting) null else target, url)
                        }
                        saving = false
                        if (!failed) assignment = null
                    }
                }) { Text(stringResource(if (deleting) R.string.delete else R.string.save)) }
            },
            dismissButton = {
                TextButton(enabled = !saving, onClick = { assignment = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
    if (spotify) {
        val account by produceState<SpotifyAccount?>(null, context) {
            value = withContext(Dispatchers.IO) { SpotifyAccount.get(context) }
        }
        account?.let { SpotifyImportSetupDialog(it) { spotify = false } }
    }
}

@Composable
internal fun EditTranslationKey(provider: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    if (!translationApiKeys.ready) {
        LaunchedEffect(context) { translationApiKeys.load(context) }
        if (translationApiKeys.failed) {
            AlertDialog(
                onDismissRequest = onDismiss,
                text = { Text(stringResource(R.string.api_key_load_error)) },
                confirmButton = {
                    TextButton(onClick = { scope.launch { translationApiKeys.load(context) } }) {
                        Text(stringResource(R.string.retry))
                    }
                },
                dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
            )
        }
        return
    }
    val keys = translationApiKeys.keys
    TranslationApiKeyDialog(
        provider = provider,
        hasKey = keys.key(provider).isNotBlank(),
        initialUrl = keys.url(provider),
        onSave = { key, url -> translationApiKeys.edit(context) { it.updated(provider, key, url) } },
        onDismiss = onDismiss,
    )
}
