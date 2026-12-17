package com.fellipecorreia.carlog

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.fellipecorreia.carlog.ui.AppNavHost
import com.fellipecorreia.carlog.ui.Destination
import com.fellipecorreia.carlog.ui.theme.CarLogTheme
import com.fellipecorreia.carlog.work.Notifications
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    /** Para onde ir ao abrir por uma notificação. */
    private val destination = MutableStateFlow<Destination?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Recriada (ex.: girou a tela): a navegação já está onde deveria.
        if (savedInstanceState == null) destination.value = destinationOf(intent)
        setContent {
            CarLogTheme {
                AppNavHost(destination)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        destinationOf(intent)?.let { destination.value = it }
    }

    private fun destinationOf(intent: Intent?): Destination? = when {
        intent == null -> null
        intent.getBooleanExtra(Notifications.EXTRA_OPEN_SETTINGS, false) -> Destination.Settings
        intent.hasExtra(Notifications.EXTRA_VEHICLE_ID) ->
            Destination.Vehicle(intent.getLongExtra(Notifications.EXTRA_VEHICLE_ID, 0))
        else -> null
    }
}
