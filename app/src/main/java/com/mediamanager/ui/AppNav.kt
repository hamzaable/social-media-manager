package com.mediamanager.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.mediamanager.ui.screens.AccountEditScreen
import com.mediamanager.ui.screens.AccountsScreen
import com.mediamanager.ui.screens.AttemptDetailScreen
import com.mediamanager.ui.screens.BucketDetailScreen
import com.mediamanager.ui.screens.BucketsScreen
import com.mediamanager.ui.screens.HomeScreen
import com.mediamanager.ui.screens.LogScreen
import com.mediamanager.ui.screens.SettingsScreen
import com.mediamanager.ui.screens.SetupScreen
import com.mediamanager.ui.screens.SummaryScreen
import com.mediamanager.ui.screens.VideoEditScreen

private data class Tab(val route: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val tabs = listOf(
    Tab("home", "Home", Icons.Filled.Home),
    Tab("buckets", "Buckets", Icons.Filled.Star),
    Tab("accounts", "Accounts", Icons.Filled.Person),
    Tab("log", "Log", Icons.AutoMirrored.Filled.List),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNav(nav: NavHostController, startRoute: String?) {
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route
    LaunchedEffect(startRoute) {
        if (startRoute != null && startRoute != "home") nav.navigate(startRoute)
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(titleFor(current)) },
                actions = {
                    IconButton(onClick = { nav.navigate("settings") }) { Icon(Icons.Filled.Settings, "Settings") }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEach { t ->
                    NavigationBarItem(
                        selected = current == t.route,
                        onClick = {
                            nav.navigate(t.route) {
                                popUpTo("home") { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(t.icon, t.label) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(padding)) {
            composable("home") { HomeScreen(nav) }
            composable("setup") { SetupScreen() }
            composable("buckets") { BucketsScreen(nav) }
            composable("bucket/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                BucketDetailScreen(nav, it.arguments!!.getLong("id"))
            }
            composable("video/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                VideoEditScreen(nav, it.arguments!!.getLong("id"))
            }
            composable("accounts") { AccountsScreen(nav) }
            composable("account/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                AccountEditScreen(nav, it.arguments!!.getLong("id"))
            }
            composable("log") { LogScreen(nav) }
            composable("attempt/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                AttemptDetailScreen(it.arguments!!.getLong("id"))
            }
            composable("summary") { SummaryScreen() }
            composable("settings") { SettingsScreen() }
        }
    }
}

private fun titleFor(route: String?): String = when {
    route == null || route == "home" -> "TikTok Manager"
    route == "setup" -> "Setup"
    route == "buckets" -> "Buckets"
    route.startsWith("bucket/") -> "Bucket"
    route.startsWith("video/") -> "Video"
    route == "accounts" -> "Accounts"
    route.startsWith("account/") -> "Account"
    route == "log" -> "Log"
    route.startsWith("attempt/") -> "Attempt"
    route == "summary" -> "Summary"
    route == "settings" -> "Settings"
    else -> "TikTok Manager"
}
