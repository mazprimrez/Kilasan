package com.onedayonesecond

import com.onedayonesecond.ui.settings.HealthRationale

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.media3.common.util.UnstableApi
import com.onedayonesecond.ui.nav.AppNavHost
import com.onedayonesecond.ui.theme.OneDayTheme
import kotlinx.coroutines.launch

@UnstableApi
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is light only for now, so the system bars always get dark icons,
        // whatever the phone's own dark-mode setting is.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val rationale = isHealthRationale(intent)
        setContent {
            OneDayTheme {
                if (rationale) HealthRationale(onClose = ::finish) else AppNavHost()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Workouts written by Health Sync since the app was last open. Does nothing
        // unless Health Connect is switched on, and at most every 15 minutes.
        val container = (application as OneDayApp).container
        container.appScope.launch { container.healthSync.syncIfDue() }
        // Phone use, weather and speech pace for the last days, at most every few hours.
        container.appScope.launch { runCatching { container.phoneSignals.refreshIfDue() } }
    }

    companion object {
        /** Health Connect's "Why does Kilasan want this?": the intent the page shows the explanation for. */
        fun isHealthRationale(intent: Intent?): Boolean =
            intent?.action == "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE" ||
                intent?.action == Intent.ACTION_VIEW_PERMISSION_USAGE
    }
}
