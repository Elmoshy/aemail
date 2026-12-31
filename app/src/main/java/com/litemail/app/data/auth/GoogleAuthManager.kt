package com.litemail.app.data.auth

import android.accounts.Account
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 1-click Google OAuth2 sign-in (like Checker Plus for Gmail — no password entry).
 * Requests gmail.modify so the app can read, send, mark read, archive, and trash.
 */
class GoogleAuthManager(private val context: Context) {

    private val gmailScope = Scope(GMAIL_MODIFY_SCOPE)

    private val signInOptions = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
        .requestEmail()
        .requestScopes(gmailScope)
        .build()

    private val client: GoogleSignInClient = GoogleSignIn.getClient(context, signInOptions)

    fun getSignInIntent(): Intent = client.signInIntent

    fun getSignedInAccount(): GoogleSignInAccount? {
        val account = GoogleSignIn.getLastSignedInAccount(context) ?: return null
        return if (GoogleSignIn.hasPermissions(account, gmailScope)) account else null
    }

    suspend fun getAccessToken(): String? = withContext(Dispatchers.IO) {
        val account = getSignedInAccount() ?: return@withContext null
        val email = account.email ?: return@withContext null
        val googleAccount = Account(email, "com.google")
        val scopeStr = "oauth2:$GMAIL_MODIFY_SCOPE"
        runCatching {
            GoogleAuthUtil.getToken(context, googleAccount, scopeStr)
        }.getOrNull()
    }

    suspend fun invalidateToken(token: String) = withContext(Dispatchers.IO) {
        runCatching { GoogleAuthUtil.clearToken(context, token) }
    }

    fun signOut(onComplete: () -> Unit) {
        client.signOut().addOnCompleteListener { onComplete() }
    }

    companion object {
        const val GMAIL_MODIFY_SCOPE = "https://www.googleapis.com/auth/gmail.modify"
    }
}
