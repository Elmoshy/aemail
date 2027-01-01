package com.aemail.app.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.aemail.app.BuildConfig
import com.aemail.app.R
import com.aemail.app.mail.Logs
import com.aemail.app.mail.MailDetail
import com.aemail.app.mail.MailItem
import com.aemail.app.settings.Settings
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun AppRoot(vm: MailViewModel, onSignIn: () -> Unit) {
    val state by vm.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.error, state.notice) {
        val message = state.error ?: state.notice
        if (message != null) {
            snackbar.showSnackbar(message)
            vm.clearMessages()
        }
    }

    BackHandler(enabled = state.selectionMode) { vm.exitSelection() }
    BackHandler(enabled = !state.selectionMode && state.screen != Screen.INBOX && state.screen != Screen.SENT) {
        vm.back()
    }

    if (!state.signedIn) {
        SignInScreen(
            signingIn = state.signingIn,
            error = state.error,
            needsMailScope = state.needsMailScope,
            onSignIn = onSignIn
        )
        return
    }

    when (state.screen) {
        Screen.DETAIL -> DetailScreen(state, vm, snackbar)
        Screen.COMPOSE -> ComposeScreen(state, vm, snackbar)
        Screen.SETTINGS -> SettingsScreen(state, vm)
        Screen.LOGS -> LogsScreen(state, vm)
        else -> ListScreen(state, vm, snackbar)
    }
}

/**
 * Shown on the next start after a crash: the failure text itself, so the reason can
 * be read and copied off the phone instead of guessed.
 */
@Composable
fun CrashReportScreen(detail: String, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            Text(
                text = stringResource(R.string.crash_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.error
            )
            Spacer(Modifier.height(12.dp))
            SelectionContainer {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { clipboard.setText(AnnotatedString(detail)) }) {
                    Text(stringResource(R.string.copy_details))
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.crash_continue)) }
            }
        }
    }
}

/** The AE-envelope mark, the same artwork as the launcher icon. */
@Composable
private fun AeMark(
    modifier: Modifier = Modifier,
    tint: Color
) {
    Image(
        painter = painterResource(R.drawable.ic_mark),
        contentDescription = null,
        colorFilter = ColorFilter.tint(tint),
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SignInScreen(
    signingIn: Boolean,
    error: String?,
    needsMailScope: Boolean,
    onSignIn: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(104.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    AeMark(
                        modifier = Modifier.size(72.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )

            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(if (needsMailScope) R.string.scope_needed_body else R.string.sign_in_sub),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(32.dp))
            Surface(
                onClick = onSignIn,
                enabled = !signingIn,
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_google_g),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(
                            if (needsMailScope) R.string.scope_needed_button else R.string.sign_in_button
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            if (signingIn) {
                Spacer(Modifier.height(16.dp))
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.sign_in_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            if (!error.isNullOrBlank()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListScreen(state: UiState, vm: MailViewModel, snackbar: SnackbarHostState) {
    val screen = state.screen
    val rows = when (screen) {
        Screen.SENT -> state.sent
        Screen.TRASH -> state.trash
        Screen.ARCHIVE -> state.archive
        Screen.SPAM -> state.spam
        else -> state.inbox
    }
    val nextPage = when (screen) {
        Screen.SENT -> state.sentNext
        Screen.TRASH -> state.trashNext
        Screen.ARCHIVE -> state.archiveNext
        Screen.SPAM -> state.spamNext
        else -> state.inboxNext
    }
    val hasMore = !nextPage.isNullOrBlank()
    val titleRes = when (screen) {
        Screen.SENT -> R.string.sent
        Screen.TRASH -> R.string.trash
        Screen.ARCHIVE -> R.string.archive_screen
        Screen.SPAM -> R.string.spam
        else -> R.string.inbox
    }
    val emptyRes = when (screen) {
        Screen.SENT -> R.string.empty_sent
        Screen.TRASH -> R.string.empty_trash
        Screen.ARCHIVE -> R.string.empty_archive
        Screen.SPAM -> R.string.empty_spam
        else -> R.string.empty_inbox
    }

    // One UI feel: the title follows the finger 1:1, then settles decisively with a
    // fast-out curve and no bounce, instead of Compose's springy default.
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        state = rememberTopAppBarState(),
        snapAnimationSpec = tween(durationMillis = 280, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))
    )
    val listState = rememberLazyListState()
    var confirmDelete by remember { mutableStateOf(false) }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_forever)) },
            text = { Text(stringResource(R.string.delete_forever_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteSelected()
                }) { Text(stringResource(R.string.delete_forever)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            if (state.selectionMode) {
                TopAppBar(
                    title = {
                        Text(
                            text = if (state.selected.isEmpty()) {
                                stringResource(R.string.select_title)
                            } else {
                                stringResource(R.string.selected_count, state.selected.size)
                            },
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { vm.exitSelection() }) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.back))
                        }
                    },
                    actions = {
                        IconButton(onClick = { vm.toggleSelectAll() }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_select_all),
                                contentDescription = stringResource(
                                    if (vm.allSelected()) R.string.deselect_all else R.string.select_all
                                )
                            )
                        }
                        IconButton(onClick = { vm.archiveSelected() }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_archive),
                                contentDescription = stringResource(R.string.archive)
                            )
                        }
                        IconButton(onClick = {
                            if (screen == Screen.TRASH) confirmDelete = true else vm.deleteSelected()
                        }) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = stringResource(
                                    if (screen == Screen.TRASH) R.string.delete_forever else R.string.delete
                                )
                            )
                        }
                        IconButton(onClick = { vm.spamSelected() }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_spam),
                                contentDescription = stringResource(R.string.spam_action)
                            )
                        }
                    }
                )
            } else {
                LargeTopAppBar(
                    title = { Text(stringResource(titleRes), style = MaterialTheme.typography.headlineMedium) },
                    scrollBehavior = scrollBehavior,
                    actions = {
                        IconButton(onClick = { vm.refresh() }) {
                            Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh))
                        }
                        IconButton(onClick = { vm.openSettings() }) {
                            Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings))
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (!state.selectionMode && screen != Screen.TRASH && screen != Screen.SPAM) {
                ExtendedFloatingActionButton(
                    onClick = { vm.composeNew() },
                    icon = { Icon(Icons.Default.Edit, contentDescription = null) },
                    text = { Text(stringResource(R.string.compose)) }
                )
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = screen == Screen.INBOX,
                    onClick = { vm.showInbox() },
                    icon = { Icon(Icons.Default.Email, contentDescription = null) },
                    label = { Text(stringResource(R.string.inbox)) }
                )
                NavigationBarItem(
                    selected = screen == Screen.SENT,
                    onClick = { vm.showSent() },
                    icon = { Icon(Icons.Default.Send, contentDescription = null) },
                    label = { Text(stringResource(R.string.sent)) }
                )
                NavigationBarItem(
                    selected = screen == Screen.ARCHIVE,
                    onClick = { vm.showArchive() },
                    icon = {
                        Icon(painterResource(R.drawable.ic_archive), contentDescription = null)
                    },
                    label = { Text(stringResource(R.string.archive_screen)) }
                )
                NavigationBarItem(
                    selected = screen == Screen.SPAM,
                    onClick = { vm.showSpam() },
                    icon = {
                        Icon(painterResource(R.drawable.ic_spam), contentDescription = null)
                    },
                    label = { Text(stringResource(R.string.spam)) }
                )
                NavigationBarItem(
                    selected = screen == Screen.TRASH,
                    onClick = { vm.showTrash() },
                    icon = { Icon(Icons.Default.Delete, contentDescription = null) },
                    label = { Text(stringResource(R.string.trash)) }
                )
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ErrorCard(state.error, onRetry = { vm.retry() }, onDismiss = { vm.clearMessages() })
            PullToRefreshBox(
                isRefreshing = state.loading,
                onRefresh = { vm.refresh() },
                modifier = Modifier.fillMaxWidth().weight(1f)
            ) {
                when {
                    state.loading && rows.isEmpty() -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    state.error != null && rows.isEmpty() -> Unit
                    rows.isEmpty() -> EmptyState(
                        title = stringResource(emptyRes),
                        modifier = Modifier.align(Alignment.Center)
                    )
                    else -> LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(scrollBehavior.nestedScrollConnection)
                    ) {
                        items(rows, key = { it.id }) { item ->
                            MailRow(
                                item = item,
                                selectionMode = state.selectionMode,
                                selected = state.selected.contains(item.id),
                                onClick = {
                                    if (state.selectionMode) vm.toggleSelected(item.id) else vm.open(item.id)
                                },
                                onLongClick = {
                                    if (state.selectionMode) vm.toggleSelected(item.id) else vm.startSelection(item.id)
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        }
                        if (hasMore) {
                            item {
                                TextButton(
                                    onClick = { vm.loadMore() },
                                    modifier = Modifier.fillMaxWidth().padding(8.dp)
                                ) {
                                    Text(
                                        if (state.loadingMore) stringResource(R.string.loading)
                                        else stringResource(R.string.load_more)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (state.busy) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.28f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 6.dp
                ) {
                    Box(Modifier.padding(28.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(44.dp), strokeWidth = 4.dp)
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun ErrorCard(message: String?, onRetry: () -> Unit, onDismiss: () -> Unit) {
    if (message.isNullOrBlank()) return
    val clipboard = LocalClipboardManager.current
    Card(
        modifier = Modifier.fillMaxWidth().padding(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = stringResource(R.string.error_title),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { clipboard.setText(AnnotatedString(message)) }) {
                    Text(stringResource(R.string.copy_details))
                }
                TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.dismiss)) }
            }
        }
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun MailRow(
    item: MailItem,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    ListItem(
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
        leadingContent = if (selectionMode) {
            { Checkbox(checked = selected, onCheckedChange = { onClick() }) }
        } else {
            null
        },
        headlineContent = {
            Text(
                text = item.fromName.ifBlank { item.fromAddress },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (item.unread) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        supportingContent = {
            Column {
                Text(
                    text = subjectOrPlaceholder(item.subject),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (item.unread) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.snippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        trailingContent = {
            Text(
                text = formatDate(item.dateMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    )
}

@Composable
private fun EmptyState(title: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun subjectOrPlaceholder(subject: String): String =
    if (subject.isBlank()) stringResource(R.string.no_subject) else subject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailScreen(state: UiState, vm: MailViewModel, snackbar: SnackbarHostState) {
    val detail = state.detail
    val title = detail?.let { subjectOrPlaceholder(it.item.subject) } ?: ""

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = { vm.back() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = { vm.archiveCurrent() }) {
                        Icon(Icons.Default.Email, contentDescription = stringResource(R.string.archive))
                    }
                    IconButton(onClick = { vm.trashCurrent() }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete))
                    }
                }
            )
        },
        bottomBar = {
            if (detail != null) {
                BottomAppBar {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        if (state.listScreen == Screen.TRASH) {
                            TextButton(onClick = { vm.restoreCurrent() }) {
                                Text(stringResource(R.string.restore))
                            }
                            TextButton(onClick = { vm.deleteForeverCurrent() }) {
                                Text(stringResource(R.string.delete_forever))
                            }
                        } else {
                            TextButton(onClick = { vm.reply() }) { Text(stringResource(R.string.reply)) }
                            TextButton(onClick = { vm.markUnreadCurrent() }) {
                                Text(stringResource(R.string.mark_unread))
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        when {
            state.detailLoading -> Box(Modifier.padding(padding).fillMaxSize()) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
            detail == null -> Box(Modifier.padding(padding).fillMaxSize()) {
                Text(stringResource(R.string.error_generic), Modifier.align(Alignment.Center))
            }
            else -> Column(Modifier.padding(padding).fillMaxSize()) {
                MessageHeader(detail)
                HorizontalDivider()
                val html = detail.html
                if (!html.isNullOrBlank()) {
                    HtmlView(html, Modifier.weight(1f).fillMaxWidth())
                } else {
                    Text(
                        text = detail.text ?: detail.item.snippet,
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageHeader(detail: MailDetail) {
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(
            text = detail.item.fromName.ifBlank { detail.item.fromAddress },
            fontWeight = FontWeight.Bold
        )
        Text(
            text = detail.item.fromAddress,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (detail.to.isNotBlank()) {
            Text(
                text = detail.to,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (detail.attachments.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.attachments) + ": " +
                    detail.attachments.joinToString(", ") { it.filename },
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun HtmlView(html: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(AndroidColor.WHITE)
                settings.javaScriptEnabled = false
                settings.loadsImagesAutomatically = false
                settings.blockNetworkLoads = true
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val url: Uri = request?.url ?: return true
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url)) }
                        return true
                    }
                }
            }
        },
        update = { view ->
            if (view.tag != html) {
                view.tag = html
                view.loadDataWithBaseURL(null, wrapHtml(html), "text/html", "UTF-8", null)
            }
        }
    )
}

private fun wrapHtml(html: String): String = buildString {
    append("<!doctype html><html><head>")
    append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
    append("<style>")
    append("body{font-family:sans-serif;font-size:15px;line-height:1.55;margin:12px;word-wrap:break-word;color:#1a1a1a;background:#ffffff}")
    append("img,table{max-width:100%}")
    append("</style></head><body dir=\"auto\">")
    append(html)
    append("</body></html>")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ComposeScreen(state: UiState, vm: MailViewModel, snackbar: SnackbarHostState) {
    var to by rememberSaveable(state.composeTo) { mutableStateOf(state.composeTo) }
    var subject by rememberSaveable(state.composeSubject) { mutableStateOf(state.composeSubject) }
    var body by rememberSaveable { mutableStateOf("") }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.compose)) },
                navigationIcon = {
                    IconButton(onClick = { vm.back() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    TextButton(
                        onClick = { vm.send(to, subject, body) },
                        enabled = !state.sending && to.isNotBlank()
                    ) {
                        Text(
                            text = if (state.sending) stringResource(R.string.sending)
                            else stringResource(R.string.send),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            OutlinedTextField(
                value = to,
                onValueChange = { to = it },
                label = { Text(stringResource(R.string.to)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = subject,
                onValueChange = { subject = it },
                label = { Text(stringResource(R.string.subject)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                label = { Text(stringResource(R.string.message_body)) },
                minLines = 8,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(state: UiState, vm: MailViewModel) {
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = { vm.back() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            SectionTitle(stringResource(R.string.account))
            Text(
                text = state.email.orEmpty(),
                modifier = Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodyMedium
            )
            TextButton(onClick = { vm.signOut() }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(stringResource(R.string.sign_out))
            }

            HorizontalDivider()

            SectionTitle(stringResource(R.string.permissions))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.scope_row_title))
                    Text(
                        text = stringResource(
                            if (state.needsMailScope) R.string.scope_row_missing else R.string.scope_row_ok
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.needsMailScope) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (state.needsMailScope) {
                    TextButton(onClick = { vm.grantMailScope() }) {
                        Text(stringResource(R.string.scope_grant))
                    }
                }
            }

            HorizontalDivider()

            SectionTitle(stringResource(R.string.push_section))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.push_title))
                    Text(
                        text = stringResource(R.string.push_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = state.pushEnabled, onCheckedChange = { vm.setPush(it) })
            }
            Text(
                text = stringResource(R.string.push_scope_help),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.push_battery_title))
                    Text(
                        text = stringResource(R.string.push_battery_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = { openBatterySettings(context) }) {
                    Text(stringResource(R.string.push_battery_button))
                }
            }

            HorizontalDivider()

            SectionTitle(stringResource(R.string.theme))
            SegmentedRow(
                options = listOf(
                    Settings.THEME_SYSTEM to stringResource(R.string.theme_system),
                    Settings.THEME_LIGHT to stringResource(R.string.theme_light),
                    Settings.THEME_DARK to stringResource(R.string.theme_dark),
                    Settings.THEME_AMOLED to stringResource(R.string.theme_amoled)
                ),
                selected = state.themeMode,
                onSelect = { vm.setTheme(it) }
            )

            SectionTitle(stringResource(R.string.language))
            Text(
                text = stringResource(R.string.language_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            SegmentedRow(
                options = listOf(
                    Settings.LANG_AUTO to stringResource(R.string.lang_auto),
                    Settings.LANG_AR to stringResource(R.string.lang_ar),
                    Settings.LANG_EN to stringResource(R.string.lang_en)
                ),
                selected = state.language,
                onSelect = { vm.setLanguage(it) }
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.push_minimal_title))
                    Text(
                        text = stringResource(R.string.push_minimal_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = state.pushMinimal, onCheckedChange = { vm.setPushMinimal(it) })
            }
            Text(
                text = stringResource(R.string.push_notification_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.Start) {
                TextButton(onClick = { openNotificationSettings(context) }) {
                    Text(stringResource(R.string.push_notification_settings))
                }
            }

            HorizontalDivider()

            SectionTitle(stringResource(R.string.diagnostics))
            Text(
                text = state.diagnostics.ifBlank { stringResource(R.string.loading) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.Start) {
                TextButton(onClick = { vm.refreshDiagnostics() }) {
                    Text(stringResource(R.string.refresh))
                }
                TextButton(onClick = { vm.grantMailScope() }) {
                    Text(stringResource(R.string.grant_scope))
                }
            }

            HorizontalDivider()
            TextButton(onClick = { vm.openLogs() }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(stringResource(R.string.logs))
            }

            HorizontalDivider()
            Text(
                text = stringResource(R.string.version) + " " + BuildConfig.VERSION_NAME,
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LogsScreen(state: UiState, vm: MailViewModel) {
    val clipboard = LocalClipboardManager.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.logs)) },
                navigationIcon = {
                    IconButton(onClick = { vm.back() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    TextButton(onClick = { clipboard.setText(AnnotatedString(state.logText)) }) {
                        Text(stringResource(R.string.copy_log))
                    }
                    TextButton(onClick = { vm.clearLog() }) {
                        Text(stringResource(R.string.clear_log))
                    }
                }
            )
        }
    ) { padding ->
        val body = if (state.logText.isBlank()) stringResource(R.string.logs_empty) else state.logText
        SelectionContainer {
            Text(
                text = body,
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun SegmentedRow(
    options: List<Pair<Int, String>>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            val container by animateColorAsState(
                targetValue = if (active) MaterialTheme.colorScheme.surface else Color.Transparent,
                label = "segmentContainer"
            )
            val content by animateColorAsState(
                targetValue = if (active) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "segmentContent"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(container)
                    .clickable { onSelect(value) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = content,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
    )
}

private fun openNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.parse("package:" + context.packageName))
    }
    runCatching { context.startActivity(intent) }
}

private fun openBatterySettings(context: Context) {
    val intent = Intent(
        android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:" + context.packageName)
    )
    runCatching { context.startActivity(intent) }
}

private fun formatDate(epochMs: Long): String {
    val then = Calendar.getInstance().apply { timeInMillis = epochMs }
    val now = Calendar.getInstance()
    return when {
        then.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
            then.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR) ->
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMs))
        then.get(Calendar.YEAR) == now.get(Calendar.YEAR) ->
            SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date(epochMs))
        else -> SimpleDateFormat("dd/MM/yy", Locale.getDefault()).format(Date(epochMs))
    }
}
