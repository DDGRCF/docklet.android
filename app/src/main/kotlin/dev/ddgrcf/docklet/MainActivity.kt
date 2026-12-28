package dev.ddgrcf.docklet

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import dev.ddgrcf.docklet.core.relay.RelaySocketManager
import dev.ddgrcf.docklet.nav.DockletNavHost
import dev.ddgrcf.docklet.service.LivePromotion
import dev.ddgrcf.docklet.ui.theme.DockletTheme
import dev.ddgrcf.docklet.ui.theme.ThemeMode
import dev.ddgrcf.docklet.vm.AuthViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var socketManagerProvider: dagger.Lazy<RelaySocketManager>

    private val authViewModel: AuthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleOAuthIntent(intent)
        handleNavIntent(intent)
        setContent {
            val modeKey by authViewModel.themeMode.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (ThemeMode.fromKey(modeKey)) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }

            LaunchedEffect(darkTheme) {
                if (darkTheme) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
                    )
                }
            }

            DockletTheme(darkTheme = darkTheme) {
                DockletNavHost(authViewModel = authViewModel)
                dev.ddgrcf.docklet.ui.AppUpdateDialog()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        dev.ddgrcf.docklet.ui.AppUpdates.check(applicationContext)
        dev.ddgrcf.docklet.nav.ActiveSessionTracker.appForeground = true
        lifecycleScope.launch(Dispatchers.IO) {
            socketManagerProvider.get().onAppForeground()
            LivePromotion.refresh(applicationContext)
        }
    }

    override fun onPause() {
        dev.ddgrcf.docklet.nav.ActiveSessionTracker.appForeground = false
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleOAuthIntent(intent)
        handleNavIntent(intent)
    }

    private fun handleOAuthIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == BuildConfig.AUTH_SCHEME && uri.host == "auth" && uri.path == "/callback") {
            val code = uri.getQueryParameter("code")
            if (!code.isNullOrBlank()) {
                authViewModel.handleOAuthCallback(code)
            }
        }
    }

    private fun handleNavIntent(intent: Intent?) {
        val bridgeId = intent?.getStringExtra(EXTRA_NAV_BRIDGE_ID).orEmpty()
        val sid = intent?.getStringExtra(EXTRA_NAV_SESSION_ID).orEmpty()
        if (bridgeId.isNotBlank() && sid.isNotBlank()) {
            dev.ddgrcf.docklet.nav.PendingNavIntents.requestSession(bridgeId, sid)
            // Consume the extras so a later configuration-change recreate does not
            // re-trigger the same navigation.
            intent?.removeExtra(EXTRA_NAV_BRIDGE_ID)
            intent?.removeExtra(EXTRA_NAV_SESSION_ID)
        }
    }

    companion object {
        const val EXTRA_NAV_BRIDGE_ID = "dev.ddgrcf.docklet.extra.NAV_BRIDGE_ID"
        const val EXTRA_NAV_SESSION_ID = "dev.ddgrcf.docklet.extra.NAV_SESSION_ID"
    }
}
