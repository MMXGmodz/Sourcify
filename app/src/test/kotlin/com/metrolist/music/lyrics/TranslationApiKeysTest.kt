package com.metrolist.music.lyrics

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.preferencesOf
import androidx.test.core.app.ApplicationProvider
import com.metrolist.music.constants.AiProviderKey
import com.metrolist.music.constants.DeeplApiKey
import com.metrolist.music.constants.OpenRouterApiKey
import com.metrolist.music.constants.OpenRouterBaseUrlKey
import com.metrolist.music.constants.OpenRouterDefaultBaseUrl
import com.metrolist.music.utils.AndroidCredentialCipher
import com.metrolist.music.utils.dataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.crypto.KeyGenerator

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class TranslationApiKeysTest {
    private val custom = "https://translate.example.org/v1/chat/completions"

    @Test
    fun providersAreIndependentAndHaveFixedEndpoints() {
        var keys = TranslationKeys()
        assertEquals(10, translationProviders.distinct().size)
        for (provider in translationProviders) {
            keys = keys.updated(provider, "  token-$provider ", custom)
        }
        for (provider in translationProviders) {
            assertEquals("token-$provider", keys.key(provider))
            if (provider != "DeepL") assertTrue(isValidTranslationUrl(keys.url(provider)))
        }
        assertEquals(OpenRouterDefaultBaseUrl, keys.url("OpenRouter"))
        assertEquals("https://api.openai.com/v1/chat/completions", keys.url("OpenAI"))
        assertEquals(custom, keys.url("Custom"))
        keys = keys.updated("DeepL", null, "").updated("OpenAI", "changed", custom)
        assertEquals("", keys.key("DeepL"))
        assertEquals("changed", keys.key("OpenAI"))
        assertEquals("token-OpenRouter", keys.key("OpenRouter"))
        assertEquals("", keys.key("unknown"))
        assertFalse(keys.toString().contains("token"))
    }

    @Test
    fun customKeyAndUrlMustChangeTogether() {
        val keys = TranslationKeys().updated("Custom", "first", custom)
        for (url in listOf("", "http://example.org", "https://key@example.org/", "file:///test", "https://example.org/#foo")) {
            assertFalse(isValidTranslationUrl(url))
            assertTrue(runCatching { keys.updated("Custom", "second", url) }.isFailure)
        }
        for (bad in listOf("", "  ", "foo\nbar", "a b")) {
            assertTrue(runCatching { keys.updated("Custom", bad, custom) }.isFailure)
        }
        val removed = keys.updated("Custom", null, custom)
        assertEquals("", removed.key("Custom"))
        assertEquals("", removed.url("Custom"))
    }

    @Test
    fun legacyKeyIsNeverSharedOrSilentlyAssignedToAMismatchedProvider() {
        val previous = TranslationKeys().migrate(preferencesOf(
            AiProviderKey to "DeepL", DeeplApiKey to "deepl:fx", OpenRouterApiKey to "previous",
        ))
        assertTrue(previous.hasUnassigned)
        assertEquals("deepl:fx", previous.key("DeepL"))
        assertEquals("", previous.key("OpenRouter"))
        assertEquals("", previous.key("unassigned"))
        assertEquals("previous", previous.assignLegacy("Gemini").key("Gemini"))
        assertFalse(previous.assignLegacy(null).hasUnassigned)
        val mismatch = TranslationKeys().migrate(preferencesOf(
            AiProviderKey to "OpenAI", OpenRouterBaseUrlKey to custom, OpenRouterApiKey to "original",
        ))
        assertTrue(mismatch.hasUnassigned)
        assertEquals("", mismatch.key("OpenAI"))
        assertEquals("", mismatch.key("Custom"))
        val missingUrl = TranslationKeys().migrate(preferencesOf(
            AiProviderKey to "Custom", OpenRouterApiKey to "previous",
        ))
        assertTrue(missingUrl.hasUnassigned)
        assertEquals("", missingUrl.key("Custom"))
        assertTrue(runCatching { missingUrl.assignLegacy("Custom") }.isFailure)
        assertEquals("previous", missingUrl.assignLegacy("Custom", custom).key("Custom"))
        val customKeys = TranslationKeys().migrate(preferencesOf(
            AiProviderKey to "Custom", OpenRouterBaseUrlKey to custom, OpenRouterApiKey to "custom",
        ))
        assertEquals("custom", customKeys.key("Custom"))
        assertEquals(custom, customKeys.url("Custom"))
    }

    @Test
    fun migrationPersistsOnlyEncryptedKeysAndFailedReadsCannotOverwriteThem() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.noBackupFilesDir, "translation-keys")
        val cipher = AndroidCredentialCipher("test").apply {
            setTestKey(KeyGenerator.getInstance("AES").apply { init(256) }.generateKey())
        }
        context.dataStore.edit {
            it[AiProviderKey] = "OpenAI"
            it[OpenRouterBaseUrlKey] = "https://api.openai.com/v1/chat/completions"
            it[OpenRouterApiKey] = "test-openai-token"
            it[DeeplApiKey] = "test-deepl-token"
        }
        val store = TranslationKeyStore(cipher)
        assertTrue(store.load(context))
        assertEquals("test-openai-token", store.keys.key("OpenAI"))
        assertEquals("", store.keys.key("OpenRouter"))
        assertEquals("test-deepl-token", store.keys.key("DeepL"))
        assertFalse(context.dataStore.data.first().contains(DeeplApiKey))
        assertFalse(context.dataStore.data.first().contains(OpenRouterApiKey))
        assertFalse(file.readText().contains("test-openai-token"))
        assertTrue(store.edit(context) { it.updated("Custom", "secret", custom) })
        assertTrue(store.edit(context) { it.updated("DeepL", null, "") })
        val wrongKey = AndroidCredentialCipher("other").apply {
            setTestKey(KeyGenerator.getInstance("AES").apply { init(256) }.generateKey())
        }
        val unavailable = TranslationKeyStore(wrongKey)
        assertFalse(unavailable.load(context))
        assertTrue(unavailable.failed)
        assertFalse(unavailable.edit(context) { it.updated("OpenAI", "wrong", "") })
        val reloaded = TranslationKeyStore(cipher)
        assertTrue(reloaded.load(context))
        assertEquals("test-openai-token", reloaded.keys.key("OpenAI"))
        assertEquals("secret", reloaded.keys.key("Custom"))
        assertEquals(custom, reloaded.keys.url("Custom"))
        assertEquals("", reloaded.keys.key("DeepL"))
    }
}
