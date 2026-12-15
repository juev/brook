package org.evsyukov.brook.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.evsyukov.brook.data.account.Account
import org.evsyukov.brook.data.settings.AppSettings
import org.evsyukov.brook.data.settings.ReaderFont
import org.evsyukov.brook.data.settings.ReaderTheme
import org.evsyukov.brook.data.settings.Settings
import org.evsyukov.brook.push.AccountPush
import org.evsyukov.brook.push.Distributor
import org.evsyukov.brook.push.PushStatus
import org.evsyukov.brook.ui.home.HomeTags
import org.evsyukov.brook.ui.home.NewEntriesBanner
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun settingsOpenAutomaticSharing() {
        var opened = false
        compose.setContent {
            MaterialTheme {
                SettingsScreen(settings = Settings(), onBack = {}, onSyncInterval = {}, onPrefetchOnlyUnmetered = {}, onReadRetention = {}, onNotify = {}, onOpenSocial = { opened = true })
            }
        }
        compose.onNodeWithText("Automatic sharing").performScrollTo().performClick()
        assertThat(opened).isTrue()
    }

    @Test
    fun settingsAreKeptAndReadBack() = runBlocking<Unit> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val settings = AppSettings(ApplicationProvider.getApplicationContext(), scope, file = "settings-test")
            assertThat(withTimeout(5_000) { settings.current.first() }).isEqualTo(Settings())

            assertThat(settings.stored.first().newestFirst).isFalse()
            settings.setNewestFirst(true)
            settings.setSyncInterval(60)
            settings.setPrefetchOnlyUnmetered(false)
            settings.setReadRetentionDays(7)
            settings.setKeepFullArchive(true)
            settings.setNotifyNewEntries(true)
            settings.setMarkReadOnScroll(true)
            settings.setReaderTheme(ReaderTheme.SEPIA)
            settings.setReaderFont(ReaderFont.SERIF)
            settings.setReaderTextSize(21)
            settings.setReaderLineHeight(170)
            settings.setPush(true)

            val changed = withTimeout(5_000) { settings.current.first { it.push } }
            assertThat(changed).isEqualTo(
                Settings(
                    syncIntervalMinutes = 60, prefetchOnlyUnmetered = false, readRetentionDays = 7, keepFullArchive = true, notifyNewEntries = true, push = true,
                    newestFirst = true, markReadOnScroll = true, readerTheme = ReaderTheme.SEPIA, readerFont = ReaderFont.SERIF, readerTextSize = 21, readerLineHeight = 170,
                ),
            )
            assertThat(settings.stored.first()).isEqualTo(changed)
        } finally {
            // Join the store before opening the same file again.
            scope.coroutineContext[Job]?.cancelAndJoin()
        }
        val reopenedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val reopened = AppSettings(ApplicationProvider.getApplicationContext(), reopenedScope, file = "settings-test")
            assertThat(withTimeout(5_000) { reopened.stored.first() }.newestFirst).isTrue()
        } finally {
            reopenedScope.coroutineContext[Job]?.cancelAndJoin()
        }
    }

    @Test
    fun articleOrderDefaultsToOldestAndOffersBothDirections() {
        val choices = mutableListOf<Boolean>()
        compose.setContent {
            MaterialTheme {
                SettingsScreen(
                    settings = Settings(), onBack = {}, onSyncInterval = {}, onPrefetchOnlyUnmetered = {},
                    onReadRetention = {}, onNotify = {}, onNewestFirst = { choices += it },
                )
            }
        }
        compose.onNodeWithText("Oldest first").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Article order").performClick()
        compose.onNodeWithText("Newest first").performClick()
        compose.onNodeWithText("Article order").performClick()
        compose.onNodeWithTag(SettingsTags.option(false)).performClick()
        assertThat(choices).containsExactly(true, false).inOrder()
    }

    @Test
    fun screenChangesEachSetting() {
        val calls = mutableListOf<Any>()
        compose.setContent {
            MaterialTheme {
                SettingsScreen(
                    settings = Settings(),
                    onBack = {},
                    onSyncInterval = { calls += "interval" to it },
                    onPrefetchOnlyUnmetered = { calls += "unmetered" to it },
                    onReadRetention = { calls += "retention" to it },
                    onNotify = { calls += "notify" to it },
                    onKeepFullArchive = { calls += "archive" to it },
                )
            }
        }
        compose.onNodeWithText("Every 30 minutes").assertIsDisplayed()
        compose.onNodeWithTag(SettingsTags.INTERVAL).performClick()
        compose.onNodeWithTag(SettingsTags.option(60)).performClick()
        compose.onNodeWithTag(SettingsTags.UNMETERED).performClick()
        compose.onNodeWithTag(SettingsTags.RETENTION).performClick()
        compose.onNodeWithTag(SettingsTags.option(90)).performClick()
        compose.onNodeWithTag(SettingsTags.KEEP_FULL_ARCHIVE).performScrollTo().performClick()
        compose.onNodeWithTag(SettingsTags.NOTIFY).performClick()

        assertThat(calls).containsExactly("interval" to 60, "unmetered" to false, "retention" to 90, "archive" to true, "notify" to true).inOrder()
    }

    @Test
    fun screenChangesTheTypographyOfEntries() {
        val calls = mutableListOf<Any>()
        compose.setContent {
            MaterialTheme {
                SettingsScreen(
                    settings = Settings(),
                    onBack = {},
                    onSyncInterval = {},
                    onPrefetchOnlyUnmetered = {},
                    onReadRetention = {},
                    onNotify = {},
                    onMarkReadOnScroll = { calls += "scroll" to it },
                    onReaderTheme = { calls += "theme" to it },
                    onReaderFont = { calls += "font" to it },
                    onReaderTextSize = { calls += "size" to it },
                    onReaderLineHeight = { calls += "line" to it },
                )
            }
        }
        compose.onNodeWithTag(SettingsTags.MARK_ON_SCROLL).performScrollTo().performClick()
        compose.onNodeWithText("Sans serif (Roboto)").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(SettingsTags.THEME).performScrollTo().performClick()
        compose.onNodeWithTag(SettingsTags.option(ReaderTheme.BLACK.name)).performClick()
        compose.onNodeWithTag(SettingsTags.FONT).performScrollTo().performClick()
        compose.onNodeWithTag(SettingsTags.option(ReaderFont.SERIF.name)).performClick()
        compose.onNodeWithTag(SettingsTags.TEXT_SIZE).performScrollTo().performClick()
        compose.onNodeWithTag(SettingsTags.option(23)).performClick()
        compose.onNodeWithTag(SettingsTags.LINE_HEIGHT).performScrollTo().performClick()
        compose.onNodeWithTag(SettingsTags.option(140)).performClick()

        assertThat(calls).containsExactly("scroll" to true, "theme" to ReaderTheme.BLACK, "font" to ReaderFont.SERIF, "size" to 23, "line" to 140).inOrder()
    }

    @Test
    fun aboutShowsTheVersionAndOpensThePageOfTheAuthor() {
        val opened = mutableListOf<String>()
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                MaterialTheme {
                    SettingsScreen(settings = Settings(), onBack = {}, onSyncInterval = {}, onPrefetchOnlyUnmetered = {}, onReadRetention = {}, onNotify = {}, version = "1.2.3")
                }
            }
        }
        compose.onNodeWithText("Version 1.2.3").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Denis Evsyukov · denis.evsyukov.org").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(SettingsTags.AUTHOR).performClick()

        assertThat(opened).containsExactly("https://denis.evsyukov.org")
    }

    @Test
    fun aboutOpensThePrivacyPolicy() {
        val opened = mutableListOf<String>()
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                MaterialTheme {
                    SettingsScreen(settings = Settings(), onBack = {}, onSyncInterval = {}, onPrefetchOnlyUnmetered = {}, onReadRetention = {}, onNotify = {}, version = "1.2.3")
                }
            }
        }
        compose.onNodeWithText("Privacy policy").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(SettingsTags.PRIVACY).performClick()

        assertThat(opened).containsExactly("https://github.com/juev/brook/blob/main/docs/privacy.md")
    }

    @Test
    fun pushSwitchTellsWhatIsMissing() {
        var settings by mutableStateOf(Settings())
        var push by mutableStateOf(PushStatus())
        val calls = mutableListOf<Any>()
        compose.setContent {
            MaterialTheme {
                SettingsScreen(
                    settings = settings,
                    onBack = {},
                    onSyncInterval = {},
                    onPrefetchOnlyUnmetered = {},
                    onReadRetention = {},
                    onNotify = {},
                    push = push,
                    accounts = listOf(ALICE, BOB),
                    onPush = { calls += "push" to it },
                    onDistributor = { calls += "distributor" to it },
                )
            }
        }
        compose.onNodeWithTag(SettingsTags.PUSH).performScrollTo().performClick()
        assertThat(calls).containsExactly("push" to true)

        settings = Settings(push = true)
        compose.onNodeWithText("No UnifiedPush distributor is installed. Install one, such as ntfy").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(SettingsTags.DISTRIBUTOR).assertDoesNotExist()

        push = PushStatus(distributors = listOf(NTFY, NEXTPUSH))
        compose.onNodeWithText("Choose a distributor").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(SettingsTags.DISTRIBUTOR).performScrollTo().performClick()
        compose.onNodeWithTag(SettingsTags.option(NEXTPUSH.packageName)).performClick()
        assertThat(calls.last()).isEqualTo("distributor" to NEXTPUSH.packageName)

        push = PushStatus(
            distributors = listOf(NTFY, NEXTPUSH),
            distributor = NEXTPUSH.packageName,
            accounts = mapOf(ALICE.id to AccountPush.ON, BOB.id to AccountPush.TOO_MANY),
        )
        compose.onNodeWithText("NextPush").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(SettingsTags.account(ALICE.id)).performScrollTo()
        compose.onNodeWithText("Push is on").assertIsDisplayed()
        compose.onNodeWithTag(SettingsTags.account(BOB.id)).performScrollTo()
        compose.onNodeWithText("The server already has 10 browsers and apps of this user; background sync stays").assertIsDisplayed()
    }

    @Test
    fun bannerShowsOnlyWithNewEntries() {
        var count by mutableStateOf(0)
        var clicks = 0
        compose.setContent {
            MaterialTheme { NewEntriesBanner(count, onClick = { clicks++ }) }
        }
        compose.onNodeWithTag(HomeTags.NEW_BANNER).assertDoesNotExist()

        count = 3
        compose.onNodeWithText("3 new").assertIsDisplayed().performClick()

        assertThat(clicks).isEqualTo(1)
    }

    private companion object {
        val ALICE = Account("a1", "https://a.example/api/greader.php", "alice")
        val BOB = Account("b2", "https://b.example", "bob")
        val NTFY = Distributor("io.heckel.ntfy", "ntfy")
        val NEXTPUSH = Distributor("org.unifiedpush.distributor.nextpush", "NextPush")
    }
}
