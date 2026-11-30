package org.evsyukov.brook.ui.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.evsyukov.brook.R
import org.evsyukov.brook.data.db.EntryEntity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderActionsTest {
    @get:Rule
    val compose = createComposeRule()

    private val entry = EntryEntity(
        id = 1, feedId = "feed/1", title = "Entry", author = "", url = "https://example.org/e/1", sortTime = 1,
        content = "<p>Text</p>", enclosuresJson = "", isRead = true, isStarred = true, readAt = 1,
    )

    private val calls = mutableListOf<String>()

    private fun bars(state: ReaderState, onNext: (() -> Unit)? = { calls += "next" }) {
        compose.setContent {
            MaterialTheme {
                Column {
                    ReaderTopBar(
                        state = state,
                        onBack = { calls += "back" },
                        onLabels = { calls += "labels" },
                        onOpenOriginal = { calls += "open" },
                        onTranslate = { calls += "translate" },
                    )
                    ReaderBottomBar(
                        state = state,
                        onToggleRead = { calls += "read" },
                        onToggleStar = { calls += "star" },
                        onNext = onNext,
                        onToggleFullText = { calls += "full" },
                        onShare = { calls += "share" },
                    )
                }
            }
        }
    }

    @Test
    fun translationInProgressUsesTheSameActionToCancel() {
        bars(ReaderState(entry = entry, loadingTranslation = true))
        compose.onNodeWithTag(ReaderTags.MORE).performClick()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        compose.onNodeWithTag(ReaderTags.TRANSLATE)
            .assertTextEquals(context.getString(R.string.cancel_translation))
            .performClick()
        assertThat(calls).containsExactly("translate")
    }

    @Test
    fun translationIsTheOnlyTranslationActionInTheOverflowMenu() {
        bars(ReaderState(entry = entry))
        compose.onNodeWithTag(ReaderTags.MORE).performClick()
        compose.onNodeWithTag(ReaderTags.LABELS).assertExists()
        compose.onNodeWithTag(ReaderTags.OPEN).assertExists()
        compose.onNodeWithTag("reader-translation-options").assertDoesNotExist()
        compose.onNodeWithTag(ReaderTags.TRANSLATE).performClick()
        assertThat(calls).containsExactly("translate")
    }

    @Test
    fun barsShowTheStateAndCallTheActions() {
        bars(ReaderState(entry = entry, showFullText = false))
        compose.onNodeWithTag(ReaderTags.READ).assertIsOff()
        compose.onNodeWithTag(ReaderTags.STAR).assertIsOn()
        compose.onNodeWithTag(ReaderTags.FULL_TEXT).assertIsOff()

        for (tag in listOf(ReaderTags.READ, ReaderTags.STAR, ReaderTags.NEXT, ReaderTags.FULL_TEXT, ReaderTags.SHARE)) {
            compose.onNodeWithTag(tag).performClick()
        }
        for (tag in listOf(ReaderTags.LABELS, ReaderTags.OPEN)) {
            compose.onNodeWithTag(ReaderTags.MORE).performClick()
            compose.onNodeWithTag(tag).performClick()
        }

        assertThat(calls).containsExactly("read", "star", "next", "full", "share", "labels", "open").inOrder()
    }

    @Test
    fun anUnreadEntryShowsAsSuch() {
        bars(ReaderState(entry = entry.copy(isRead = false)))
        compose.onNodeWithTag(ReaderTags.READ).assertIsOn()
    }

    @Test
    fun atTheEndOfTheListThereIsNoNextEntry() {
        bars(ReaderState(entry = entry), onNext = null)
        compose.onNodeWithTag(ReaderTags.NEXT).assertIsNotEnabled()
    }

    @Test
    fun anEntryWithoutAddressCannotBeOpenedOrShared() {
        bars(ReaderState(entry = entry.copy(url = "")))
        compose.onNodeWithTag(ReaderTags.SHARE).assertIsNotEnabled()
        compose.onNodeWithTag(ReaderTags.MORE).performClick()

        compose.onNodeWithTag(ReaderTags.LABELS).assertExists()
        compose.onNodeWithTag(ReaderTags.OPEN).assertDoesNotExist()
    }

    @Test
    fun labelsDialogTogglesAndAdds() {
        val changes = mutableListOf<Pair<String, Boolean>>()
        compose.setContent {
            MaterialTheme {
                LabelsDialog(
                    allLabels = listOf("later", "work"),
                    selected = setOf("later"),
                    onToggle = { label, on -> changes += label to on },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithTag(ReaderTags.label("later")).assertIsOn()
        compose.onNodeWithTag(ReaderTags.label("later")).performClick()
        compose.onNodeWithTag(ReaderTags.label("work")).performClick()
        compose.onNodeWithTag(ReaderTags.NEW_LABEL).performTextInput("  fresh ")
        compose.onNodeWithTag(ReaderTags.ADD_LABEL).performClick()

        assertThat(changes).containsExactly("later" to false, "work" to true, "fresh" to true).inOrder()
    }
}
