package com.litemail.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.litemail.app.data.auth.GoogleAuthManager
import com.litemail.app.data.local.LiteMailDatabase
import com.litemail.app.data.model.EmailMessage
import com.litemail.app.data.remote.GmailApiService
import com.litemail.app.data.remote.GmailRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MailUiState(
    val isSignedIn: Boolean = false,
    val accountEmail: String? = null,
    val messages: List<EmailMessage> = emptyList(),
    val selectedMessage: EmailMessage? = null,
    val isRefreshing: Boolean = false,
    val searchQuery: String = "",
    val error: String? = null,
    val toastMessage: String? = null
)

class MailViewModel(application: Application) : AndroidViewModel(application) {

    val authManager = GoogleAuthManager(application)
    private val db = LiteMailDatabase.getInstance(application)
    private val repository = GmailRepository(authManager, GmailApiService.create(), db.emailDao())

    private val _uiState = MutableStateFlow(MailUiState())
    val uiState: StateFlow<MailUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeInbox().collect { cached ->
                _uiState.update { it.copy(messages = cached) }
            }
        }
        checkExistingSession()
    }

    fun checkExistingSession() {
        val account = authManager.getSignedInAccount()
        if (account != null) {
            _uiState.update { it.copy(isSignedIn = true, accountEmail = account.email) }
            refresh()
        } else {
            _uiState.update { it.copy(isSignedIn = false, accountEmail = null) }
        }
    }

    fun onSignInSuccess(email: String?) {
        _uiState.update { it.copy(isSignedIn = true, accountEmail = email, error = null) }
        refresh()
    }

    fun onSignInError(message: String) {
        _uiState.update { it.copy(error = message) }
    }

    fun refresh(query: String? = _uiState.value.searchQuery) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, error = null) }
            val result = repository.refreshInbox(maxResults = 30, query = query)
            _uiState.update { state ->
                state.copy(
                    isRefreshing = false,
                    error = result.exceptionOrNull()?.localizedMessage
                )
            }
        }
    }

    fun updateSearchQuery(q: String) {
        _uiState.update { it.copy(searchQuery = q) }
    }

    fun openMessage(message: EmailMessage) {
        _uiState.update { it.copy(selectedMessage = message) }
        if (message.isUnread) {
            viewModelScope.launch {
                repository.markRead(message.id, read = true)
            }
        }
    }

    fun openMessageById(id: String) {
        viewModelScope.launch {
            val found = repository.getMessageById(id)
            if (found != null) {
                openMessage(found)
            }
        }
    }

    fun closeMessage() {
        _uiState.update { it.copy(selectedMessage = null) }
    }

    fun toggleRead(message: EmailMessage) {
        viewModelScope.launch {
            repository.markRead(message.id, read = message.isUnread)
        }
    }

    fun archive(message: EmailMessage) {
        viewModelScope.launch {
            repository.archive(message.id)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            selectedMessage = if (it.selectedMessage?.id == message.id) null else it.selectedMessage,
                            toastMessage = "Archived"
                        )
                    }
                }
                .onFailure { e -> _uiState.update { it.copy(error = e.localizedMessage) } }
        }
    }

    fun trash(message: EmailMessage) {
        viewModelScope.launch {
            repository.trash(message.id)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            selectedMessage = if (it.selectedMessage?.id == message.id) null else it.selectedMessage,
                            toastMessage = "Moved to Trash"
                        )
                    }
                }
                .onFailure { e -> _uiState.update { it.copy(error = e.localizedMessage) } }
        }
    }

    fun sendEmail(to: String, subject: String, body: String, threadId: String? = null) {
        viewModelScope.launch {
            repository.sendEmail(to.trim(), subject.trim(), body, threadId)
                .onSuccess {
                    _uiState.update { it.copy(toastMessage = "Sent") }
                    refresh()
                }
                .onFailure { e -> _uiState.update { it.copy(error = e.localizedMessage) } }
        }
    }

    fun signOut() {
        authManager.signOut {
            viewModelScope.launch {
                repository.clearLocalCache()
                _uiState.value = MailUiState(isSignedIn = false)
            }
        }
    }

    fun clearBanner() {
        _uiState.update { it.copy(error = null, toastMessage = null) }
    }
}
