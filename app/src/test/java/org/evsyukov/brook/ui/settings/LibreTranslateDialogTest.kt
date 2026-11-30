package org.evsyukov.brook.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.evsyukov.brook.data.translation.TranslationPreferences
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibreTranslateDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test fun requiresHttpsAndSavesExplicitChoiceWithOptionalKey() {
        var saved: List<Any?>? = null
        compose.setContent {
            MaterialTheme {
                LibreTranslateDialog(
                    prefs = TranslationPreferences(language = "ru"),
                    onSave = { server, language, key, keepKey ->
                        saved = listOf(server.toString(), language, key, keepKey)
                    },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithTag("libre-save").assertIsNotEnabled()
        compose.onNodeWithTag("libre-url").performTextInput("https://example.test/libre/")
        compose.onNodeWithTag("libre-save").performClick()
        compose.runOnIdle {
            assertThat(saved).isEqualTo(listOf("https://example.test/libre", "ru", null, false))
        }
    }
}
