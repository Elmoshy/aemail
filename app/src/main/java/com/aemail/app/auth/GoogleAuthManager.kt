package com.aemail.app.auth

import android.accounts.Account
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AuthException(message: String, val consent: Intent? = null) : Exception(message)

class GoogleAuthManager(private val context: Context) {

    private val gmailScope = Scope(SCOPE_GMAIL_MODIFY)
    private val mailScope = Scope(SCOPE_MAIL_FULL)

    private val options: GoogleSignInOptions = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
        .requestEmail()
        .requestScopes(gmailScope, mailScope)
        .build()

    private val client: GoogleSignInClient = GoogleSignIn.getClient(context, options)

    fun signInIntent(): Intent = client.signInIntent

    fun rawAccount(): GoogleSignInAccount? = GoogleSignIn.getLastSignedInAccount(context)

    fun account(): GoogleSignInAccount? {
        val acc = rawAccount() ?: return null
        return if (GoogleSignIn.hasPermissions(acc, gmailScope, mailScope)) acc else null
    }

    fun hasMailScope(): Boolean {
        val acc = rawAccount() ?: return false
        return GoogleSignIn.hasPermissions(acc, mailScope)
    }

    /** Signed in before, but the full-mail scope the IMAP push needs was never granted. */
    fun needsMailScope(): Boolean = rawAccount() != null && !hasMailScope()

    fun email(): String? = account()?.email

    suspend fun gmailToken(): String = token(SCOPE_GMAIL_MODIFY)

    suspend fun imapToken(): String = token(SCOPE_MAIL_FULL)

    suspend fun token(scope: String): String = withContext(Dispatchers.IO) {
        val acc = account() ?: throw AuthException("not signed in")
        val mail = acc.email ?: throw AuthException("account has no email")
        try {
            GoogleAuthUtil.getToken(context, Account(mail, "com.google"), "oauth2:$scope")
        } catch (e: UserRecoverableAuthException) {
            throw AuthException("permission required", e.intent)
        } catch (e: Exception) {
            throw AuthException(e.localizedMessage ?: "token request failed")
        }
    }

    suspend fun invalidate(token: String) = withContext(Dispatchers.IO) {
        runCatching { GoogleAuthUtil.clearToken(context, token) }
        Unit
    }

    fun signOut(onDone: () -> Unit) {
        client.signOut().addOnCompleteListener { onDone() }
    }

    companion object {
        const val SCOPE_GMAIL_MODIFY = "https://www.googleapis.com/auth/gmail.modify"
        const val SCOPE_MAIL_FULL = "https://mail.google.com/"
    }
}
