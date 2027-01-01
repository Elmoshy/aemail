package com.aemail.app.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aemail.app.R
import com.aemail.app.auth.AuthException
import com.aemail.app.auth.GoogleAuthManager
import com.aemail.app.imap.PushService
import com.aemail.app.mail.AuthExpiredException
import com.aemail.app.mail.Logs
import com.aemail.app.mail.MailDetail
import com.aemail.app.mail.MailItem
import com.aemail.app.mail.MailRepository
import com.aemail.app.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Screen { INBOX, SENT, TRASH, DETAIL, COMPOSE, SETTINGS, LOGS }

data class UiState(
    val signedIn: Boolean = false,
    val email: String? = null,
    val screen: Screen = Screen.INBOX,
    val listScreen: Screen = Screen.INBOX,
    val inbox: List<MailItem> = emptyList(),
    val inboxNext: String? = null,
    val sent: List<MailItem> = emptyList(),
    val sentNext: String? = null,
    val trash: List<MailItem> = emptyList(),
    val trashNext: String? = null,
    val diagnostics: String = "",
    val selectionMode: Boolean = false,
    val selected: Set<String> = emptySet(),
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
    val consent: Intent? = null,
    val needsMailScope: Boolean = false,
    val pushEnabled: Boolean = true,
    val pushMinimal: Boolean = false,
    val themeMode: Int = Settings.THEME_DARK,
    val logText: String = ""
)

class MailViewModel(application: Application) : AndroidViewModel(application) {

    private val settings = Settings(application)
    private val auth = GoogleAuthManager(application)
    private val repository = MailRepository(auth, settings)

    @Volatile
    private var scopeRequestRunning = false

    private val _state = MutableStateFlow(
        UiState(
            signedIn = auth.account() != null,
            email = auth.rawAccount()?.email,
            needsMailScope = auth.needsMailScope(),
            pushEnabled = settings.pushEnabled,
            pushMinimal = settings.pushMinimalNotification,
            themeMode = settings.themeMode
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        Logs.add(
            "app",
            "start, signedIn=" + _state.value.signedIn + ", needsMailScope=" + _state.value.needsMailScope +
                ", account=" + _state.value.email
        )
        if (_state.value.signedIn) {
            loadInbox()
            if (settings.pushEnabled) PushService.start(application)
        }
    }

    private fun string(id: Int): String = getApplication<Application>().getString(id)

    private fun fail(failure: Throwable, prefix: String? = null): String {
        Logs.add("ui", prefix.orEmpty() + " " + Logs.describe(failure))
        if (failure is AuthExpiredException) {
            _state.update { it.copy(signedIn = false, loading = false, loadingMore = false) }
            return string(R.string.sign_in_again)
        }
        val detail = Logs.describe(failure)
        val friendly = when {
            failure is com.aemail.app.mail.HttpException && failure.code == 401 ->
                string(R.string.error_401) + "\n" + detail
            failure is com.aemail.app.mail.HttpException && failure.code == 403 ->
                string(R.string.error_403) + "\n" + detail
            else -> detail
        }
        return if (prefix.isNullOrBlank()) friendly else prefix + ": " + friendly
    }

    fun signInIntent() = auth.signInIntent()

    fun markSigningIn() {
        _state.update { it.copy(signingIn = true, error = null) }
    }

    fun onSignInResult(email: String?) {
        settings.accountEmail = email
        repository.invalidateToken()
        val scoped = auth.account() != null
        _state.update {
            it.copy(
                signedIn = scoped,
                email = email,
                signingIn = false,
                error = null,
                screen = Screen.INBOX,
                needsMailScope = !scoped
            )
        }
        if (!scoped) {
            Logs.add("auth", "signed in but the full-mail scope was not granted")
            return
        }
        Logs.add("auth", "signed in as " + email)
        loadInbox()
        requestMailScope()
        if (settings.pushEnabled) PushService.start(getApplication())
    }

    fun onSignInFailed(message: String?) {
        val text = message?.takeIf { it.isNotBlank() }
        Logs.add("auth", "sign-in failed: " + text)
        _state.update {
            it.copy(signingIn = false, error = text ?: string(R.string.sign_in_failed))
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

    fun showTrash() {
        _state.update { it.copy(screen = Screen.TRASH, listScreen = Screen.TRASH) }
        loadTrash()
    }

    private fun loadTrash() {
        if (!_state.value.signedIn) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { repository.trashList() }
                .onSuccess { page ->
                    _state.update { it.copy(trash = page.items, trashNext = page.next, loading = false) }
                }
                .onFailure { failure ->
                    _state.update { it.copy(loading = false, error = fail(failure, "trash list")) }
                }
        }
    }

    fun refreshDiagnostics() {
        val settings = Settings(getApplication())
        val last = { millis: Long ->
            if (millis <= 0L) "—" else java.text.SimpleDateFormat("dd/MM HH:mm:ss", java.util.Locale.US)
                .format(java.util.Date(millis))
        }
        val text = buildString {
            append("الحساب: ").append(auth.email() ?: "غير مسجل").append('\n')
            append("البوش مفعّل: ").append(if (settings.pushEnabled) "أيوه" else "لأ").append('\n')
            append("الخدمة شغالة دلوقتي: ").append(if (PushService.alive) "أيوه" else "لأ").append('\n')
            append("حالة الخدمة: ").append(settings.pushStatus ?: "لم تبدأ").append('\n')
            append("آخر اتصال ناجح: ").append(last(settings.pushLastConnectAt)).append('\n')
            append("آخر خطأ: ").append(settings.pushLastError ?: "—").append('\n')
            append("آخر إشعار: ").append(last(settings.pushLastNotifyAt)).append('\n')
            append("آخر رسالة: ").append(settings.pushLastNotifyText ?: "—")
        }
        _state.update { it.copy(diagnostics = text) }
    }

    fun grantMailScope() {
        settings.imapScopePrompted = false
        requestMailScope(force = true)
    }

    fun openSettings() {
        refreshDiagnostics()
        _state.update { it.copy(screen = Screen.SETTINGS) }
    }

    fun openLogs() {
        _state.update { it.copy(screen = Screen.LOGS, logText = Logs.read()) }
    }

    fun clearLog() {
        Logs.clear()
        _state.update { it.copy(logText = "") }
    }

    fun retry() {
        _state.update { it.copy(error = null) }
        refresh()
    }

    fun refresh() {
        when (_state.value.screen) {
            Screen.SENT -> loadSent()
            Screen.TRASH -> loadTrash()
            else -> loadInbox()
        }
    }

    private fun loadInbox() {
        if (!_state.value.signedIn) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { repository.inbox() }
                .onSuccess { page ->
                    Logs.add("gmail", "inbox loaded: " + page.items.size + " messages")
                    _state.update { it.copy(inbox = page.items, inboxNext = page.next, loading = false) }
                }
                .onFailure { failure ->
                    _state.update { it.copy(loading = false, error = fail(failure, "inbox")) }
                }
        }
        requestMailScope()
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
                    _state.update { it.copy(loading = false, error = fail(failure, "sent")) }
                }
        }
    }

    /** Asks once for the full-mail scope the IMAP push needs, separate from sign-in. */
    private fun requestMailScope(force: Boolean = false) {
        if (!settings.pushEnabled) return
        if (settings.imapScopePrompted && !force) return
        if (scopeRequestRunning) return
        scopeRequestRunning = true
        viewModelScope.launch {
            try {
                auth.imapToken()
                Logs.add("auth", "full mail scope already granted")
            } catch (e: AuthException) {
                Logs.add("auth", "full mail scope missing: " + (e.message ?: ""))
                val consent = e.consent
                if (consent != null) {
                    settings.imapScopePrompted = true
                    _state.update { it.copy(consent = consent) }
                }
            } finally {
                scopeRequestRunning = false
            }
        }
    }

    fun consentHandled() {
        _state.update { it.copy(consent = null) }
    }

    fun onConsentResult(granted: Boolean) {
        Logs.add("auth", "mail scope consent result: " + granted)
        repository.invalidateToken()
        if (granted && settings.pushEnabled) PushService.start(getApplication())
        if (!granted) {
            _state.update { it.copy(error = string(R.string.push_needs_permission)) }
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
                _state.update { it.copy(loadingMore = false, error = fail(failure, "more")) }
            }
        }
    }

    fun toggleSelectionMode() {
        _state.update {
            if (it.selectionMode) it.copy(selectionMode = false, selected = emptySet())
            else it.copy(selectionMode = true, selected = emptySet())
        }
    }

    fun toggleSelected(id: String) {
        _state.update {
            val next = if (it.selected.contains(id)) it.selected - id else it.selected + id
            it.copy(selected = next)
        }
    }

    fun selectAll() {
        _state.update { state ->
            val rows = when (state.screen) {
                Screen.SENT -> state.sent
                Screen.TRASH -> state.trash
                else -> state.inbox
            }
            state.copy(selected = rows.map { it.id }.toSet())
        }
    }

    private fun finishSelection() {
        _state.update { it.copy(selectionMode = false, selected = emptySet()) }
    }

    fun archiveSelected() {
        val ids = _state.value.selected.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            ids.forEach { id -> repository.archive(id) }
            finishSelection()
            _state.update { it.copy(notice = string(R.string.archive)) }
            loadInbox()
        }
    }

    fun trashSelected() {
        val ids = _state.value.selected.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            ids.forEach { id -> repository.trash(id) }
            finishSelection()
            _state.update { it.copy(notice = string(R.string.delete)) }
            loadInbox()
        }
    }

    fun markReadSelected() {
        val ids = _state.value.selected.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            ids.forEach { id -> repository.markRead(id, true) }
            finishSelection()
            loadInbox()
        }
    }

    fun open(id: String) {
        if (id.isBlank()) return
        val list = when (_state.value.screen) {
            Screen.SENT -> Screen.SENT
            Screen.TRASH -> Screen.TRASH
            else -> Screen.INBOX
        }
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
                    _state.update { it.copy(detailLoading = false, error = fail(failure, "message")) }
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
                Screen.DETAIL, Screen.COMPOSE, Screen.SETTINGS, Screen.LOGS ->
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
            ).onSuccess { id ->
                Logs.add("gmail", "sent message id=$id")
                _state.update {
                    it.copy(sending = false, screen = it.listScreen, notice = string(R.string.sent_ok))
                }
                loadSent()
            }.onFailure { failure ->
                _state.update { it.copy(sending = false, error = fail(failure, "send")) }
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
                    _state.update { it.copy(error = fail(failure, "archive")) }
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
                    _state.update { it.copy(error = fail(failure, "trash")) }
                }
        }
    }

    fun restoreCurrent() {
        val id = _state.value.detail?.item?.id ?: return
        viewModelScope.launch {
            repository.restore(id)
                .onSuccess {
                    _state.update { it.copy(screen = Screen.TRASH, detail = null, notice = string(R.string.restore)) }
                    loadTrash()
                }
                .onFailure { failure -> _state.update { it.copy(error = fail(failure, "restore")) } }
        }
    }

    fun deleteForeverCurrent() {
        val id = _state.value.detail?.item?.id ?: return
        viewModelScope.launch {
            repository.deleteForever(id)
                .onSuccess {
                    _state.update { it.copy(screen = Screen.TRASH, detail = null, notice = string(R.string.delete)) }
                    loadTrash()
                }
                .onFailure { failure -> _state.update { it.copy(error = fail(failure, "delete")) } }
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
        if (enabled) {
            PushService.start(context)
            requestMailScope()
        } else {
            PushService.stop(context)
        }
    }

    fun setPushMinimal(minimal: Boolean) {
        settings.pushMinimalNotification = minimal
        _state.update { it.copy(pushMinimal = minimal) }
        PushService.start(getApplication())
    }

    fun setTheme(mode: Int) {
        settings.themeMode = mode
        _state.update { it.copy(themeMode = mode) }
    }

    fun cycleTheme() {
        val next = when (_state.value.themeMode) {
            Settings.THEME_SYSTEM -> Settings.THEME_LIGHT
            Settings.THEME_LIGHT -> Settings.THEME_DARK
            Settings.THEME_DARK -> Settings.THEME_AMOLED
            else -> Settings.THEME_SYSTEM
        }
        setTheme(next)
    }

    fun signOut() {
        val context = getApplication<Application>()
        PushService.stop(context)
        auth.signOut {
            settings.clearAccount()
            repository.invalidateToken()
            Logs.add("auth", "signed out")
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
