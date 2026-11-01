package com.emmy.spendingtracker.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.emmy.spendingtracker.ui.screens.AccountsScreen
import com.emmy.spendingtracker.ui.screens.CategoriesScreen
import com.emmy.spendingtracker.ui.screens.HomeScreen
import com.emmy.spendingtracker.ui.screens.ReportsScreen
import com.emmy.spendingtracker.ui.screens.SettingsScreen
import com.emmy.spendingtracker.ui.screens.TransactionEditScreen
import com.emmy.spendingtracker.ui.theme.AppColors

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Home", Icons.Filled.Home),
    Tab("accounts", "Accounts", Icons.Filled.AccountBalanceWallet),
    Tab("categories", "Categories", Icons.Filled.GridView),
    Tab("reports", "Reports", Icons.Filled.BarChart),
)

val smsPermissions: Array<String> = buildList {
    add(Manifest.permission.RECEIVE_SMS)
    add(Manifest.permission.READ_SMS)
    add(Manifest.permission.READ_PHONE_STATE)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()

@Composable
fun AppRoot(vm: MainViewModel = viewModel()) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.catchUp(quiet = false)
    }

    LaunchedEffect(Unit) {
        if (!vm.hasSmsPermission() || !vm.hasPhonePermission()) permissionLauncher.launch(smsPermissions)
    }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    // Each time the app is opened, pick up any M-Money SMS the background receiver may have missed.
    LifecycleResumeEffect(Unit) {
        vm.catchUp()
        vm.resumePcShare()
        vm.refreshSheetStatus()
        onPauseOrDispose { }
    }

    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val showBottomBar = tabs.any { it.route == route }

    fun openTab(r: String) = nav.navigate(r) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    Scaffold(
        containerColor = AppColors.Bg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = AppColors.NavBar) {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = route == t.route,
                            onClick = { openTab(t.route) },
                            icon = { Icon(t.icon, null) },
                            label = { Text(t.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color.White,
                                selectedTextColor = Color.White,
                                indicatorColor = Color(0xFF1F3A55),
                                unselectedIconColor = AppColors.Muted,
                                unselectedTextColor = AppColors.Muted,
                            )
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            val openTx: (Long) -> Unit = { nav.navigate("tx/$it") }
            composable("home") {
                HomeScreen(vm, onOpenTx = openTx, onAdd = { nav.navigate("tx/0") }, onMenu = { nav.navigate("settings") })
            }
            composable("accounts") { AccountsScreen(vm, onMenu = { nav.navigate("settings") }, onAddTx = { nav.navigate("tx/0") }) }
            composable("categories") { CategoriesScreen(vm, onMenu = { nav.navigate("settings") }) }
            composable("reports") { ReportsScreen(vm, onMenu = { nav.navigate("settings") }, onOpenTx = openTx) }
            composable("tx/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                TransactionEditScreen(vm, id = e.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
            }
            composable("settings") {
                SettingsScreen(vm, onRequestPermissions = { permissionLauncher.launch(smsPermissions) }, onBack = { nav.popBackStack() })
            }
        }
    }
}
