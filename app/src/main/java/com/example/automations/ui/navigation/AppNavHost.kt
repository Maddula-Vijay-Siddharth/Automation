package com.example.automations.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.automations.domain.model.GeofenceTransitionType
import com.example.automations.ui.screen.*
import com.example.automations.ui.viewmodel.AutomationListViewModel
import com.example.automations.ui.viewmodel.CreateEditViewModel
import com.example.automations.ui.viewmodel.CreateWithAiViewModel
import com.example.automations.ui.viewmodel.HistoryViewModel
import com.example.automations.ui.viewmodel.PermissionViewModel

@Composable
fun AppNavHost(
    navController: NavHostController = rememberNavController()
) {
    NavHost(
        navController = navController,
        startDestination = Screen.Home.route
    ) {
        composable(Screen.Home.route) {
            val listViewModel: AutomationListViewModel = viewModel()
            AutomationListScreen(
                viewModel = listViewModel,
                onNavigateToCreate = {
                    navController.navigate(Screen.CreateAutomation.route)
                },
                onNavigateToCreateWithAi = {
                    navController.navigate(Screen.CreateWithAi.route)
                },
                onNavigateToEdit = { id ->
                    navController.navigate(Screen.EditAutomation.createRoute(id))
                },
                onNavigateToHistory = {
                    navController.navigate(Screen.History.route)
                },
                onNavigateToPermissions = {
                    navController.navigate(Screen.Permissions.route)
                }
            )
        }

        composable(Screen.CreateWithAi.route) { backStackEntry ->
            val aiViewModel: CreateWithAiViewModel = viewModel(backStackEntry)

            val savedState = backStackEntry.savedStateHandle
            val returnedRegion by savedState.getStateFlow<ConfirmedRegion?>("confirmed_region", null).collectAsState()

            LaunchedEffect(returnedRegion) {
                val region = returnedRegion
                if (region != null) {
                    val transition = try {
                        GeofenceTransitionType.valueOf(region.transition)
                    } catch (e: Exception) {
                        GeofenceTransitionType.ENTER
                    }
                    aiViewModel.updateLocation(
                        region.latitude,
                        region.longitude,
                        region.radiusMeters,
                        transition = transition
                    )
                    savedState.remove<ConfirmedRegion>("confirmed_region")
                }
            }

            CreateWithAiScreen(
                viewModel = aiViewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToMap = { lat, lng, radius, trigger, preset ->
                    navController.navigate(Screen.MapSelector.createRoute(lat, lng, radius, trigger, preset))
                }
            )
        }

        composable(Screen.CreateAutomation.route) { backStackEntry ->
            val createViewModel: CreateEditViewModel = viewModel(backStackEntry)

            LaunchedEffect(Unit) {
                createViewModel.initForCreate()
            }

            // Observe returned map region if user came back from MapSelector
            val savedState = backStackEntry.savedStateHandle
            val returnedRegion by savedState.getStateFlow<ConfirmedRegion?>("confirmed_region", null).collectAsState()

            LaunchedEffect(returnedRegion) {
                val region = returnedRegion
                if (region != null) {
                    val transition = try {
                        GeofenceTransitionType.valueOf(region.transition)
                    } catch (e: Exception) {
                        GeofenceTransitionType.ENTER
                    }
                    createViewModel.updateLocation(
                        region.latitude,
                        region.longitude,
                        region.radiusMeters,
                        transition,
                        region.preset
                    )
                    savedState.remove<ConfirmedRegion>("confirmed_region")
                }
            }

            CreateEditAutomationScreen(
                viewModel = createViewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToMap = { lat, lng, radius, trigger, preset ->
                    navController.navigate(Screen.MapSelector.createRoute(lat, lng, radius, trigger, preset))
                }
            )
        }

        composable(
            route = Screen.EditAutomation.route,
            arguments = listOf(navArgument("automationId") { type = NavType.StringType })
        ) { backStackEntry ->
            val editViewModel: CreateEditViewModel = viewModel(backStackEntry)
            val automationId = backStackEntry.arguments?.getString("automationId") ?: ""

            LaunchedEffect(automationId) {
                editViewModel.initForEdit(automationId)
            }

            // Observe returned map region if user came back from MapSelector
            val savedState = backStackEntry.savedStateHandle
            val returnedRegion by savedState.getStateFlow<ConfirmedRegion?>("confirmed_region", null).collectAsState()

            LaunchedEffect(returnedRegion) {
                val region = returnedRegion
                if (region != null) {
                    val transition = try {
                        GeofenceTransitionType.valueOf(region.transition)
                    } catch (e: Exception) {
                        GeofenceTransitionType.ENTER
                    }
                    editViewModel.updateLocation(
                        region.latitude,
                        region.longitude,
                        region.radiusMeters,
                        transition,
                        region.preset
                    )
                    savedState.remove<ConfirmedRegion>("confirmed_region")
                }
            }

            CreateEditAutomationScreen(
                viewModel = editViewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToMap = { lat, lng, radius, trigger, preset ->
                    navController.navigate(Screen.MapSelector.createRoute(lat, lng, radius, trigger, preset))
                }
            )
        }

        composable(
            route = Screen.MapSelector.route,
            arguments = listOf(
                navArgument("lat") {
                    type = NavType.StringType
                    defaultValue = "12.9716"
                },
                navArgument("lng") {
                    type = NavType.StringType
                    defaultValue = "77.5946"
                },
                navArgument("radius") {
                    type = NavType.FloatType
                    defaultValue = 250f
                },
                navArgument("trigger") {
                    type = NavType.StringType
                    defaultValue = "ENTER"
                },
                navArgument("preset") {
                    type = NavType.StringType
                    defaultValue = "250m"
                }
            )
        ) { backStackEntry ->
            val lat = backStackEntry.arguments?.getString("lat")?.toDoubleOrNull() ?: 12.9716
            val lng = backStackEntry.arguments?.getString("lng")?.toDoubleOrNull() ?: 77.5946
            val radius = backStackEntry.arguments?.getFloat("radius") ?: 250f
            val trigger = backStackEntry.arguments?.getString("trigger") ?: "ENTER"
            val preset = backStackEntry.arguments?.getString("preset") ?: "250m"

            MapRegionSelectorScreen(
                initialLat = lat,
                initialLng = lng,
                initialRadius = radius,
                initialTrigger = trigger,
                initialPreset = preset,
                onConfirmRegion = { selectedLat, selectedLng, selectedRadius, selectedTransition, selectedPreset ->
                    navController.previousBackStackEntry?.savedStateHandle?.apply {
                        set(
                            "confirmed_region",
                            ConfirmedRegion(
                                latitude = selectedLat,
                                longitude = selectedLng,
                                radiusMeters = selectedRadius,
                                transition = selectedTransition.name,
                                preset = selectedPreset
                            )
                        )
                    }
                    navController.popBackStack()
                },
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.History.route) {
            val historyViewModel: HistoryViewModel = viewModel()
            HistoryScreen(
                viewModel = historyViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Permissions.route) {
            val permissionViewModel: PermissionViewModel = viewModel()
            PermissionStatusScreen(
                viewModel = permissionViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
