package com.spotwear.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.remote.interactions.RemoteActivityHelper
import com.spotwear.app.ui.navigation.SpotWearApp
import com.spotwear.app.viewmodel.SpotWearViewModel
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {

    private val viewModel: SpotWearViewModel by viewModels {
        val app = application as SpotWearApplication
        SpotWearViewModel.Factory(
            repository = app.repository,
            pkceAuth = app.pkceAuth,
            tokenStore = app.tokenStore,
            localAudioEngine = app.watchAudioEngine,
            fallbackAudioPlayer = app.fallbackAudioPlayer
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        actionBar?.hide()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        handleIntent(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            SpotWearApp(
                uiState = uiState,
                viewModel = viewModel,
                onLaunchExternalAuth = ::launchAuthOnCompanionOrBrowser
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "spotwear" && data.host == "callback") {
            val accessToken = data.getQueryParameter("access_token")
            val refreshToken = data.getQueryParameter("refresh_token")
            val expiresIn = data.getQueryParameter("expires_in")?.toLongOrNull() ?: 3600L
            val audioAccessToken = data.getQueryParameter("audio_access_token")
            val audioRefreshToken = data.getQueryParameter("audio_refresh_token")
            val audioExpiresIn = data.getQueryParameter("audio_expires_in")?.toLongOrNull() ?: expiresIn
            val audioClientId = data.getQueryParameter("audio_client_id")
            val code = data.getQueryParameter("code")
            val state = data.getQueryParameter("state")
            val error = data.getQueryParameter("error")
            val overrideClientId = data.getQueryParameter("client_id")
            val overrideVerifier = data.getQueryParameter("verifier")
            val overrideRedirectUri = data.getQueryParameter("redirect_uri")
            Log.i(
                "SpotWearAuth",
                "Callback received: hasAccessToken=${!accessToken.isNullOrBlank()} hasRefresh=${!refreshToken.isNullOrBlank()} hasAudioAccessToken=${!audioAccessToken.isNullOrBlank()} hasAudioRefresh=${!audioRefreshToken.isNullOrBlank()} hasCode=${!code.isNullOrBlank()} hasError=${!error.isNullOrBlank()}"
            )
            if (!accessToken.isNullOrBlank()) {
                viewModel.importTokensDirectly(
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    expiresInSeconds = expiresIn,
                    clientId = overrideClientId,
                    audioAccessToken = audioAccessToken,
                    audioRefreshToken = audioRefreshToken,
                    audioExpiresInSeconds = audioExpiresIn,
                    audioClientId = audioClientId
                )
            } else {
                viewModel.handleAuthCallback(
                    code = code,
                    state = state,
                    error = error,
                    overrideClientId = overrideClientId,
                    overrideVerifier = overrideVerifier,
                    overrideRedirectUri = overrideRedirectUri
                )
            }
        }
    }

    private fun launchAuthOnCompanionOrBrowser(url: String) {
        val authIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val helper = RemoteActivityHelper(this, Executors.newSingleThreadExecutor())
        runCatching {
            helper.startRemoteActivity(authIntent)
            viewModel.showBanner("请在配对手机浏览器完成 Spotify 授权")
        }.onFailure {
            runCatching {
                startActivity(authIntent)
            }.onFailure {
                viewModel.showBanner("未检测到手机或本地浏览器")
            }
        }
    }
}
