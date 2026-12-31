package com.metrolist.music.lyrics

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.util.writeBytes
import androidx.datastore.preferences.core.Preferences
import com.metrolist.music.constants.AiProviderKey
import com.metrolist.music.constants.DeeplApiKey
import com.metrolist.music.constants.OpenRouterApiKey
import com.metrolist.music.constants.OpenRouterBaseUrlKey
import com.metrolist.music.constants.OpenRouterDefaultBaseUrl
import com.metrolist.music.utils.AndroidCredentialCipher
import com.metrolist.music.utils.dataStore
import com.metrolist.music.utils.safeDataStoreEdit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException

private val endpoints = mapOf(
    "OpenRouter" to OpenRouterDefaultBaseUrl,
    "OpenAI" to "https://api.openai.com/v1/chat/completions",
    "Perplexity" to "https://api.perplexity.ai/chat/completions",
    "Claude" to "https://api.anthropic.com/v1/chat/completions",
    "Gemini" to "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
    "XAi" to "https://api.x.ai/v1/chat/completions",
    "Mistral" to "https://api.mistral.ai/v1/chat/completions",
    "Inception" to "https://api.inceptionlabs.ai/v1/chat/completions",
    "DeepL" to "", // DeepLService selects the Free or Pro endpoint.
    "Custom" to "",
)
internal val translationProviders = endpoints.keys.toList()

internal fun isValidTranslationUrl(url: String): Boolean {
    val parsed = url.toHttpUrlOrNull() ?: return false
    return parsed.isHttps && parsed.username.isEmpty() && parsed.password.isEmpty() && parsed.fragment == null
}

private const val CUSTOM_URL = "customUrl"
private const val UNASSIGNED = "unassigned"

// A custom endpoint and its key are always replaced together. Never read a destination
// independently from a restored preference while sending a key stored on this device.
internal class TranslationKeys(private val values: Map<String, String> = emptyMap()) {
    fun url(provider: String): String =
        if (provider == "Custom") values[CUSTOM_URL].orEmpty() else endpoints[provider].orEmpty()

    fun key(provider: String): String =
        if (provider in endpoints) values[provider].orEmpty() else ""

    val hasUnassigned get() = !values[UNASSIGNED].isNullOrBlank()

    fun updated(provider: String, key: String?, url: String): TranslationKeys {
        require(provider in endpoints)
        val next = values.toMutableMap()
        if (key == null) {
            next.remove(provider)
            if (provider == "Custom") next.remove(CUSTOM_URL)
        } else {
            require(key.isNotBlank() && key.trim().all { it.code in 33..126 })
            if (provider == "Custom") {
                require(isValidTranslationUrl(url.trim()))
                next[CUSTOM_URL] = url.trim()
            }
            next[provider] = key.trim()
        }
        return TranslationKeys(next)
    }

    fun assignLegacy(provider: String?, url: String = ""): TranslationKeys {
        val next = values.toMutableMap()
        val key = requireNotNull(next.remove(UNASSIGNED))
        if (provider == null) return TranslationKeys(next)
        require(provider != "DeepL" && provider !in next)
        return TranslationKeys(next).updated(provider, key, url)
    }

    fun migrate(prefs: Preferences): TranslationKeys {
        val next = values.toMutableMap()
        prefs[DeeplApiKey]?.trim()?.takeIf(String::isNotEmpty)?.let { next.putIfAbsent("DeepL", it) }
        val shared = prefs[OpenRouterApiKey].orEmpty().trim()
        if (shared.isNotEmpty()) {
            val provider = prefs[AiProviderKey] ?: "OpenRouter"
            val url = prefs[OpenRouterBaseUrlKey]?.trim() ?: if (provider == "OpenRouter") OpenRouterDefaultBaseUrl else ""
            // The old field was shared. If the previous target is ambiguous, ask before using it.
            when {
                provider == "Custom" && isValidTranslationUrl(url) && provider !in next -> {
                    next[provider] = shared
                    next[CUSTOM_URL] = url
                }
                provider != "DeepL" && provider != "Custom" && (endpoints[provider] == url ||
                    provider == "Claude" && url == "https://api.anthropic.com/v1/messages") ->
                    next.putIfAbsent(provider, shared)
                shared !in next.values -> next.putIfAbsent(UNASSIGNED, shared)
            }
        }
        return TranslationKeys(next)
    }

    fun encrypted(cipher: AndroidCredentialCipher): ByteArray =
        cipher.encrypt(JSONObject(values).toString()).encodeToByteArray()
}

internal val translationApiKeys = TranslationKeyStore()

internal class TranslationKeyStore(
    private val cipher: AndroidCredentialCipher = AndroidCredentialCipher("sourcify_translation_keys_v1"),
) {
    private val mutex = Mutex()
    var keys by mutableStateOf(TranslationKeys())
        private set
    var ready by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set

    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "translation-keys"))

    suspend fun load(context: Context): Boolean = guarded {
        if (ready) return@guarded
        val file = file(context)
        val current = try {
            val json = JSONObject(cipher.decrypt(file.readFully().decodeToString()))
            TranslationKeys(json.keys().asSequence().associateWith { json.getString(it) })
        } catch (_: FileNotFoundException) {
            TranslationKeys()
        }
        val prefs = context.dataStore.data.first()
        if (prefs.contains(OpenRouterApiKey) || prefs.contains(DeeplApiKey)) {
            val migrated = current.migrate(prefs)
            file.writeBytes(migrated.encrypted(cipher))
            check(context.safeDataStoreEdit {
                it.remove(OpenRouterApiKey)
                it.remove(DeeplApiKey)
                it.remove(OpenRouterBaseUrlKey)
            })
            keys = migrated
        } else {
            keys = current
        }
        ready = true
        failed = false
    }.also { if (!it) failed = true }

    suspend fun edit(context: Context, change: (TranslationKeys) -> TranslationKeys): Boolean = guarded {
        check(ready)
        val updated = change(keys)
        file(context).writeBytes(updated.encrypted(cipher))
        keys = updated
    }

    private suspend fun guarded(block: suspend () -> Unit): Boolean = withContext(Dispatchers.IO) {
        try {
            mutex.withLock { block() }
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Neither provider replies nor key material belong in crash reports.
            false
        }
    }
}
