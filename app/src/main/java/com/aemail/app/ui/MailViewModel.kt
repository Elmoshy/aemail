package com.aemail.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aemail.app.R
import com.aemail.app.auth.GoogleAuthManager
import com.aemail.app.imap.PushService
import com.aemail.app.mail.MailDetail
import com.aemail.app.mail.MailItem
import com.aemail.app.mail.MailRepository
import com.aemail.app.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Screen { INBOX, SENT, DETAIL, COMPOSE, SETTINGS }

data class UiState(
    val signedIn: Boolean = false,
    val email: String? = null,
    val screen: Screen = Screen.INBOX,
    val listScreen: Screen = Screen.INBOX,
    val inbox: List<MailItem> = emptyList(),
    val inboxNext: String? = null,
    val sent: List<MailItem> = emptyList(),
    val sentNext: String? = null,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val detail: MailDetail? = null,
    val detailLoading: Boolean = false,
    val composeTo: String = "",
    val composeSubject: String = "",
    val composeInReplyTo: String? = null,
    val composeReferences: String? = null,
    val composeThreadId: String? = null,
    val sending: Boolean = false,
    val signingIn: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val pushEnabled: Boolean = true,
    val themeMode: Int = 0
)

class MailViewModel(application: Application) : AndroidViewModel(application) {

    private val settings = Settings(application)
    private val auth = GoogleAuthManager(application)
    private val repository = MailRepository(auth, settings)

    private val _state = MutableStateFlow(
        UiState(
            signedIn = auth.email() != null,
            email = auth.email(),
            pushEnabled = settings.pushEnabled,
            themeMode = settings.themeMode
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        if (_state.value.signedIn) {
            loadInbox()
            if (settings.pushEnabled) PushService.start(application)
        }
    }

    private fun string(id: Int): String = getApplication<Application>().getString(id)

    fun signInIntent() = auth.signInIntent()

    fun markSigningIn() {
        _state.update { it.copy(signingIn = true, error = null) }
    }

    fun onSignInResult(email: String?) {
        settings.accountEmail = email
        _state.update { it.copy(signedIn = true, email = email, signingIn = false, error = null) }
        loadInbox()
        if (settings.pushEnabled) PushService.start(getApplication())
    }

    fun onSignInFailed(message: String?) {
        _state.update {
            it.copy(signingIn = false, error = message?.takeIf { m -> m.isNotBlank() } ?: string(R.string.sign_in_failed))
        }
    }

    fun showInbox() {
        _state.update { it.copy(screen = Screen.INBOX, listScreen = Screen.INBOX) }
        if (_state.value.inbox.isEmpty()) loadInbox()
    }

    fun showSent() {
        _state.update { it.copy(screen = Screen.SENT, listScreen = Screen.SENT) }
        if (_state.value.sent.isEmpty()) loadSent()
    }

    fun openSettings() {
        _state.update { it.copy(screen = Screen.SETTINGS) }
    }

    fun refresh() {
        when (_state.value.screen) {
            Screen.SENT -> loadSent()
            else -> loadInbox()
        }
    }

    private fun loadInbox() {
        if (!_state.value.signedIn) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { repository.inbox() }
                .onSuccess { page ->
                    _state.update { it.copy(inbox = page.items, inboxNext = page.next, loading = false) }
                }
                .onFailure { failure ->
                    _state.update {
                        it.copy(loading = false, error = failure.message ?: string(R.string.error_generic))
                    }
                }
        }
    }

    private fun loadSent() {
        if (!_state.value.signedIn) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { repository.sent() }
                .onSuccess { page ->
                    _state.update { it.copy(sent = page.items, sentNext = page.next, loading = false) }
                }
                .onFailure { failure ->
                    _state.update {
                        it.copy(loading = false, error = failure.message ?: string(R.string.error_generic))
                    }
                }
        }
    }

    fun loadMore() {
        val current = _state.value
        if (current.loadingMore) return
        val isSent = current.screen == Screen.SENT
        val pageToken = if (isSent) current.sentNext else current.inboxNext
        if (pageToken.isNullOrBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            val result = runCatching { if (isSent) repository.sent(pageToken) else repository.inbox(pageToken) }
            result.onSuccess { page ->
                _state.update {
                    if (isSent) {
                        it.copy(sent = it.sent + page.items, sentNext = page.next, loadingMore = false)
                    } else {
                        it.copy(inbox = it.inbox + page.items, inboxNext = page.next, loadingMore = false)
                    }
                }
            }.onFailure { failure ->
                _state.update {
                    it.copy(loadingMore = false, error = failure.message ?: string(R.string.error_generic))
                }
            }
        }
    }

    fun open(id: String) {
        if (id.isBlank()) return
        val list = if (_state.value.screen == Screen.SENT) Screen.SENT else Screen.INBOX
        _state.update {
            it.copy(screen = Screen.DETAIL, listScreen = list, detail = null, detailLoading = true, error = null)
        }
        viewModelScope.launch {
            runCatching { repository.message(id) }
                .onSuccess { detail ->
                    _state.update { it.copy(detail = detail, detailLoading = false) }
                    if (detail.item.unread) repository.markRead(id, true)
                }
                .onFailure { failure ->
                    _state.update {
                        it.copy(detailLoading = false, error = failure.message ?: string(R.string.error_generic))
                    }
                }
        }
    }

    fun openById(id: String?) {
        if (id.isNullOrBlank()) return
        if (!_state.value.signedIn) return
        open(id)
    }

    fun back() {
        _state.update {
            when (it.screen) {
                Screen.DETAIL, Screen.COMPOSE, Screen.SETTINGS ->
                    it.copy(screen = it.listScreen, detail = null, error = null, notice = null)
                else -> it
            }
        }
    }

    fun composeNew() {
        _state.update {
            it.copy(
                screen = Screen.COMPOSE,
                composeTo = "",
                composeSubject = "",
                composeInReplyTo = null,
                composeReferences = null,
                composeThreadId = null
            )
        }
    }

    fun reply() {
        val detail = _state.value.detail ?: return
        val subject = detail.item.subject
        val replySubject = if (subject.startsWith("Re:", ignoreCase = true)) subject else "Re: $subject"
        _state.update {
            it.copy(
                screen = Screen.COMPOSE,
                composeTo = detail.item.fromAddress,
                composeSubject = replySubject,
                composeInReplyTo = detail.messageId,
                composeReferences = detail.references,
                composeThreadId = detail.item.threadId
            )
        }
    }

    fun send(to: String, subject: String, body: String) {
        if (to.isBlank()) {
            _state.update { it.copy(error = string(R.string.need_recipient)) }
            return
        }
        val current = _state.value
        viewModelScope.launch {
            _state.update { it.copy(sending = true, error = null) }
            repository.send(
                to = to.trim(),
                subject = subject.trim(),
                body = body,
                inReplyTo = current.composeInReplyTo,
                references = current.composeReferences,
                threadId = current.composeThreadId
            ).onSuccess {
                _state.update {
                    it.copy(sending = false, screen = it.listScreen, notice = string(R.string.sent_ok))
                }
                loadSent()
            }.onFailure { failure ->
                _state.update {
                    it.copy(
                        sending = false,
                        error = string(R.string.send_failed) + ": " + (failure.message ?: "")
                    )
                }
            }
        }
    }

    fun archiveCurrent() {
        val id = _state.value.detail?.item?.id ?: return
        viewModelScope.launch {
            repository.archive(id)
                .onSuccess {
                    _state.update { it.copy(screen = it.listScreen, detail = null, notice = string(R.string.archive)) }
                    loadInbox()
                }
                .onFailure { failure ->
                    _state.update { it.copy(error = failure.message ?: string(R.string.error_generic)) }
                }
        }
    }

    fun trashCurrent() {
        val id = _state.value.detail?.item?.id ?: return
        viewModelScope.launch {
            repository.trash(id)
                .onSuccess {
                    _state.update { it.copy(screen = it.listScreen, detail = null, notice = string(R.string.delete)) }
                    loadInbox()
                }
                .onFailure { failure ->
                    _state.update { it.copy(error = failure.message ?: string(R.string.error_generic)) }
                }
        }
    }

    fun markUnreadCurrent() {
        val id = _state.value.detail?.item?.id ?: return
        viewModelScope.launch {
            repository.markRead(id, false)
            _state.update { it.copy(screen = it.listScreen, detail = null) }
            loadInbox()
        }
    }

    fun setPush(enabled: Boolean) {
        settings.pushEnabled = enabled
        _state.update { it.copy(pushEnabled = enabled) }
        val context = getApplication<Application>()
        if (enabled) PushService.start(context) else PushService.stop(context)
    }

    fun setTheme(mode: Int) {
        settings.themeMode = mode
        _state.update { it.copy(themeMode = mode) }
    }

    fun signOut() {
        val context = getApplication<Application>()
        PushService.stop(context)
        auth.signOut {
            settings.clearAccount()
            viewModelScope.launch {
                _state.value = UiState(
                    signedIn = false,
                    pushEnabled = settings.pushEnabled,
                    themeMode = settings.themeMode
                )
            }
        }
    }

    fun clearMessages() {
        _state.update { it.copy(error = null, notice = null) }
    }
}
