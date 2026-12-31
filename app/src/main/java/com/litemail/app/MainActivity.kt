package com.litemail.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import com.litemail.app.ui.MailViewModel
import com.litemail.app.ui.screens.ComposeSheet
import com.litemail.app.ui.screens.InboxScreen
import com.litemail.app.ui.screens.MessageDetailScreen
import com.litemail.app.ui.screens.SignInScreen
import com.litemail.app.ui.theme.LiteMailTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MailViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val initialMessageId = intent?.getStringExtra(EXTRA_MESSAGE_ID)

        setContent {
            LiteMailTheme {
                val state by viewModel.uiState.collectAsState()
                var showCompose by remember { mutableStateOf(false) }
                var replyTo by remember { mutableStateOf("") }
                var replySubject by remember { mutableStateOf("") }
                var replyThreadId by remember { mutableStateOf<String?>(null) }

                val signInLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                    try {
                        val account = task.getResult(ApiException::class.java)
                        viewModel.onSignInSuccess(account.email)
                    } catch (e: Exception) {
                        viewModel.onSignInError(e.localizedMessage ?: "Google sign-in failed")
                    }
                }

                val notifPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) {}

                LaunchedEffect(state.isSignedIn) {
                    if (state.isSignedIn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                LaunchedEffect(initialMessageId, state.isSignedIn) {
                    if (!initialMessageId.isNullOrBlank() && state.isSignedIn) {
                        viewModel.openMessageById(initialMessageId)
                    }
                }

                when {
                    !state.isSignedIn -> {
                        SignInScreen(
                            error = state.error,
                            onSignInClick = { signInLauncher.launch(viewModel.authManager.getSignInIntent()) }
                        )
                    }
                    state.selectedMessage != null -> {
                        val msg = state.selectedMessage!!
                        MessageDetailScreen(
                            email = msg,
                            onBack = { viewModel.closeMessage() },
                            onReply = {
                                replyTo = msg.senderEmail
                                replySubject = if (msg.subject.startsWith("Re:", ignoreCase = true)) {
                                    msg.subject
                                } else {
                                    "Re: ${msg.subject}"
                                }
                                replyThreadId = msg.threadId
                                showCompose = true
                            },
                            onArchive = { viewModel.archive(msg) },
                            onTrash = { viewModel.trash(msg) },
                            onToggleRead = { viewModel.toggleRead(msg) }
                        )
                    }
                    else -> {
                        InboxScreen(
                            state = state,
                            onRefresh = { viewModel.refresh() },
                            onSearchChange = { viewModel.updateSearchQuery(it) },
                            onSearchSubmit = { viewModel.refresh() },
                            onMessageClick = { viewModel.openMessage(it) },
                            onArchive = { viewModel.archive(it) },
                            onComposeClick = {
                                replyTo = ""
                                replySubject = ""
                                replyThreadId = null
                                showCompose = true
                            },
                            onSignOut = { viewModel.signOut() }
                        )
                    }
                }

                if (showCompose) {
                    ComposeSheet(
                        initialTo = replyTo,
                        initialSubject = replySubject,
                        onDismiss = { showCompose = false },
                        onSend = { to, subject, body ->
                            viewModel.sendEmail(to, subject, body, replyThreadId)
                            showCompose = false
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val msgId = intent.getStringExtra(EXTRA_MESSAGE_ID)
        if (!msgId.isNullOrBlank()) {
            viewModel.openMessageById(msgId)
        }
    }

    companion object {
        const val EXTRA_MESSAGE_ID = "extra_message_id"
    }
}
