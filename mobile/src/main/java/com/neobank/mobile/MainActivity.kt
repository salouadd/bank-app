package com.neobank.mobile

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.neobank.mobile.core.security.AutoLock
import com.neobank.mobile.core.security.SessionManager
import com.neobank.mobile.core.ui.navigation.MainScreen
import com.neobank.mobile.core.ui.theme.TadbirTheme
import com.neobank.mobile.feature.auth.*
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var sessionManager: SessionManager

    @Inject
    lateinit var autoLock: AutoLock

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Toute l'application (connexion, soldes, IBAN, virements, KYC) : pas de capture ni d'enregistrement
        // d'écran, et contenu masqué dans l'aperçu des applications récentes.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        // Verrouillage après 5 min sans interaction, vérifié tant que l'application est visible
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(AutoLock.CHECK_INTERVAL_MS)
                    autoLock.checkInactivity()
                }
            }
        }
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

    override fun onUserInteraction() {
        super.onUserInteraction()
        autoLock.onUserInteraction()
    }

    override fun onStart() {
        super.onStart()
        autoLock.onForeground()   // plus de 2 min en arrière-plan : retour à l'écran de connexion
    }

    override fun onStop() {
        autoLock.onBackground()
        super.onStop()
    }
}
