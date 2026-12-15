package org.evsyukov.brook.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.asImageBitmap
import org.evsyukov.brook.data.images.Thumbnails
import org.evsyukov.brook.ui.list.ListImages
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import org.evsyukov.brook.AppContainer
import org.evsyukov.brook.data.Scope
import org.evsyukov.brook.data.account.Account
import org.evsyukov.brook.data.account.AccountSession
import org.evsyukov.brook.data.account.AccountGoneException
import org.evsyukov.brook.data.translation.TranslationCache
import org.evsyukov.brook.data.translation.TranslationPreferences
import org.evsyukov.brook.data.translation.TranslationProvider
import org.evsyukov.brook.ui.settings.TranslationSettingsDialog
import org.evsyukov.brook.ui.home.HomeScreen
import org.evsyukov.brook.ui.home.HomeViewModel
import org.evsyukov.brook.ui.home.Neighbours
import org.evsyukov.brook.ui.login.LoginScreen
import org.evsyukov.brook.ui.login.LoginViewModel
import org.evsyukov.brook.ui.manage.ManageScreen
import org.evsyukov.brook.ui.manage.ManageViewModel
import org.evsyukov.brook.ui.manage.SharedFeedOffer
import org.evsyukov.brook.ui.reader.ReaderScreen
import org.evsyukov.brook.ui.reader.ReaderStyle
import org.evsyukov.brook.ui.reader.ReaderViewModel
import org.evsyukov.brook.ui.reader.rememberReaderPage
import org.evsyukov.brook.ui.settings.SettingsScreen
import org.evsyukov.brook.ui.settings.SocialSettingsRoute

@Serializable
data object HomeKey : NavKey

@Serializable
data object AddAccountKey : NavKey

@Serializable
data object SettingsKey : NavKey

@Serializable
data object SocialSettingsKey : NavKey

@Serializable
data object ManageKey : NavKey

/** Sign-in while there are no accounts; the shell of the active account otherwise. */
@Composable
fun BrookApp(container: AppContainer, sharedAddress: String?, consumeSharedAddress: (String) -> Boolean) {
    val accounts by container.accounts.accounts.collectAsStateWithLifecycle(initialValue = null)
    val active by container.accounts.active.collectAsStateWithLifecycle(initialValue = null)
    val list = accounts ?: return
    val current = active
    if (list.isEmpty() || current == null) {
        LoginRoute(container, key = "login-first", onBack = null, onDone = {})
        return
    }

    val session by produceState<AccountSession?>(null, current.id) { value = container.accounts.session(current.id) }
    val accountSession = session?.takeIf { it.account.id == current.id }
    val home = accountSession?.let {
        viewModel(key = "home-${current.id}") {
            HomeViewModel(
                it,
                onFullTextChanged = { container.requestPrefetch(current.id) },
                newestFirst = container.settings.current.map { it.newestFirst },
                syncEnded = container.syncEnded.filter { it == current.id }.map { },
            )
        }
    }
    val backStack = rememberNavBackStack(HomeKey)
    var homeVisit by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(sharedAddress) {
        if (sharedAddress != null && backStack.lastOrNull() != ManageKey) backStack.add(ManageKey)
    }
    val back: () -> Unit = {
        if (backStack.lastOrNull() == ManageKey && sharedAddress != null) consumeSharedAddress(sharedAddress)
        backStack.removeLastOrNull()
    }
    NavDisplay(
        backStack = backStack,
        onBack = back,
        entryProvider = entryProvider {
            entry<HomeKey> {
                if (accountSession != null && home != null) key(homeVisit) {
                    HomeRoute(
                        container,
                        list,
                        current,
                        accountSession,
                        home,
                        onAddAccount = { backStack.add(AddAccountKey) },
                        onOpenSettings = { backStack.add(SettingsKey) },
                        onOpenManage = { backStack.add(ManageKey) },
                    )
                }
            }
            entry<ManageKey> {
                if (accountSession != null && home != null) {
                    ManageRoute(
                        container, current, accountSession, sharedAddress, consumeSharedAddress, onBack = back,
                        onOpenFeed = { feedId ->
                            if (backStack.lastOrNull() == ManageKey) {
                                home.setQuery(null)
                                home.select(Scope.Feed(feedId))
                                // Do not restore the old reader pane next to this feed on a wide window.
                                homeVisit++
                                back()
                            }
                        },
                    )
                }
            }
            entry<SettingsKey> { SettingsRoute(container, active?.id, onBack = { backStack.removeLastOrNull() }, onOpenSocial = { backStack.add(SocialSettingsKey) }) }
            entry<SocialSettingsKey> { SocialSettingsRoute(container.social, onBack = { backStack.removeLastOrNull() }) }
            entry<AddAccountKey> {
                LoginRoute(
                    container,
                    key = "login-add",
                    onBack = { backStack.removeLastOrNull() },
                    onDone = { backStack.removeLastOrNull() },
                )
            }
        },
    )
}

@Composable
private fun LoginRoute(container: AppContainer, key: String, onBack: (() -> Unit)?, onDone: () -> Unit) {
    // Entries of NavDisplay share the store of the activity, so each sign-in has a key of its own.
    val vm = viewModel(key = key) {
        LoginViewModel(
            signIn = container.accounts::add,
            onSignedIn = { _: Account -> onDone() },
        )
    }
    val state by vm.state.collectAsStateWithLifecycle()
    LoginScreen(
        state = state,
        onServerChange = vm::setServer,
        onUserChange = vm::setUser,
        onPasswordChange = vm::setPassword,
        onSubmit = vm::submit,
        onBack = onBack,
    )
}

@Composable
private fun HomeRoute(
    container: AppContainer,
    accounts: List<Account>,
    active: Account,
    current: AccountSession,
    vm: HomeViewModel,
    onAddAccount: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenManage: () -> Unit,
) {
    // Everything below belongs to one account: switching starts it afresh, with its own view models.
    key(active.id) {
        val reader = viewModel(key = "reader-${active.id}") {
            ReaderViewModel(current, container.libreTranslateApi, container.translationCipher) { container.bergamot[it] }
        }
        val tree by vm.navTree.collectAsStateWithLifecycle()
        val selection by vm.selection.collectAsStateWithLifecycle()
        val query by vm.query.collectAsStateWithLifecycle()
        val items = vm.list(selection).collectAsLazyPagingItems()
        val searchResults = vm.searchResults.collectAsLazyPagingItems()
        // One page for every entry: a WebView built when an entry opens drops the frames of the
        // slide that brings the reader in, so it is built while the list sits still.
        val page = rememberReaderPage(reader.images)
        val listDrawn = items.itemCount > 0
        LaunchedEffect(page, listDrawn) {
            if (listDrawn) {
                withFrameNanos { }
                page.warm()
            }
        }
        val feedFullText by vm.feedFullText.collectAsStateWithLifecycle()
        val bulkAvailability by vm.bulkAvailability.collectAsStateWithLifecycle()
        val syncing by container.syncing.collectAsStateWithLifecycle()
        val settings by container.settings.current.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val images = remember(current) {
            val thumbnails = Thumbnails(current.images)
            ListImages { url, sizePx -> thumbnails.load(url, sizePx)?.asImageBitmap() }
        }

        // Only while the app is on screen; in the background the periodic work syncs (R4).
        LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { container.watch(active.id) } }
        // Back from the background the unread list shows what is unread now, not what was read before.
        LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.forgetReadOnTheWay() }

        HomeScreen(
            accounts = accounts,
            active = active,
            tree = tree,
            selection = selection,
            query = query,
            onQueryChange = vm::setQuery,
            syncing = active.id in syncing,
            items = items,
            searchResults = searchResults,
            onSelectScope = vm::select,
            onSelectFilter = vm::select,
            bulkAvailability = bulkAvailability,
            onSelectAccount = { scope.launch { container.accounts.setActive(it.id) } },
            onAddAccount = onAddAccount,
            onRemoveAccount = { scope.launch { container.removeAccount(it.id) } },
            onToggleRead = vm::toggleRead,
            onToggleStar = vm::toggleStar,
            onMarkAllRead = { vm.markAllRead(it) },
            onMarkBeside = vm::markBeside,
            onScrolledPast = if (settings.markReadOnScroll) vm::markRead else null,
            onRefresh = {
                vm.forgetReadOnTheWay()
                container.requestSync(active.id)
            },
            feedFullText = feedFullText,
            onFeedFullText = vm::setFeedFullText,
            onOpenSettings = onOpenSettings,
            onOpenManage = onOpenManage,
            images = images,
            detail = { id, onBack, onOpen ->
                LaunchedEffect(id) {
                    vm.opened(id)
                    reader.show(id)
                }
                // Back on the phone the pane goes, and with it the entry: a refresh need not keep it.
                DisposableEffect(id) { onDispose { vm.closed(id) } }
                val neighbours by remember(id) { vm.neighbours(id) }.collectAsStateWithLifecycle(Neighbours())
                ReaderScreen(
                    vm = reader,
                    page = page,
                    onBack = onBack,
                    style = ReaderStyle(settings.readerFont, settings.readerTextSize, settings.readerLineHeight, settings.readerTheme),
                    onNext = neighbours.next?.let { next -> { onOpen(next) } },
                    onPrevious = neighbours.previous?.let { previous -> { onOpen(previous) } },
                )
            },
        )
    }
}

@Composable
private fun ManageRoute(
    container: AppContainer,
    active: Account,
    current: AccountSession,
    sharedAddress: String?,
    consumeSharedAddress: (String) -> Boolean,
    onBack: () -> Unit,
    onOpenFeed: (String) -> Unit,
) {
    key(active.id) {
        val vm = viewModel(key = "manage-${active.id}") { ManageViewModel(current, sync = { container.sync(active.id) }) }
        val tree by vm.navTree.collectAsStateWithLifecycle()
        val state by vm.state.collectAsStateWithLifecycle()
        val resolver = LocalContext.current.contentResolver
        // Files come and go through the system picker (SAF); the stream is read off the main thread.
        val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                vm.importOpml {
                    withContext(Dispatchers.IO) {
                        resolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: throw IOException("Cannot open $uri")
                    }
                }
            }
        }
        val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(OPML_TYPE)) { uri ->
            if (uri != null) {
                vm.exportOpml { opml ->
                    withContext(Dispatchers.IO) {
                        resolver.openOutputStream(uri, "wt")?.use { it.write(opml.encodeToByteArray()) } ?: throw IOException("Cannot open $uri")
                    }
                }
            }
        }
        ManageScreen(
            tree = tree,
            state = state,
            onBack = onBack,
            onOpenFeed = onOpenFeed,
            onSubscribe = vm::subscribe,
            onRenameFeed = vm::renameFeed,
            onMoveFeed = vm::moveFeed,
            onUnsubscribe = vm::unsubscribe,
            onRenameCategory = vm::renameCategory,
            onDeleteCategory = vm::deleteCategory,
            onRenameLabel = vm::renameLabel,
            onDeleteLabel = vm::deleteLabel,
            // Files of OPML come under many types, text/xml and text/x-opml among them.
            onImport = { open.launch(arrayOf("text/xml", "application/xml", "text/x-opml", "application/octet-stream", "*/*")) },
            onExport = { create.launch("brook-subscriptions.opml") },
            onMessageShown = vm::messageShown,
            sharedFeed = sharedAddress?.let { address ->
                SharedFeedOffer(address, "${active.user} · ${active.host}") { confirmed ->
                    if (consumeSharedAddress(address) && confirmed != null) vm.subscribe(confirmed)
                }
            },
        )
    }
}

private const val OPML_TYPE = "text/x-opml"

@Composable
private fun SettingsRoute(container: AppContainer, accountId: String?, onBack: () -> Unit, onOpenSocial: () -> Unit) {
    val settings by container.settings.current.collectAsStateWithLifecycle()
    val accounts by container.accounts.accounts.collectAsStateWithLifecycle(initialValue = emptyList())
    val push by container.push.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    var editTranslation by remember(accountId) { mutableStateOf(false) }
    if (editTranslation && accountId != null) {
        val translation by produceState<Pair<TranslationCache, TranslationPreferences>?>(null, accountId) {
            try {
                val cache = TranslationCache(container.accounts.session(accountId).db)
                value = cache to cache.preferences()
            } catch (_: AccountGoneException) {
                editTranslation = false
            }
        }
        translation?.let { (cache, prefs) ->
            TranslationSettingsDialog(
                prefs = prefs,
                onSave = { provider, language, consent, server, key, keepKey ->
                    withContext(Dispatchers.IO) {
                        val sealed = key?.takeIf { provider == TranslationProvider.LIBRE_TRANSLATE }
                            ?.let(container.translationCipher::encrypt)
                        cache.configure(language, consent, provider, server, sealed, keepKey)
                    }
                },
                onClear = { cache.clear() },
                onDismiss = { editTranslation = false },
            )
        }
    }
    // A distributor may have been installed or removed since the start.
    LaunchedEffect(Unit) {
        try {
            container.push.reconcile()
        } catch (e: IOException) {
            // The stores could not be read; the next start tries again.
        }
    }
    // Notifications need the permission of Android 13; the switch turns on only once it is granted.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scope.launch { container.settings.setNotifyNewEntries(true) }
    }
    SettingsScreen(
        settings = settings,
        onBack = onBack,
        onSyncInterval = { scope.launch { container.settings.setSyncInterval(it) } },
        onPrefetchOnlyUnmetered = { value ->
            scope.launch {
                container.settings.setPrefetchOnlyUnmetered(value)
                accounts.forEach { container.requestPrefetch(it.id) }
            }
        },
        onReadRetention = { scope.launch { container.settings.setReadRetentionDays(it) } },
        onKeepFullArchive = { scope.launch { container.setKeepFullArchive(it) } },
        onNotify = { on ->
            if (on) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                scope.launch { container.settings.setNotifyNewEntries(false) }
            }
        },
        push = push,
        accounts = accounts,
        onPush = { scope.launch { container.settings.setPush(it) } },
        // Enqueue choices in tap order, even if the settings screen closes during the write.
        onNewestFirst = {
            container.scope.launch(start = CoroutineStart.UNDISPATCHED) { container.settings.setNewestFirst(it) }
        },
        onMarkReadOnScroll = { scope.launch { container.settings.setMarkReadOnScroll(it) } },
        onReaderTheme = { scope.launch { container.settings.setReaderTheme(it) } },
        onReaderFont = { scope.launch { container.settings.setReaderFont(it) } },
        onReaderTextSize = { scope.launch { container.settings.setReaderTextSize(it) } },
        onReaderLineHeight = { scope.launch { container.settings.setReaderLineHeight(it) } },
        onDistributor = { scope.launch { container.push.choose(it) } },
        version = version,
        onOpenSocial = onOpenSocial,
        onOpenTranslation = if (accountId == null) null else { { editTranslation = true } },
    )
}
