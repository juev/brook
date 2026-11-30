package org.evsyukov.brook.ui.reader

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.evsyukov.brook.R
import org.evsyukov.brook.data.db.EntryEntity
import org.evsyukov.brook.data.remote.TranslationReply
import org.evsyukov.brook.data.translation.BergamotArticleReader
import org.evsyukov.brook.data.translation.BergamotEngine
import org.evsyukov.brook.data.translation.BergamotSegment
import org.evsyukov.brook.data.translation.TranslationPreferences
import org.evsyukov.brook.data.translation.TranslationProvider
import org.evsyukov.brook.ui.settings.TranslationSettingsDialog
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Runs in canonical CI at both the compact and genuinely wide emulator viewport. */
@RunWith(AndroidJUnit4::class)
class ReaderTranslationDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun detectsFrenchFromPackagedProfilesAndRoutesBothStages() = runBlocking<Unit> {
        val prose = "Le train arrive à la gare tôt le matin. Les voyageurs attendent sur le quai avant de monter dans les voitures."
        val entry = EntryEntity(1, "feed/1", "Le voyage", "", "https://example.org", 1,
            "<p>$prose</p>", "", true, false, 1)
        val requested = mutableListOf<String>()
        val reader = BergamotArticleReader { pair ->
            requested += pair
            BergamotEngine { segments ->
                if (pair == "fren") listOf("The journey", "The train arrives at the station.")
                else {
                    assertThat(segments).containsExactly(
                        BergamotSegment("The journey", false), BergamotSegment("The train arrives at the station.", false),
                    ).inOrder()
                    listOf("Поездка", "Поезд прибывает на станцию.")
                }
            }
        }
        val reply = reader.translate(entry, fullText = false, language = "ru")
        assertThat(requested).containsExactly("fren", "enru").inOrder()
        assertThat(reply.content).isEqualTo("<p>Поезд прибывает на станцию.</p>")
    }

    @Test fun offlineLanguagePickerIsReachableAtThisViewport() {
        var saved: Pair<TranslationProvider, String>? = null
        compose.setContent {
            MaterialTheme {
                TranslationSettingsDialog(
                    prefs = TranslationPreferences(language = "ru"),
                    onSave = { provider, language, _, _, _, _ -> saved = provider to language },
                    onClear = {},
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithTag("translation-provider-device").performScrollTo().performClick()
        compose.onNodeWithTag("translation-offline-language").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithTag("translation-offline-de").assertIsDisplayed().performClick()
        compose.onNodeWithTag("translation-save").performClick()
        compose.runOnIdle { assertThat(saved).isEqualTo(TranslationProvider.ON_DEVICE to "de") }
    }

    @Test fun oneTranslationActionCanStartCancelAndRestoreAtThisViewport() {
        var actions = 0
        val entry = EntryEntity(1,"feed/1","Fixture article","","https://example.org",1,"<p>Fixture</p>","",true,false,1)
        var state by mutableStateOf(ReaderState(entry = entry))
        compose.setContent {
            MaterialTheme {
                Column {
                    ReaderTopBar(
                        state = state,
                        onBack = if (compose.activity.resources.configuration.screenWidthDp < 1000) ({}) else null,
                        onLabels = {},
                        onOpenOriginal = {},
                        onTranslate = {
                            state = state.copy(
                                loadingTranslation = !state.loadingTranslation && state.translation == null,
                                translation = null,
                            )
                            actions++
                        },
                    )
                }
            }
        }
        val translate = compose.onNodeWithTag(ReaderTags.TRANSLATE)
        compose.onNodeWithTag(ReaderTags.MORE).performClick()
        compose.onNodeWithTag(ReaderTags.LABELS).assertIsDisplayed()
        compose.onNodeWithTag(ReaderTags.OPEN).assertIsDisplayed()
        compose.onNodeWithTag("reader-translation-options").assertDoesNotExist()
        translate.assertTextEquals(compose.activity.getString(R.string.translate_article)).assertIsDisplayed().performClick()
        compose.onNodeWithTag(ReaderTags.MORE).performClick()
        translate.assertTextEquals(compose.activity.getString(R.string.cancel_translation)).assertIsDisplayed().performClick()
        compose.onNodeWithTag(ReaderTags.MORE).performClick()
        translate.assertTextEquals(compose.activity.getString(R.string.translate_article)).performClick()
        compose.runOnIdle {
            state = state.copy(
                loadingTranslation = false,
                translation = TranslationReply("1", "ru", title = "Перевод", content = "Текст"),
            )
        }
        compose.onNodeWithTag(ReaderTags.MORE).performClick()
        translate.assertTextEquals(compose.activity.getString(R.string.show_untranslated)).assertIsDisplayed()
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val wide=compose.activity.resources.configuration.screenWidthDp >= 1000
        val name=if(wide) "reader-translation-wide" else "reader-translation-compact"
        val directory=File(compose.activity.getExternalFilesDir(null),"screenshots").apply{mkdirs()}
        val image=instrumentation.uiAutomation.takeScreenshot()
        try { File(directory,"$name.png").outputStream().use { assertThat(image.compress(Bitmap.CompressFormat.PNG,100,it)).isTrue() } } finally { image.recycle() }
        translate.performClick()
        compose.runOnIdle {
            assertThat(actions).isEqualTo(4)
            assertThat(state.translation).isNull()
        }
    }
}
