package com.aemail.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import com.aemail.app.ui.AEMailTheme
import com.aemail.app.ui.AppRoot
import com.aemail.app.ui.CrashReportScreen
import com.aemail.app.settings.Settings
import com.aemail.app.ui.MailViewModel

class MainActivity : ComponentActivity() {

    private val vm: MailViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        val wrapped = runCatching { LocaleUtil.wrap(newBase) }.getOrDefault(newBase)
        super.attachBaseContext(wrapped)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)

        val lastCrash = Settings(this).lastCrash
        if (!lastCrash.isNullOrBlank()) {
            setContent {
                AEMailTheme(mode = Settings(this).themeMode) {
                    CrashReportScreen(lastCrash) {
                        Settings(this).lastCrash = null
                        recreate()
                    }
                }
            }
            return
        }

        setContent {
            val state by vm.state.collectAsState()

            val signInLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                try {
                    val account = task.getResult(ApiException::class.java)
                    vm.onSignInResult(account.email)
                } catch (e: ApiException) {
                    vm.onSignInFailed(e.localizedMessage)
                } catch (e: Throwable) {
                    vm.onSignInFailed(com.aemail.app.mail.Logs.describe(e))
                }
            }

            val notificationsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { }

            val consentLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                vm.onConsentResult(result.resultCode == RESULT_OK)
            }

            LaunchedEffect(state.consent) {
                val intent = state.consent
                if (intent != null) {
                    runCatching { consentLauncher.launch(intent) }
                    vm.consentHandled()
                }
            }

            val darkTheme = when (state.themeMode) {
                Settings.THEME_LIGHT -> false
                Settings.THEME_DARK -> true
                else -> isSystemInDarkTheme()
            }
            LaunchedEffect(darkTheme) {
                val transparent = android.graphics.Color.TRANSPARENT
                val style = if (darkTheme) {
                    SystemBarStyle.dark(transparent)
                } else {
                    SystemBarStyle.light(transparent, transparent)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            LaunchedEffect(state.recreate) {
                if (state.recreate) {
                    vm.recreateHandled()
                    recreate()
                }
            }

            LaunchedEffect(state.signedIn) {
                if (state.signedIn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            AEMailTheme(mode = state.themeMode) {
                AppRoot(
                    vm = vm,
                    onSignIn = {
                        vm.markSigningIn()
                        runCatching { signInLauncher.launch(vm.signInIntent()) }
                            .onFailure { vm.onSignInFailed(it.localizedMessage) }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val id = intent?.getStringExtra(EXTRA_MESSAGE_ID)
        if (!id.isNullOrBlank()) {
            intent.removeExtra(EXTRA_MESSAGE_ID)
            vm.openById(id)
        }
    }

    companion object {
        const val EXTRA_MESSAGE_ID = "extra_message_id"
    }
}
