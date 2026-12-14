package com.neobank.mobile.core.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import com.neobank.mobile.feature.security.TwoFactorScreen
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.neobank.mobile.feature.accounts.ui.*
import com.neobank.mobile.feature.auth.ProfileScreen
import com.neobank.mobile.feature.auth.UserDto
import com.neobank.mobile.feature.coach.CoachScreen
import com.neobank.mobile.feature.kyc.KycScreen
import com.neobank.mobile.feature.notifications.NotificationsScreen
import com.neobank.mobile.feature.payments.ui.*
import com.neobank.mobile.feature.update.ui.UpdateDialogScreen
import com.neobank.mobile.feature.update.ui.UpdateViewModel

sealed class Screen(val route: String, val title: String, val icon: String) {
    data object Accueil : Screen("accueil", "Accueil", "⌂")
    data object Virements : Screen("virements", "Virements", "⇄")
    data object Coach : Screen("coach", "Coach", "★")
    data object Profil : Screen("profil", "Profil", "☺")
}

@Composable
fun MainScreen(
    user: UserDto?,
    onLogout: () -> Unit
) {
    val navController = rememberNavController()
    val updateViewModel: UpdateViewModel = hiltViewModel()
    val items = listOf(
        Screen.Accueil,
        Screen.Virements,
        Screen.Coach,
        Screen.Profil
    )

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = navBackStackEntry?.destination?.route
                if (currentRoute in items.map { it.route }) {
                    // Navigation du web : fond surface, bordure fine, onglet actif sur fond terre cuite pâle
                    androidx.compose.foundation.layout.Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp,
                    ) {
                        items.forEach { screen ->
                            NavigationBarItem(
                                icon = { Text(screen.icon, style = MaterialTheme.typography.titleMedium) },
                                label = { Text(screen.title, style = MaterialTheme.typography.labelMedium) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                                selected = currentRoute == screen.route,
                                onClick = {
                                    if (currentRoute != screen.route) {
                                        navController.navigate(screen.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                }
                            )
                        }
                    }
                    }
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = Screen.Accueil.route,
                modifier = Modifier.padding(innerPadding)
            ) {
                composable(Screen.Accueil.route) {
                    val viewModel: AccountsViewModel = hiltViewModel()
                    AccueilScreen(
                        viewModel = viewModel,
                        onAccountClick = { accountId ->
                            navController.navigate("account_detail/$accountId")
                        },
                        onNavigateToKyc = {
                            navController.navigate("kyc")
                        }
                    )
                }
                composable(Screen.Virements.route) {
                    val paymentsNavController = rememberNavController()
                    NavHost(
                        navController = paymentsNavController,
                        startDestination = "virements_hub"
                    ) {
                        composable("virements_hub") {
                            VirementsHubScreen(
                                onNavigateToNewTransfer = { paymentsNavController.navigate("transfer_new") },
                                onNavigateToBeneficiaries = { paymentsNavController.navigate("beneficiaries") },
                                onNavigateToHistory = { paymentsNavController.navigate("transfers_history") }
                            )
                        }
                        composable("transfer_new") {
                            TransferAssistantScreen(
                                onBack = { paymentsNavController.popBackStack() },
                                onNavigateToHistory = { paymentsNavController.navigate("transfers_history") }
                            )
                        }
                        composable("beneficiaries") {
                            BeneficiariesScreen(
                                onBack = { paymentsNavController.popBackStack() },
                                onNavigateToTransfer = { paymentsNavController.navigate("transfer_new") }
                            )
                        }
                        composable("transfers_history") {
                            TransfersHistoryScreen(
                                onBack = { paymentsNavController.popBackStack() },
                                onTransferClick = { transferId ->
                                    paymentsNavController.navigate("transfer_detail/$transferId")
                                }
                            )
                        }
                        composable("transfer_detail/{transferId}") {
                            TransferDetailScreen(
                                onBack = { paymentsNavController.popBackStack() }
                            )
                        }
                    }
                }
                composable(Screen.Coach.route) {
                    CoachScreen()
                }
                composable(Screen.Profil.route) {
                    ProfileScreen(
                        user = user,
                        onLogout = onLogout,
                        onNavigateToKyc = {
                            navController.navigate("kyc")
                        },
                        onNavigateToNotifications = {
                            navController.navigate("notifications")
                        },
                        onNavigateToTwoFactor = {
                            navController.navigate("two_factor")
                        }
                    )
                }
                composable("account_detail/{accountId}") {
                    val viewModel: AccountDetailViewModel = hiltViewModel()
                    AccountDetailScreen(
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() }
                    )
                }
                composable("kyc") {
                    KycScreen(onBack = { navController.popBackStack() })
                }
                composable("notifications") {
                    NotificationsScreen(onBack = { navController.popBackStack() })
                }
                composable("two_factor") {
                    TwoFactorScreen(onBack = { navController.popBackStack() })
                }
            }
        }
        UpdateDialogScreen(viewModel = updateViewModel)
    }
}
