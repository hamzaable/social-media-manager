package com.mediamanager.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.navigation.compose.rememberNavController
import com.mediamanager.MediaManagerApp
import com.mediamanager.ui.theme.MediaManagerTheme

class MainActivity : ComponentActivity() {

    private val startRoute = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        startRoute.value = intent.getStringExtra(EXTRA_ROUTE)
        val app = application as MediaManagerApp
        setContent {
            MediaManagerTheme {
                CompositionLocalProvider(LocalContainer provides app.container, LocalApp provides app) {
                    AppNav(rememberNavController(), startRoute.value)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        startRoute.value = intent.getStringExtra(EXTRA_ROUTE)
    }

    companion object {
        const val EXTRA_ROUTE = "route"
        const val ROUTE_HOME = "home"
        const val ROUTE_SUMMARY = "summary"
    }
}
