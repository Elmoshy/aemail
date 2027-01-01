package com.aemail.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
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
import com.aemail.app.mail.MailDetail
import com.aemail.app.mail.MailItem
import com.aemail.app.settings.Settings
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

    BackHandler(enabled = state.screen != Screen.INBOX && state.screen != Screen.SENT) { vm.back() }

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

/** The AE-envelope mark, drawn from the same geometry as the launcher icon. */
object LogoPaths {
    const val BODY = "M29.0,22 H79.0 A7.0,7.0 0 0 1 86,29.0 V81.0 A7.0,7.0 0 0 1 79.0,88 H29.0 A7.0,7.0 0 0 1 22,81.0 V29.0 A7.0,7.0 0 0 1 29.0,22 Z"
    const val GLYPH = "M22.20,26.98 L54.98,42.80 L56.80,39.02 L24.02,23.20 Z M53.02,42.80 L85.80,26.98 L83.98,23.20 L51.20,39.02 Z M51.67,50.62 L37.71,81.39 L42.08,83.38 L56.04,52.61 Z M50.46,51.40 L50.46,82.60 L55.26,82.60 L55.26,51.40 Z M42.64,71.95 L54.81,71.95 L54.81,68.05 L42.64,68.05 Z M50.46,56.80 L68.37,56.80 L68.37,52.00 L50.46,52.00 Z M50.91,69.55 L65.64,69.55 L65.64,65.65 L50.91,65.65 Z M50.46,82.00 L68.37,82.00 L68.37,77.20 L50.46,77.20 Z"
}

@Composable
private fun AeMark(
    modifier: Modifier = Modifier,
    envelopeColor: Color,
    glyphColor: Color
) {
    val envelope = remember { PathParser().parsePathString(LogoPaths.BODY).toPath() }
    val glyph = remember { PathParser().parsePathString(LogoPaths.GLYPH).toPath() }
    Canvas(modifier = modifier) {
        val factor = size.minDimension / 108f
        withTransform({ scale(factor, factor, pivot = Offset.Zero) }) {
            drawPath(envelope, color = envelopeColor)
            drawPath(glyph, color = glyphColor)
        }
    }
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
                shape = RoundedCornerShape(30.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(104.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    AeMark(
                        modifier = Modifier.size(72.dp),
                        envelopeColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        glyphColor = MaterialTheme.colorScheme.primaryContainer
                    )
                }
            }

            Spacer(Modifier.height(26.dp))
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

            Spacer(Modifier.height(36.dp))
            Surface(
                onClick = onSignIn,
                enabled = !signingIn,
                shape = RoundedCornerShape(26.dp),
                color = Color(0xFFF1F3F4),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "G",
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = Color(0xFF4285F4)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(
                            if (needsMailScope) R.string.scope_needed_button else R.string.sign_in_button
                        ),
                        color = Color(0xFF1F1F1F),
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            if (signingIn) {
                Spacer(Modifier.height(18.dp))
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
                Spacer(Modifier.height(18.dp))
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
    val isSent = state.screen == Screen.SENT
    val rows = if (isSent) state.sent else state.inbox
    val hasMore = !(if (isSent) state.sentNext else state.inboxNext).isNullOrBlank()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(if (isSent) R.string.sent else R.string.inbox),
                        fontWeight = FontWeight.SemiBold
                    )
                },
                actions = {
                    IconButton(onClick = { vm.refresh() }) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh))
                    }
                    IconButton(onClick = { vm.openSettings() }) {
                        Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings))
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { vm.composeNew() }) {
                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.compose))
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = !isSent,
                    onClick = { vm.showInbox() },
                    icon = { Icon(Icons.Default.Email, contentDescription = null) },
                    label = { Text(stringResource(R.string.inbox)) }
                )
                NavigationBarItem(
                    selected = isSent,
                    onClick = { vm.showSent() },
                    icon = { Icon(Icons.Default.Send, contentDescription = null) },
                    label = { Text(stringResource(R.string.sent)) }
                )
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            ErrorCard(state.error, onRetry = { vm.retry() }, onDismiss = { vm.clearMessages() })
            Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                state.loading && rows.isEmpty() -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.error != null && rows.isEmpty() -> Unit
                rows.isEmpty() -> Text(
                    text = stringResource(if (isSent) R.string.empty_sent else R.string.empty_inbox),
                    modifier = Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(rows, key = { it.id }) { item ->
                        MailRow(item) { vm.open(item.id) }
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
private fun MailRow(item: MailItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.fromName.ifBlank { item.fromAddress },
                    fontWeight = if (item.unread) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = formatDate(item.dateMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = subjectOrPlaceholder(item.subject),
                fontWeight = if (item.unread) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.snippet,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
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
                        Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.back))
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
                        TextButton(onClick = { vm.reply() }) { Text(stringResource(R.string.reply)) }
                        TextButton(onClick = { vm.markUnreadCurrent() }) {
                            Text(stringResource(R.string.mark_unread))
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
                setBackgroundColor(AndroidColor.TRANSPARENT)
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
        update = { view -> view.loadDataWithBaseURL(null, wrapHtml(html), "text/html", "UTF-8", null) }
    )
}

private fun wrapHtml(html: String): String = buildString {
    append("<!doctype html><html><head>")
    append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
    append("<style>")
    append("body{font-family:sans-serif;font-size:15px;line-height:1.55;margin:12px;word-wrap:break-word}")
    append("img,table{max-width:100%}")
    append("@media (prefers-color-scheme:dark){body{color:#e6eaed}a{color:#8fc6ee}}")
    append("</style></head><body dir=\"auto\">")
    append(html)
    append("</body></html>")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ComposeScreen(state: UiState, vm: MailViewModel, snackbar: SnackbarHostState) {
    var to by remember(state.composeTo) { mutableStateOf(state.composeTo) }
    var subject by remember(state.composeSubject) { mutableStateOf(state.composeSubject) }
    var body by remember { mutableStateOf("") }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.compose)) },
                navigationIcon = {
                    IconButton(onClick = { vm.back() }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.back))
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
                        Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.back))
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
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.theme), Modifier.weight(1f))
                TextButton(onClick = { vm.setTheme((state.themeMode + 1) % 3) }) {
                    Text(
                        when (state.themeMode) {
                            Settings.THEME_LIGHT -> stringResource(R.string.theme_light)
                            Settings.THEME_DARK -> stringResource(R.string.theme_dark)
                            else -> stringResource(R.string.theme_system)
                        }
                    )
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
                        Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.back))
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
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
    )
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
