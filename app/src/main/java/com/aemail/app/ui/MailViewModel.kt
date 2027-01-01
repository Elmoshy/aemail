package com.aemail.app.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aemail.app.R
import com.aemail.app.auth.AuthException
import com.aemail.app.auth.GoogleAuthManager
import com.aemail.app.imap.PushService
import com.aemail.app.mail.ApiStats
import com.aemail.app.mail.AuthExpiredException
import com.aemail.app.mail.Logs
import com.aemail.app.mail.MailSignal
import com.aemail.app.mail.MailDetail
import com.aemail.app.mail.MailItem
import com.aemail.app.mail.MailRepository
import com.aemail.app.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

enum class Screen { INBOX, SENT, TRASH, ARCHIVE, SPAM, DETAIL, COMPOSE, SETTINGS, LOGS }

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
    val archive: List<MailItem> = emptyList(),
    val archiveNext: String? = null,
    val spam: List<MailItem> = emptyList(),
    val spamNext: String? = null,
    val diagnostics: String = "",
    val selectionMode: Boolean = false,
    val selected: Set<String> = emptySet(),
    val loading: Boolean = false,
    val busy: Boolean = false,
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
    val language: Int = Settings.LANG_AUTO,
    val recreate: Boolean = false,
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
            themeMode = settings.themeMode,
            language = settings.language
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
        safeLaunch {
            MailSignal.tick.drop(1).collect {
                if (_state.value.screen == Screen.INBOX && !_state.value.selectionMode) loadInbox(force = true)
            }
        }
    }

    private fun string(id: Int): String = getApplication<Application>().getString(id)

    /** Nothing launched here may take the app down: a failure becomes an on-screen banner. */
    private fun safeLaunch(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                Logs.add("vm", Logs.stack(failure))
                _state.update {
                    it.copy(loading = false, loadingMore = false, busy = false, error = Logs.describe(failure))
                }
            }
        }
    }

    private fun fail(failure: Throwable, prefix: String? = null): String {
        Logs.add("ui", prefix.orEmpty() + " " + Logs.describe(failure))
        if (failure is AuthExpiredException) {
            _state.update { it.copy(signedIn = false, loading = false, loadingMore = false) }
            return string(R.string.sign_in_again)
        }
        if (failure is AuthException && failure.consent != null) {
            // Google wants the user to approve the full-mail scope again before it will delete.
            _state.update { it.copy(consent = failure.consent) }
            return string(R.string.error_scope_needed)
        }
        val detail = Logs.describe(failure)
        val friendly = when {
            failure is com.aemail.app.mail.HttpException && failure.rateLimited ->
                string(R.string.error_rate_limit)
            failure is com.aemail.app.mail.HttpException && failure.code == 404 ->
                string(R.string.error_not_found)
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
        try {
            handleSignInResult(email)
        } catch (failure: Throwable) {
            Logs.add("auth", "sign-in result failed: " + Logs.stack(failure))
            _state.update { it.copy(signingIn = false, error = Logs.describe(failure)) }
        }
    }

    private fun handleSignInResult(email: String?) {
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

    fun showArchive() {
        _state.update { it.copy(screen = Screen.ARCHIVE, listScreen = Screen.ARCHIVE) }
        if (_state.value.archive.isEmpty()) loadArchive()
    }

    fun showSpam() {
        _state.update { it.copy(screen = Screen.SPAM, listScreen = Screen.SPAM) }
        if (_state.value.spam.isEmpty()) loadSpam()
    }

    private fun loadArchive() {
        if (!_state.value.signedIn) return
        safeLaunch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { repository.archiveList() }
                .onSuccess { page ->
                    _state.update { it.copy(archive = page.items, archiveNext = page.next, loading = false) }
                }
                .onFailure { failure ->
                    Logs.add("gmail", "archive failed: " + Logs.describe(failure))
                    _state.update {
                        it.copy(loading = false, error = if (it.archive.isEmpty()) fail(failure, "archive") else null)
                    }
                }
        }
    }

    private fun loadSpam() {
        if (!_state.value.signedIn) return
        safeLaunch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { repository.spamList() }
                .onSuccess { page ->
                    _state.update { it.copy(spam = page.items, spamNext = page.next, loading = false) }
                }
                .onFailure { failure ->
                    Logs.add("gmail", "spam failed: " + Logs.describe(failure))
                    _state.update {
                        it.copy(loading = false, error = if (it.spam.isEmpty()) fail(failure, "spam") else null)
                    }
                }
        }
    }

    private fun loadTrash() {
        if (!_state.value.signedIn) return
        safeLaunch {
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
            append(string(R.string.diag_account)).append(' ').append(auth.email() ?: string(R.string.diag_none)).append('\n')
            append(string(R.string.diag_push_on)).append(' ').append(yesNo(settings.pushEnabled)).append('\n')
            append(string(R.string.diag_service_alive)).append(' ').append(yesNo(PushService.alive)).append('\n')
            append(string(R.string.diag_state)).append(' ').append(statusLabel(settings.pushStatus)).append('\n')
            append(string(R.string.diag_last_connect)).append(' ').append(last(settings.pushLastConnectAt)).append('\n')
            append(string(R.string.diag_idle_starts)).append(' ').append(settings.pushIdleStarts)
                .append(' ').append(string(R.string.diag_last_idle)).append(' ').append(last(settings.pushLastIdleAt)).append('\n')
            append(string(R.string.diag_exists)).append(' ').append(settings.pushExistsEvents)
                .append(' ').append(string(R.string.diag_last_exists)).append(' ').append(last(settings.pushLastExistsAt)).append('\n')
            append(string(R.string.diag_notified)).append(' ').append(settings.pushNotifyCount)
                .append(' ').append(string(R.string.diag_last_notify)).append(' ').append(last(settings.pushLastNotifyAt)).append('\n')
            append(string(R.string.diag_language)).append(' ')
                .append(
                    when (settings.language) {
                        Settings.LANG_AR -> string(R.string.lang_ar)
                        Settings.LANG_EN -> string(R.string.lang_en)
                        else -> string(R.string.lang_auto)
                    }
                )
                .append(" — ").append(java.util.Locale.getDefault().toString())
                .append('\n')
            append(string(R.string.diag_api_calls)).append(' ').append(ApiStats.lastMinute())
                .append(' ').append(string(R.string.diag_api_last)).append(' ').append(last(ApiStats.lastAt())).append('\n')
            append(string(R.string.diag_poll)).append(' ').append(last(settings.pushLastPollAt))
                .append(' ').append(string(R.string.diag_unread)).append(' ').append(settings.pushPollUnread).append('\n')
            append(string(R.string.diag_last_error)).append(' ').append(settings.pushLastError ?: string(R.string.diag_none)).append('\n')
            append(string(R.string.diag_last_mail)).append(' ').append(settings.pushLastNotifyText ?: string(R.string.diag_none)).append('\n')
            append('\n').append(string(R.string.diag_imap_log)).append('\n')
            append(settings.pushTranscript ?: string(R.string.diag_none))
        }
        _state.update { it.copy(diagnostics = text) }
    }

    private fun yesNo(value: Boolean): String =
        string(if (value) R.string.diag_yes else R.string.diag_no)

    private fun statusLabel(status: String?): String = when (status) {
        "connected" -> string(R.string.state_connected)
        "connecting" -> string(R.string.state_connecting)
        "token" -> string(R.string.state_token)
        "no_account" -> string(R.string.state_no_account)
        "needs_permission" -> string(R.string.state_needs_permission)
        "offline" -> string(R.string.state_offline)
        "reconnecting" -> string(R.string.state_reconnecting)
        "starting" -> string(R.string.state_starting)
        "off" -> string(R.string.state_off)
        "fgs_failed" -> string(R.string.state_fgs_failed)
        else -> string(R.string.diag_none)
    }

    fun grantMailScope() {
        settings.imapScopePrompted = false
        requestMailScope(force = true)
    }

    fun openSettings() {
        refreshDiagnostics()
        _state.update { it.copy(screen = Screen.SETTINGS, needsMailScope = auth.needsMailScope()) }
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
        repository.clearCache()
        when (_state.value.screen) {
            Screen.SENT -> loadSent()
            Screen.TRASH -> loadTrash()
            Screen.ARCHIVE -> loadArchive()
            Screen.SPAM -> loadSpam()
            else -> loadInbox(force = true)
        }
    }

    @Volatile
    private var lastInboxLoad = 0L

    private fun loadInbox(force: Boolean = false) {
        if (!_state.value.signedIn) return
        val now = System.currentTimeMillis()
        if (!force && now - lastInboxLoad < 15_000L) return
        lastInboxLoad = now
        safeLaunch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { repository.inbox() }
                .onSuccess { page ->
                    Logs.add("gmail", "inbox loaded: " + page.items.size + " messages")
                    _state.update { it.copy(inbox = page.items, inboxNext = page.next, loading = false) }
                }
                .onFailure { failure ->
                    Logs.add("gmail", "inbox failed: " + Logs.describe(failure))
                    _state.update {
                        it.copy(loading = false, error = if (it.inbox.isEmpty()) fail(failure, "inbox") else null)
                    }
                }
        }
        requestMailScope()
    }

    private fun loadSent() {
        if (!_state.value.signedIn) return
        safeLaunch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { repository.sent() }
                .onSuccess { page ->
                    _state.update { it.copy(sent = page.items, sentNext = page.next, loading = false) }
                }
                .onFailure { failure ->
                    Logs.add("gmail", "sent failed: " + Logs.describe(failure))
                    _state.update {
                        it.copy(loading = false, error = if (it.sent.isEmpty()) fail(failure, "sent") else null)
                    }
                }
        }
    }

    /** Asks once for the full-mail scope the IMAP push needs, separate from sign-in. */
    private fun requestMailScope(force: Boolean = false) {
        if (!settings.pushEnabled) return
        if (settings.imapScopePrompted && !force) return
        if (scopeRequestRunning) return
        scopeRequestRunning = true
        safeLaunch {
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
        val pageToken = when (current.screen) {
            Screen.SENT -> current.sentNext
            Screen.TRASH -> current.trashNext
            Screen.ARCHIVE -> current.archiveNext
            Screen.SPAM -> current.spamNext
            else -> current.inboxNext
        }
        if (pageToken.isNullOrBlank()) return
        safeLaunch {
            _state.update { it.copy(loadingMore = true) }
            val screen = current.screen
            val result = runCatching {
                when (screen) {
                    Screen.SENT -> repository.sent(pageToken)
                    Screen.TRASH -> repository.trashList(pageToken)
                    Screen.ARCHIVE -> repository.archiveList(pageToken)
                    Screen.SPAM -> repository.spamList(pageToken)
                    else -> repository.inbox(pageToken)
                }
            }
            result.onSuccess { page ->
                _state.update {
                    when (screen) {
                        Screen.SENT -> it.copy(sent = (it.sent + page.items).distinctBy { row -> row.id }, sentNext = page.next, loadingMore = false)
                        Screen.TRASH -> it.copy(trash = (it.trash + page.items).distinctBy { row -> row.id }, trashNext = page.next, loadingMore = false)
                        Screen.ARCHIVE -> it.copy(archive = (it.archive + page.items).distinctBy { row -> row.id }, archiveNext = page.next, loadingMore = false)
                        Screen.SPAM -> it.copy(spam = (it.spam + page.items).distinctBy { row -> row.id }, spamNext = page.next, loadingMore = false)
                        else -> it.copy(inbox = (it.inbox + page.items).distinctBy { row -> row.id }, inboxNext = page.next, loadingMore = false)
                    }
                }
            }.onFailure { failure ->
                _state.update { it.copy(loadingMore = false, error = fail(failure, "more")) }
            }
        }
    }

    /** Long-press on a message starts selection with that message picked. */
    fun startSelection(id: String) {
        _state.update { it.copy(selectionMode = true, selected = setOf(id)) }
    }

    fun exitSelection() {
        _state.update { it.copy(selectionMode = false, selected = emptySet()) }
    }

    fun toggleSelected(id: String) {
        _state.update {
            val next = if (it.selected.contains(id)) it.selected - id else it.selected + id
            it.copy(selected = next)
        }
    }

    /** Select all, then the same button clears everything and leaves selection mode. */
    fun toggleSelectAll() {
        _state.update { state ->
            val rows = rowsOf(state)
            val all = rows.map { it.id }.toSet()
            // clearing keeps selection mode on: the boxes stay, the bar stays, only the count drops
            when {
                all.isEmpty() -> state.copy(selectionMode = false, selected = emptySet())
                state.selected.containsAll(all) -> state.copy(selectionMode = true, selected = emptySet())
                else -> state.copy(selectionMode = true, selected = all)
            }
        }
    }

    fun allSelected(): Boolean {
        val state = _state.value
        val all = rowsOf(state).map { it.id }.toSet()
        return all.isNotEmpty() && state.selected.containsAll(all)
    }

    private fun rowsOf(state: UiState): List<MailItem> = when (state.screen) {
        Screen.SENT -> state.sent
        Screen.TRASH -> state.trash
        Screen.ARCHIVE -> state.archive
        Screen.SPAM -> state.spam
        else -> state.inbox
    }

    fun selectAll() {
        _state.update { state ->
            val rows = when (state.screen) {
                Screen.SENT -> state.sent
                Screen.TRASH -> state.trash
                Screen.ARCHIVE -> state.archive
                Screen.SPAM -> state.spam
                else -> state.inbox
            }
            state.copy(selected = rows.map { it.id }.toSet())
        }
    }

    private fun mapRows(change: (List<MailItem>) -> List<MailItem>) {
        _state.update {
            it.copy(
                inbox = change(it.inbox),
                sent = change(it.sent),
                trash = change(it.trash),
                archive = change(it.archive),
                spam = change(it.spam)
            )
        }
    }

    private fun removeRows(ids: Set<String>) {
        mapRows { rows -> rows.filterNot { it.id in ids } }
    }

    private fun setUnread(id: String, unread: Boolean) {
        mapRows { rows -> rows.map { if (it.id == id) it.copy(unread = unread) else it } }
    }

    private fun bulk(noticeId: Int?, removes: Boolean, action: suspend (String) -> Result<Unit>) {
        val state = _state.value
        val ids = state.selected.toList()
        if (ids.isEmpty()) return
        val touched = currentRows(state).filter { it.id in ids }
        finishSelection()
        // the screen answers the press immediately; the network is not in the way
        if (removes) removeRows(ids.toSet()) else ids.forEach { setUnread(it, false) }
        _state.update { it.copy(busy = true) }
        safeLaunch {
            val failed = ArrayList<MailItem>()
            var failure: Throwable? = null
            for (id in ids) {
                val result = action(id)
                if (result.isFailure) {
                    failure = result.exceptionOrNull() ?: failure
                    touched.firstOrNull { it.id == id }?.let { failed.add(it) }
                }
            }
            if (failed.isNotEmpty()) {
                restoreRows(failed)
                if (!removes) failed.forEach { setUnread(it.id, it.unread) }
                refresh()
            }
            _state.update {
                it.copy(
                    busy = false,
                    notice = if (failed.isEmpty()) noticeId?.let { res -> string(res) } else null,
                    error = if (failed.isNotEmpty() && failure != null) fail(failure) else it.error
                )
            }
        }
    }

    private fun currentRows(state: UiState): List<MailItem> = when (state.screen) {
        Screen.SENT -> state.sent
        Screen.TRASH -> state.trash
        Screen.ARCHIVE -> state.archive
        Screen.SPAM -> state.spam
        else -> state.inbox
    }

    /** Puts rows the server refused back where they were, newest first. */
    private fun restoreRows(items: List<MailItem>) {
        if (items.isEmpty()) return
        _state.update { state ->
            val merged = { list: List<MailItem> ->
                (items + list).distinctBy { row -> row.id }.sortedByDescending { row -> row.dateMs }
            }
            when (state.screen) {
                Screen.SENT -> state.copy(sent = merged(state.sent))
                Screen.TRASH -> state.copy(trash = merged(state.trash))
                Screen.ARCHIVE -> state.copy(archive = merged(state.archive))
                Screen.SPAM -> state.copy(spam = merged(state.spam))
                else -> state.copy(inbox = merged(state.inbox))
            }
        }
    }

    private fun finishSelection() {
        _state.update { it.copy(selectionMode = false, selected = emptySet()) }
    }

    fun spamSelected() = bulk(R.string.spam_action, true) { repository.spam(it) }

    fun archiveSelected() = bulk(R.string.archive, true) { repository.archive(it) }

    /** In the trash the same button means delete for good, not trash again. */
    fun deleteSelected() = if (_state.value.screen == Screen.TRASH) {
        bulk(R.string.delete_forever, true) { repository.deleteForever(it) }
    } else {
        bulk(R.string.delete, true) { repository.trash(it) }
    }

    fun trashSelected() = deleteSelected()

    fun markReadSelected() = bulk(null, false) { repository.markRead(it, true) }

    fun open(id: String) {
        if (id.isBlank()) return
        val list = when (_state.value.screen) {
            Screen.SENT -> Screen.SENT
            Screen.TRASH -> Screen.TRASH
            Screen.ARCHIVE -> Screen.ARCHIVE
            Screen.SPAM -> Screen.SPAM
            else -> Screen.INBOX
        }
        _state.update {
            it.copy(screen = Screen.DETAIL, listScreen = list, detail = null, detailLoading = true, error = null)
        }
        safeLaunch {
            runCatching { repository.message(id) }
                .onSuccess { detail ->
                    _state.update { it.copy(detail = detail, detailLoading = false) }
                    if (detail.item.unread) repository.markRead(id, true).onSuccess { setUnread(id, false) }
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
                composeTo = if (detail.item.fromAddress.equals(it.email, ignoreCase = true)) detail.to
                else detail.item.fromAddress,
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
        if (current.sending) return
        _state.update { it.copy(sending = true, error = null) }
        safeLaunch {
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

    fun archiveCurrent() = actOnCurrent("archive") { id -> repository.archive(id) }

    /** Leaves the message screen at once, then tells the server. */
    private fun actOnCurrent(label: String, action: suspend (String) -> Result<Unit>) {
        val state = _state.value
        val item = state.detail?.item ?: return
        _state.update { it.copy(screen = it.listScreen, detail = null, busy = true) }
        removeRows(setOf(item.id))
        safeLaunch {
            action(item.id)
                .onSuccess {
                    _state.update { it.copy(busy = false, notice = string(R.string.archive)) }
                }
                .onFailure { failure ->
                    restoreRows(listOf(item))
                    _state.update { it.copy(busy = false, error = fail(failure, label)) }
                }
        }
    }

    fun trashCurrent() = actOnCurrent("trash") { id -> repository.trash(id) }

    fun restoreCurrent() = actOnCurrent("restore") { id -> repository.restore(id) }

    fun deleteForeverCurrent() = actOnCurrent("delete") { id -> repository.deleteForever(id) }

    fun markUnreadCurrent() {
        val id = _state.value.detail?.item?.id ?: return
        safeLaunch {
            repository.markRead(id, false)
                .onSuccess {
                    setUnread(id, true)
                    _state.update { it.copy(screen = it.listScreen, detail = null) }
                }
                .onFailure { failure -> _state.update { it.copy(error = fail(failure, "unread")) } }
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
        if (settings.pushEnabled) PushService.start(getApplication())
    }

    fun setTheme(mode: Int) {
        settings.themeMode = mode
        _state.update { it.copy(themeMode = mode) }
    }

    fun setLanguage(mode: Int) {
        if (settings.language == mode) return
        settings.language = mode
        _state.update { it.copy(language = mode, recreate = true) }
    }

    fun recreateHandled() {
        _state.update { it.copy(recreate = false) }
    }

    fun signOut() {
        val context = getApplication<Application>()
        PushService.stop(context)
        auth.signOut {
            settings.clearAccount()
            repository.invalidateToken()
            Logs.add("auth", "signed out")
            safeLaunch {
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
