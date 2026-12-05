package com.example.automations.ui.navigation

sealed class Screen(val route: String) {
    object Home : Screen("home")
    object CreateAutomation : Screen("create")
    object CreateWithAi : Screen("create_with_ai")
    object EditAutomation : Screen("edit/{automationId}") {
        fun createRoute(automationId: String) = "edit/$automationId"
    }
    object MapSelector : Screen("map_selector?lat={lat}&lng={lng}&radius={radius}&trigger={trigger}&preset={preset}") {
        fun createRoute(lat: Double, lng: Double, radius: Float, trigger: String, preset: String): String {
            return "map_selector?lat=$lat&lng=$lng&radius=$radius&trigger=$trigger&preset=$preset"
        }
    }
    object History : Screen("history")
    object Permissions : Screen("permissions")
}

data class ConfirmedRegion(
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Float,
    val transition: String,
    val preset: String
) : java.io.Serializable

