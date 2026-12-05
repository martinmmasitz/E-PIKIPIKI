package com.example

import android.Manifest
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.CockpitViewModel
import com.example.ui.screens.BatteryDetailScreen
import com.example.ui.screens.CockpitScreen
import com.example.ui.screens.DeviceScanSheet
import com.example.ui.screens.MapWeatherScreen
import com.example.ui.theme.CockpitBackground
import com.example.ui.theme.CockpitCyan
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.CockpitSurfaceElevated
import com.example.ui.theme.CockpitTextPrimary
import com.example.ui.theme.CockpitTextSecondary
import com.example.ui.theme.EpikipikiTheme
import kotlinx.serialization.Serializable

@Serializable
object CockpitRoute

@Serializable
object BatteryRoute

@Serializable
object MapWeatherRoute

private data class CockpitTab<T : Any>(
    val route: T,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            EpikipikiTheme {
                EpikipikiApp()
            }
        }
    }
}

@Composable
fun EpikipikiApp(
    viewModel: CockpitViewModel = viewModel()
) {
    val state by viewModel.telemetryState.collectAsStateWithLifecycle()
    val isScanSheetVisible by viewModel.isScanSheetVisible.collectAsStateWithLifecycle()
    val mosfetDialogState by viewModel.mosfetDialogState.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onPermissionsUpdated()
    }

    fun requestRidePermissions() {
        val perms = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        permissionLauncher.launch(perms)
    }

    LaunchedEffect(Unit) {
        if (!state.hasLocationPermission) {
            requestRidePermissions()
        }
    }

    val tabs = listOf(
        CockpitTab(
            route = CockpitRoute,
            labelRes = R.string.nav_cockpit,
            selectedIcon = Icons.Filled.Speed,
            unselectedIcon = Icons.Outlined.Speed,
            testTag = "nav_tab_cockpit"
        ),
        CockpitTab(
            route = BatteryRoute,
            labelRes = R.string.nav_battery,
            selectedIcon = Icons.Filled.BatteryChargingFull,
            unselectedIcon = Icons.Outlined.BatteryChargingFull,
            testTag = "nav_tab_battery"
        ),
        CockpitTab(
            route = MapWeatherRoute,
            labelRes = R.string.nav_map,
            selectedIcon = Icons.Filled.Map,
            unselectedIcon = Icons.Outlined.Map,
            testTag = "nav_tab_map"
        )
    )

    fun navigateToTab(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(CockpitBackground)
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = CockpitBackground,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = CockpitSurface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        tabs.forEach { tab ->
                            val selected = currentDestination?.hasRoute(tab.route::class) == true
                            val label = stringResource(tab.labelRes)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                modifier = Modifier.testTag(tab.testTag),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = CockpitCyan,
                                    selectedTextColor = CockpitCyan,
                                    indicatorColor = CockpitSurfaceElevated,
                                    unselectedIconColor = CockpitTextSecondary,
                                    unselectedTextColor = CockpitTextSecondary
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = CockpitSurface,
                        contentColor = CockpitTextPrimary
                    ) {
                        tabs.forEach { tab ->
                            val selected = currentDestination?.hasRoute(tab.route::class) == true
                            val label = stringResource(tab.labelRes)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                modifier = Modifier.testTag(tab.testTag),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = CockpitCyan,
                                    selectedTextColor = CockpitCyan,
                                    indicatorColor = CockpitSurfaceElevated,
                                    unselectedIconColor = CockpitTextSecondary,
                                    unselectedTextColor = CockpitTextSecondary
                                )
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = CockpitRoute,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable<CockpitRoute> {
                            CockpitScreen(
                                state = state,
                                onOpenScanSheet = { viewModel.openScanSheet() },
                                onEnableDemoMode = { viewModel.toggleDemoMode(true) },
                                onOpenMapWeather = { navigateToTab(MapWeatherRoute) },
                                onRefreshWeather = { viewModel.refreshWeather() },
                                onToggleBackgroundService = {
                                    requestRidePermissions()
                                    viewModel.toggleBackgroundService()
                                }
                            )
                        }
                        composable<BatteryRoute> {
                            BatteryDetailScreen(
                                state = state,
                                mosfetDialogState = mosfetDialogState,
                                onRequestMosfetToggle = { viewModel.requestMosfetToggle(it) },
                                onConfirmMosfetToggle = { viewModel.confirmMosfetToggle() },
                                onDismissMosfetDialog = { viewModel.dismissMosfetDialog() },
                                onOpenScanSheet = { viewModel.openScanSheet() }
                            )
                        }
                        composable<MapWeatherRoute> {
                            MapWeatherScreen(
                                state = state,
                                onRefreshWeather = { viewModel.refreshWeather() },
                                onResetTrip = { viewModel.resetTripStats() },
                                onRequestLocationPermission = { requestRidePermissions() }
                            )
                        }
                    }
                }
            }
        }
    }

    if (isScanSheetVisible) {
        DeviceScanSheet(
            state = state,
            onDismiss = { viewModel.closeScanSheet() },
            onToggleDemoMode = { viewModel.toggleDemoMode(it) },
            onStartScan = { viewModel.startBleScan() },
            onStopScan = { viewModel.stopBleScan() },
            onConnectDevice = { viewModel.connectBleDevice(it) },
            onDisconnect = { viewModel.disconnectBle() },
            onRequestBlePermissions = { requestRidePermissions() }
        )
    }
}
