package com.billguard.app.presentation.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.billguard.app.presentation.detail.BillDetailScreen
import com.billguard.app.presentation.home.HomeScreen
import com.billguard.app.presentation.insights.InsightsScreen
import com.billguard.app.presentation.onboarding.OnboardingScreen
import com.billguard.app.presentation.review.BillReviewScreen
import com.billguard.app.presentation.scan.ScanScreen
import com.billguard.app.presentation.settings.SettingsScreen
import com.billguard.app.presentation.shop.ShopDetailScreen
import com.billguard.app.presentation.verification.VerificationResultScreen

@Composable
fun BillGuardNavGraph() {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val bottomBarRoutes = listOf(Screen.Home.route, Screen.Insights.route, Screen.Settings.route)
    val shouldShowBottomBar = currentRoute in bottomBarRoutes

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            if (shouldShowBottomBar) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentRoute == Screen.Home.route,
                        onClick = {
                            navController.navigate(Screen.Home.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                        label = { Text("Home") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == Screen.Insights.route,
                        onClick = {
                            navController.navigate(Screen.Insights.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(Icons.Default.PieChart, contentDescription = "Insights") },
                        label = { Text("Insights") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == Screen.Settings.route,
                        onClick = {
                            navController.navigate(Screen.Settings.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                        label = { Text("Settings") }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Home.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Screen.Onboarding.route) {
                OnboardingScreen(
                    onComplete = {
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Onboarding.route) { inclusive = true }
                        }
                    }
                )
            }
            composable(Screen.Home.route) {
                HomeScreen(
                    onScanClick = { navController.navigate(Screen.Scan.route) },
                    onBillClick = { billId -> navController.navigate(Screen.BillDetail.createRoute(billId)) },
                    onNavigateToOnboarding = { navController.navigate(Screen.Onboarding.route) }
                )
            }
            composable(Screen.Scan.route) {
                ScanScreen(
                    onBillExtracted = { navController.navigate(Screen.BillReview.route) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Screen.BillReview.route) {
                BillReviewScreen(
                    onVerificationStarted = { billId ->
                        navController.navigate(Screen.VerificationResult.createRoute(billId)) {
                            popUpTo(Screen.Scan.route) { inclusive = true }
                        }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = Screen.VerificationResult.route,
                arguments = listOf(navArgument("billId") { type = NavType.StringType })
            ) { backStackEntry ->
                val billId = backStackEntry.arguments?.getString("billId").orEmpty()
                VerificationResultScreen(
                    billId = billId,
                    onViewShopTrust = { gstin -> navController.navigate(Screen.ShopDetail.createRoute(gstin)) },
                    onDone = {
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Home.route) { inclusive = true }
                        }
                    }
                )
            }
            composable(
                route = Screen.BillDetail.route,
                arguments = listOf(navArgument("billId") { type = NavType.StringType })
            ) { backStackEntry ->
                val billId = backStackEntry.arguments?.getString("billId").orEmpty()
                BillDetailScreen(
                    billId = billId,
                    onBack = { navController.popBackStack() },
                    onCheckShopTrust = { gstin -> navController.navigate(Screen.ShopDetail.createRoute(gstin)) }
                )
            }
            composable(Screen.Insights.route) {
                InsightsScreen()
            }
            composable(
                route = Screen.ShopDetail.route,
                arguments = listOf(navArgument("gstin") { type = NavType.StringType })
            ) { backStackEntry ->
                val gstin = backStackEntry.arguments?.getString("gstin").orEmpty()
                ShopDetailScreen(
                    gstin = gstin,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Screen.Settings.route) {
                SettingsScreen()
            }
        }
    }
}
