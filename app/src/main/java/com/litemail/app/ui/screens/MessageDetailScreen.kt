package com.litemail.app.ui.screens

import android.annotation.SuppressLint
import android.webkit.WebView
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.litemail.app.data.model.EmailMessage

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MessageDetailScreen(
    email: EmailMessage,
    onBack: () -> Unit,
    onReply: () -> Unit,
    onArchive: () -> Unit,
    onTrash: () -> Unit,
    onToggleRead: () -> Unit
) {
    val isDark = isSystemInDarkTheme()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onToggleRead) {
                        Icon(Icons.Rounded.MarkEmailUnread, contentDescription = "Mark unread")
                    }
                    IconButton(onClick = onArchive) {
                        Icon(Icons.Rounded.Archive, contentDescription = "Archive")
                    }
                    IconButton(onClick = onTrash) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Trash")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onReply,
                icon = { Icon(Icons.AutoMirrored.Rounded.Reply, contentDescription = null) },
                text = { Text("Reply") }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(
                    text = email.subject,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${email.senderName} <${email.senderEmail}>",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            HorizontalDivider()

            if (email.bodyHtml.isNotBlank()) {
                val css = if (isDark) {
                    "<style>body{background:#131518;color:#E8EAED;font-family:sans-serif;padding:12px;}a{color:#8AB4F8;}img{max-width:100%;height:auto;}</style>"
                } else {
                    "<style>body{background:#FBFCFE;color:#202124;font-family:sans-serif;padding:12px;}img{max-width:100%;height:auto;}</style>"
                }
                val wrapped = "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'>$css</head><body>${email.bodyHtml}</body></html>"

                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = false
                            settings.loadsImagesAutomatically = true
                        }
                    },
                    update = { webView ->
                        webView.loadDataWithBaseURL(null, wrapped, "text/html", "UTF-8", null)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = email.bodyText,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                )
            }
        }
    }
}
