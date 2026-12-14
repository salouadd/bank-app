package com.neobank.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.neobank.mobile.core.security.SessionManager
import com.neobank.mobile.core.ui.navigation.MainScreen
import com.neobank.mobile.core.ui.theme.TadbirTheme
import com.neobank.mobile.feature.auth.*
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var sessionManager: SessionManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TadbirTheme {
                val navController = rememberNavController()
                val sessionExpired by sessionManager.sessionExpired.collectAsState()
                var loggedInUser by remember { mutableStateOf<UserDto?>(null) }

                LaunchedEffect(sessionExpired) {
                    if (sessionExpired) {
                        navController.navigate("login") {
                            popUpTo(0) { inclusive = true }
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = "login"
                ) {
                    composable("login") {
                        val viewModel: LoginViewModel = hiltViewModel()
                        LoginScreen(
                            viewModel = viewModel,
                            onLoginSuccess = { user ->
                                loggedInUser = user
                                navController.navigate("main") {
                                    popUpTo("login") { inclusive = true }
                                }
                            },
                            onNavigateToRegister = {
                                navController.navigate("register")
                            }
                        )
                    }
                    composable("register") {
                        val viewModel: RegisterViewModel = hiltViewModel()
                        RegisterScreen(
                            viewModel = viewModel,
                            onRegisterSuccess = { user ->
                                loggedInUser = user
                                navController.navigate("main") {
                                    popUpTo("register") { inclusive = true }
                                }
                            },
                            onNavigateToLogin = {
                                navController.popBackStack()
                            }
                        )
                    }
                    composable("main") {
                        MainScreen(
                            user = loggedInUser,
                            onLogout = {
                                sessionManager.clearSession()
                                loggedInUser = null
                                navController.navigate("login") {
                                    popUpTo(0) { inclusive = true }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
