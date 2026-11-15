package org.abdat.syncboard

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import org.abdat.syncboard.app.DeepLinkInbox
import org.abdat.syncboard.app.PlatformServices
import org.abdat.syncboard.discovery.data.NsdMdnsPlatform
import org.abdat.syncboard.hosting.AndroidHostingKeepAlive
import org.abdat.syncboard.storage.DatabaseDriverFactory

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // First: shows the branded splash, then switches to Theme.SyncBoard (app-branding spec).
        installSplashScreen()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        // A restored activity already handled its launch link.
        if (savedInstanceState == null) deliverLink(intent)

        val platform = PlatformServices(NsdMdnsPlatform(applicationContext), AndroidHostingKeepAlive(applicationContext))
        setContent {
            App(DatabaseDriverFactory(applicationContext), platform)
        }
    }

    /** `singleTask`: a link opened while the app runs arrives here, in the same instance (join-link spec). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        deliverLink(intent)
    }

    private fun deliverLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (intent.action == Intent.ACTION_VIEW && data.scheme.equals("syncboard", ignoreCase = true)) {
            DeepLinkInbox.deliver(data.toString())
        }
    }
}
