package org.evsyukov.brook.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.evsyukov.brook.data.translation.LibreTranslateConnection
import org.evsyukov.brook.data.translation.TranslationPreferences
import org.evsyukov.brook.data.translation.TranslationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TranslationSettingsDialogTest {
    @get:Rule val compose = createComposeRule()
    private var saved: Selection? = null
    private var cleared = false

    @Test
    fun savesFreshgoConsentAndClearsCacheFromSettings() {
        open(TranslationPreferences(language = "ru"))
        compose.onNodeWithTag("translation-provider-freshgo").assertIsSelected()
        compose.onNodeWithTag("translation-clear").performScrollTo().performClick()
        compose.runOnIdle {
            assertThat(cleared).isTrue()
            assertThat(saved).isNull()
        }
        compose.onNodeWithTag("translation-consent").performScrollTo().performClick()
        compose.onNodeWithTag("translation-save").performClick()
        compose.runOnIdle {
            assertThat(saved).isEqualTo(Selection(TranslationProvider.FRESHGO, "ru", consent = true))
        }
    }

    @Test
    fun requiresHttpsAndSavesLibreTranslateWithoutAnApiKey() {
        open(TranslationPreferences(language = "ru"))
        compose.onNodeWithTag("translation-provider-libre").performClick().assertIsSelected()
        compose.onNodeWithTag("translation-save").assertIsNotEnabled()
        compose.onNodeWithTag("libre-url").performScrollTo().performTextInput("http://example.test/libre/")
        compose.onNodeWithTag("translation-save").assertIsNotEnabled()
        compose.onNodeWithTag("libre-url").performTextReplacement("https://example.test/libre/")
        compose.onNodeWithTag("translation-save").performClick()
        compose.runOnIdle {
            assertThat(saved).isEqualTo(Selection(
                TranslationProvider.LIBRE_TRANSLATE, "ru", server = "https://example.test/libre".toHttpUrl(),
            ))
        }
    }

    @Test
    fun keepsSavedLibreTranslateKeyOnlyForTheSameServer() {
        val configuredServer = "https://existing.test/".toHttpUrl()
        open(TranslationPreferences(
            language = "ru",
            libre = LibreTranslateConnection(configuredServer, "sealed-key"),
            provider = TranslationProvider.LIBRE_TRANSLATE,
        ))
        compose.onNodeWithTag("translation-save").performClick()
        compose.runOnIdle {
            assertThat(saved).isEqualTo(Selection(
                TranslationProvider.LIBRE_TRANSLATE, "ru", server = configuredServer, keepKey = true,
            ))
        }
        compose.onNodeWithTag("libre-url").performScrollTo().performTextReplacement("https://other.test/")
        compose.onNodeWithTag("translation-save").performClick()
        compose.runOnIdle {
            assertThat(saved).isEqualTo(Selection(
                TranslationProvider.LIBRE_TRANSLATE, "ru", server = "https://other.test/".toHttpUrl(),
            ))
        }
    }

    @Test
    fun onDeviceUsesItsOwnDefaultInsteadOfTheServerLanguage() {
        open(TranslationPreferences(language = "pt-BR", consent = true))
        compose.onNodeWithTag("translation-provider-libre").performClick()
        compose.onNodeWithTag("libre-url").performScrollTo().performTextInput("http://")
        compose.onNodeWithTag("translation-provider-device").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithTag("libre-url").assertDoesNotExist()
        compose.onNodeWithTag("translation-language").assertDoesNotExist()
        compose.onNodeWithTag("translation-save").performClick()
        compose.runOnIdle {
            assertThat(saved).isEqualTo(Selection(TranslationProvider.ON_DEVICE, "ru", consent = true))
        }
    }

    @Test
    fun reopensTheLocalTargetAndLetsTheReaderChooseADifferentOne() {
        open(TranslationPreferences(language = "fr", provider = TranslationProvider.ON_DEVICE, offlineLanguage = "uk"))
        compose.onNodeWithTag("translation-save").performClick()
        compose.runOnIdle { assertThat(saved?.language).isEqualTo("uk") }
        compose.onNodeWithTag("translation-offline-language").performScrollTo().performClick()
        compose.onNodeWithTag("translation-offline-de").performClick()
        compose.onNodeWithTag("translation-save").performClick()
        compose.runOnIdle { assertThat(saved).isEqualTo(Selection(TranslationProvider.ON_DEVICE, "de")) }
    }

    private fun open(prefs: TranslationPreferences) {
        compose.setContent {
            MaterialTheme {
                TranslationSettingsDialog(
                    prefs = prefs,
                    onSave = { provider, language, consent, server, key, keepKey ->
                        saved = Selection(provider, language, consent, server, key, keepKey)
                    },
                    onClear = { cleared = true },
                    onDismiss = {},
                )
            }
        }
    }

    private data class Selection(
        val provider: TranslationProvider,
        val language: String,
        val consent: Boolean = false,
        val server: HttpUrl? = null,
        val key: String? = null,
        val keepKey: Boolean = false,
    )
}
