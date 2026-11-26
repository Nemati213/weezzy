package ru.itmo.nemat.weezzy.auth.ui

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable

@Serializable
data class LoginRoute(val notice: String? = null)

@Serializable
data object RegisterRoute

@Serializable
data class VerifyEmailRoute(val email: String)

@Serializable
data object ForgotPasswordRoute

@Serializable
data class ResetPasswordRoute(val email: String)

@Composable
fun AuthNavHost(initialNotice: LoginNotice?) {
    val navController = rememberNavController()

    fun openLogin(notice: LoginNotice?) {
        navController.navigate(LoginRoute(notice?.name)) {
            popUpTo<LoginRoute> { inclusive = true }
            launchSingleTop = true
        }
    }

    NavHost(navController = navController, startDestination = LoginRoute(initialNotice?.name)) {
        composable<LoginRoute> { entry ->
            val route = entry.toRoute<LoginRoute>()
            LoginScreen(
                notice = route.notice?.let { name ->
                    LoginNotice.entries.firstOrNull { it.name == name }
                },
                onRegister = { navController.navigate(RegisterRoute) },
                onForgotPassword = { navController.navigate(ForgotPasswordRoute) },
                onEmailNotVerified = { email -> navController.navigate(VerifyEmailRoute(email)) },
            )
        }
        composable<RegisterRoute> {
            RegisterScreen(
                onRegistered = { email ->
                    navController.navigate(VerifyEmailRoute(email)) {
                        popUpTo<RegisterRoute> { inclusive = true }
                    }
                },
                onLogin = { navController.popBackStack() },
            )
        }
        composable<VerifyEmailRoute> { entry ->
            VerifyEmailScreen(
                email = entry.toRoute<VerifyEmailRoute>().email,
                onVerified = { openLogin(LoginNotice.EMAIL_VERIFIED) },
                onBack = { openLogin(null) },
            )
        }
        composable<ForgotPasswordRoute> {
            ForgotPasswordScreen(
                onSent = { email ->
                    navController.navigate(ResetPasswordRoute(email)) {
                        popUpTo<ForgotPasswordRoute> { inclusive = true }
                    }
                },
                onBack = { navController.popBackStack() },
            )
        }
        composable<ResetPasswordRoute> { entry ->
            ResetPasswordScreen(
                email = entry.toRoute<ResetPasswordRoute>().email,
                onDone = { openLogin(LoginNotice.PASSWORD_RESET) },
                onBack = { openLogin(null) },
            )
        }
    }
}
