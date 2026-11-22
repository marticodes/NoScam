package com.example.noscam.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.noscam.AppContainer
import com.example.noscam.data.model.AppUser
import com.example.noscam.data.model.Role
import com.example.noscam.data.repository.SessionState
import com.example.noscam.ui.auth.AuthViewModel
import com.example.noscam.ui.auth.LoginScreen
import com.example.noscam.ui.auth.RegisterScreen
import com.example.noscam.ui.auth.WelcomeScreen
import com.example.noscam.ui.granddaughter.GranddaughterScreen
import com.example.noscam.ui.grandma.GrandmaScreen

private object Routes {
    const val WELCOME = "welcome"
    const val LOGIN = "login"
    const val REGISTER = "register"
}

@Composable
fun AppRoot(container: AppContainer) {
    val sessionVm: SessionViewModel = viewModel(
        factory = viewModelFactory { initializer { SessionViewModel(container.authRepository) } },
    )
    val session by sessionVm.session.collectAsStateWithLifecycle()

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        color = MaterialTheme.colorScheme.background
    ) {
        when (val s = session) {
            SessionState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            SessionState.SignedOut -> AuthNavHost(container)
            is SessionState.SignedIn -> RoleRouter(s.user, onSignOut = sessionVm::signOut)
        }
    }
}

@Composable
private fun AuthNavHost(container: AppContainer) {
    val navController = rememberNavController()
    val authVm: AuthViewModel = viewModel(
        factory = viewModelFactory { initializer { AuthViewModel(container.authRepository) } },
    )

    NavHost(navController = navController, startDestination = Routes.WELCOME) {
        composable(Routes.WELCOME) {
            WelcomeScreen(
                onLogin = { navController.navigate(Routes.LOGIN) },
                onRegister = { navController.navigate(Routes.REGISTER) },
            )
        }
        composable(Routes.LOGIN) {
            LoginScreen(authVm, onBack = { navController.popBackStack() })
        }
        composable(Routes.REGISTER) {
            RegisterScreen(authVm, onBack = { navController.popBackStack() })
        }
    }
}

/** Sends each signed-in user to the interface matching their role. */
@Composable
private fun RoleRouter(user: AppUser, onSignOut: () -> Unit) {
    when (user.role) {
        Role.GRANDMA -> GrandmaScreen(onSignOut = onSignOut)
        Role.GRANDDAUGHTER -> GranddaughterScreen(onSignOut = onSignOut)
        else -> GrandmaScreen(onSignOut = onSignOut)
    }
}
