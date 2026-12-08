package work.chromoly.kakeibo.ai.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import work.chromoly.kakeibo.ai.core.Draft
import work.chromoly.kakeibo.ai.core.OutboxItem
import work.chromoly.kakeibo.ai.data.AppAction
import work.chromoly.kakeibo.ai.data.NetStatus
import work.chromoly.kakeibo.ai.data.Repository
import work.chromoly.kakeibo.ai.media.ImagePreparer
import work.chromoly.kakeibo.ai.ui.components.KakeiboIconButton
import work.chromoly.kakeibo.ai.ui.screens.CaptureScreen
import work.chromoly.kakeibo.ai.ui.screens.ConfirmCaptureScreen
import work.chromoly.kakeibo.ai.ui.screens.DraftEditScreen
import work.chromoly.kakeibo.ai.ui.screens.DraftsScreen
import work.chromoly.kakeibo.ai.ui.screens.ErrorsScreen
import work.chromoly.kakeibo.ai.ui.screens.OutboxScreen
import work.chromoly.kakeibo.ai.ui.screens.SettingsScreen
import work.chromoly.kakeibo.ai.ui.screens.StartScreen
import work.chromoly.kakeibo.ai.widget.CaptureWidgetProvider
import work.chromoly.kakeibo.ai.ui.theme.KakeiboColors

enum class Tab(val label: String, val icon: ImageVector) {
    Start("起票", Icons.Filled.AddAPhoto),
    Drafts("下書き", Icons.Outlined.Receipt),
    Outbox("未送信", Icons.Filled.CloudUpload),
    Errors("エラー", Icons.Filled.ErrorOutline),
}

sealed interface Route {
    data object Tabs : Route
    data object Capture : Route

    /** [fromCamera] = 撮影から来たのか、アルバムから選んだのか (撮り直す導線が変わる)。 */
    data class Confirm(val fromCamera: Boolean) : Route

    data class Edit(val draftId: Long) : Route
    data object Settings : Route
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KakeiboRoot(repository: Repository) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(Unit) { repository.ensureInitialized() }

    val settings by repository.settings.settings.collectAsState()
    val items by repository.outbox.items.collectAsState()
    val errors by repository.outbox.errors.collectAsState()
    val drafts by repository.drafts.drafts.collectAsState()
    val accounts by repository.accounts.collectAsState()
    val loggedIn by repository.loggedIn.collectAsState()
    val busy by repository.busy.collectAsState()
    val syncing by repository.syncing.collectAsState()
    val net by repository.netStatus.collectAsState(initial = NetStatus.OFFLINE)

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        repository.messages.collect { snackbar.showSnackbar(it) }
    }
    LaunchedEffect(Unit) {
        repository.loginUrls.collect { url ->
            runCatching {
                CustomTabsIntent.Builder().setShowTitle(true).build()
                    .launchUrl(context, Uri.parse(url))
            }.onFailure { snackbar.showSnackbar("ブラウザを開けませんでした。") }
        }
    }

    // 通知の許可 (Android 13+)。ログイン後に一度だけ尋ねる。
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(loggedIn) {
        if (loggedIn && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    var route by remember { mutableStateOf<Route>(Route.Tabs) }
    var tab by remember { mutableStateOf(Tab.Start) }
    var refreshing by remember { mutableStateOf(false) }
    var pendingCapture by remember { mutableStateOf<ByteArray?>(null) }
    var preparing by remember { mutableStateOf(false) }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            preparing = true
            try {
                val prepared = ImagePreparer.fromUri(context, uri)
                pendingCapture = prepared.bytes
                route = Route.Confirm(fromCamera = false)
            } catch (t: Throwable) {
                snackbar.showSnackbar("画像を読み込めませんでした: ${t.message}")
            } finally {
                preparing = false
            }
        }
    }

    LaunchedEffect(Unit) {
        repository.actions.collect { action ->
            when (action) {
                AppAction.Capture -> route = Route.Capture
                AppAction.Pick -> galleryLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }
        }
    }

    LaunchedEffect(items.size) {
        CaptureWidgetProvider.refresh(context, items.size)
    }

    LaunchedEffect(tab, loggedIn) {
        if (loggedIn && tab == Tab.Drafts) {
            refreshing = true
            repository.refreshDrafts()
            refreshing = false
        }
    }

    if (route is Route.Capture) {
        CaptureScreen(
            onCaptured = { bytes ->
                pendingCapture = bytes
                route = Route.Confirm(fromCamera = true)
            },
            onClose = { route = Route.Tabs },
        )
        return
    }

    BackHandler(enabled = route != Route.Tabs) {
        if (route is Route.Confirm) pendingCapture = null
        route = Route.Tabs
    }

    val title = when (val current = route) {
        Route.Tabs -> when (tab) {
            Tab.Start -> "AI証憑仕訳"
            Tab.Drafts -> "AI 下書き"
            Tab.Outbox -> "未送信"
            Tab.Errors -> "送信エラー"
        }
        Route.Settings -> "設定"
        is Route.Confirm -> "確認"
        is Route.Edit -> "仕訳の確認・修正"
        Route.Capture -> ""
    }

    Scaffold(
        containerColor = KakeiboColors.Body,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (route is Route.Tabs) {
                            Icon(
                                Icons.Outlined.Receipt,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = Color.White,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                },
                navigationIcon = {
                    if (route != Route.Tabs) {
                        KakeiboIconButton(onClick = { route = Route.Tabs }, contentColor = Color.White) {
                            Icon(Icons.Filled.ArrowBack, contentDescription = "戻る", tint = Color.White)
                        }
                    }
                },
                actions = {
                    if (route is Route.Tabs) {
                        KakeiboIconButton(onClick = { route = Route.Settings }, contentColor = Color.White) {
                            Icon(Icons.Filled.Settings, contentDescription = "設定", tint = Color.White)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = KakeiboColors.Dark,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White,
                ),
            )
        },
        bottomBar = {
            if (route is Route.Tabs) {
                NavigationBar(containerColor = KakeiboColors.Card, tonalElevation = 3.dp) {
                    Tab.entries.forEach { entry ->
                        val count = when (entry) {
                            Tab.Drafts -> drafts.size
                            Tab.Outbox -> items.size
                            Tab.Errors -> errors.count { !it.resolved }
                            Tab.Start -> 0
                        }
                        NavigationBarItem(
                            selected = tab == entry,
                            onClick = { tab = entry },
                            icon = {
                                if (count > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge { Text("$count") }
                                        }
                                    ) {
                                        Icon(entry.icon, contentDescription = null)
                                    }
                                } else {
                                    Icon(entry.icon, contentDescription = null)
                                }
                            },
                            label = { Text(entry.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = KakeiboColors.Primary,
                                selectedTextColor = KakeiboColors.Primary,
                                indicatorColor = KakeiboColors.PrimarySoft,
                                unselectedIconColor = KakeiboColors.Muted,
                                unselectedTextColor = KakeiboColors.Muted,
                            ),
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { innerPadding ->
        when (val current = route) {
            Route.Tabs -> when (tab) {
                Tab.Start -> StartScreen(
                    onCapture = { route = Route.Capture },
                    onPickFromGallery = {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    contentPadding = innerPadding,
                )

                Tab.Drafts -> DraftsScreen(
                    drafts = drafts,
                    refreshing = refreshing,
                    loggedIn = loggedIn,
                    onRefresh = {
                        scope.launch {
                            refreshing = true
                            repository.refreshDrafts()
                            repository.refreshAccounts()
                            refreshing = false
                        }
                    },
                    onEdit = { draft -> route = Route.Edit(draft.id) },
                    onQuickAccept = { draft ->
                        scope.launch { repository.registerFirstSuggestion(draft) }
                    },
                    onDelete = { draft -> scope.launch { repository.deleteDraft(draft) } },
                    loadImage = { id -> repository.draftImageOrFetch(id) },
                    contentPadding = innerPadding,
                )

                Tab.Outbox -> OutboxScreen(
                    items = items,
                    net = net,
                    wifiOnly = settings.wifiOnly,
                    syncing = syncing,
                    onSendNow = { repository.sendNow() },
                    onRetry = { item -> scope.launch { repository.retryItem(item) } },
                    onDelete = { item -> scope.launch { repository.deleteOutboxItem(item) } },
                    loadImage = { item -> repository.outboxImage(item) },
                    contentPadding = innerPadding,
                )

                Tab.Errors -> ErrorsScreen(
                    errors = errors,
                    items = items,
                    onRetry = { item -> scope.launch { repository.retryItem(item) } },
                    onClear = { repository.clearErrorHistory() },
                    contentPadding = innerPadding,
                )
            }

            is Route.Edit -> {
                var draft by remember(current.draftId) {
                    mutableStateOf(safeDraft(drafts, current.draftId))
                }
                LaunchedEffect(current.draftId) {
                    repository.draftDetail(current.draftId)?.let { draft = it }
                }
                Box(Modifier.padding(innerPadding)) {
                    val loaded = draft
                    if (loaded == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator()
                                Spacer(Modifier.height(12.dp))
                                Text("下書きを読み込んでいます…")
                            }
                        }
                    } else {
                        DraftEditScreen(
                            draft = loaded,
                            accounts = accounts,
                            today = repository.today(),
                            busy = busy,
                            loadImage = { id -> repository.draftImageOrFetch(id) },
                            onSubmit = { form ->
                                scope.launch {
                                    if (repository.submit(form, loaded)) {
                                        route = Route.Tabs
                                        tab = Tab.Drafts
                                    }
                                }
                            },
                            onDelete = {
                                scope.launch {
                                    if (repository.deleteDraft(loaded)) {
                                        route = Route.Tabs
                                        tab = Tab.Drafts
                                    }
                                }
                            },
                        )
                    }
                }
            }

            is Route.Confirm -> {
                val image = pendingCapture
                if (image != null) {
                    ConfirmCaptureScreen(
                        image = image,
                        fromCamera = current.fromCamera,
                        busy = false,
                        onSend = { comment ->
                            try {
                                repository.enqueueCapture(image, "image/jpeg", comment)
                                pendingCapture = null
                                route = Route.Tabs
                                tab = Tab.Outbox
                                true
                            } catch (t: Exception) {
                                snackbar.showSnackbar("送信キューに積めませんでした: ${t.message}")
                                false
                            }
                        },
                        onRetake = {
                            if (current.fromCamera) {
                                // 撮り直す: いまの写真を捨ててカメラに戻る
                                pendingCapture = null
                                route = Route.Capture
                            } else {
                                // 選び直す: フォトピッカーをもう一度開く
                                galleryLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        },
                        contentPadding = innerPadding,
                    )
                } else {
                    LaunchedEffect(Unit) { route = Route.Tabs }
                }
            }

            Route.Settings -> SettingsScreen(
                settings = settings,
                loggedIn = loggedIn,
                busy = busy,
                onSaveUrl = { url -> scope.launch { repository.saveServerUrl(url) } },
                onLogin = { repository.startLogin() },
                onLogout = { repository.logout() },
                onWifiOnly = { value -> scope.launch { repository.setWifiOnly(value) } },
                onNotify = { value -> scope.launch { repository.setNotifyOnComplete(value) } },
                contentPadding = innerPadding,
            )

            Route.Capture -> Unit
        }
    }

    if (preparing) {
        AlertDialog(
            onDismissRequest = { },
            confirmButton = { },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("画像を準備しています…")
                }
            },
        )
    }
}

private fun safeDraft(drafts: List<Draft>, id: Long): Draft? =
    drafts.firstOrNull { it.id == id }
