package ru.itmo.nemat.weezzy.auth

import io.ktor.http.Url
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.network.defaultMessage

object AuthInput {
    const val PASSWORD_MIN = 8
    const val PASSWORD_MAX = 72
    private const val EMAIL_MAX = 320
    private const val TOKEN_MAX = 512
    private val emailPattern = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    fun emailError(email: String): String? {
        val value = email.trim()
        return when {
            value.isEmpty() -> "Введите email"
            value.length > EMAIL_MAX || !emailPattern.matches(value) -> "Некорректный email"
            else -> null
        }
    }

    fun loginPasswordError(password: String): String? = when {
        password.isEmpty() -> "Введите пароль"
        password.length > PASSWORD_MAX -> "Пароль длиннее $PASSWORD_MAX символов"
        else -> null
    }

    fun newPasswordError(password: String): String? = when {
        password.length < PASSWORD_MIN -> "Минимум $PASSWORD_MIN символов"
        password.length > PASSWORD_MAX -> "Максимум $PASSWORD_MAX символа"
        else -> null
    }

    fun extractToken(input: String): String? {
        val value = input.trim()
        if (value.isEmpty()) return null
        val token = if ("token=" in value) {
            runCatching { Url(value).parameters["token"] }.getOrNull()
                ?: value.substringAfter("token=").substringBefore('&')
        } else {
            value
        }
        return token.trim().takeIf { it.isNotEmpty() && it.length <= TOKEN_MAX }
    }
}

object AuthErrors {
    private const val EMAIL_NOT_VERIFIED = "Email is not verified"
    private const val EMAIL_ALREADY_VERIFIED = "Email is already verified"

    fun isEmailNotVerified(error: Throwable): Boolean =
        error is AppError.Http && error.status == 403 && error.serverMessage == EMAIL_NOT_VERIFIED

    fun isEmailAlreadyVerified(error: Throwable): Boolean =
        error is AppError.Http && error.status == 400 &&
            error.serverMessage == EMAIL_ALREADY_VERIFIED

    fun login(error: Throwable): String = when {
        error is AppError.Http && error.status == 400 -> "Неверный email или пароль"
        error is AppError.Http && error.status == 403 -> restricted(error)
        else -> common(error)
    }

    fun register(error: Throwable): String = when {
        error is AppError.Http && error.status == 409 ->
            "Аккаунт с таким email уже есть. Попробуйте войти"
        error is AppError.Http && error.status == 403 ->
            "Регистрация с этим email недоступна"
        error is AppError.Http && error.status == 400 ->
            "Проверьте email и пароль"
        else -> common(error)
    }

    fun token(error: Throwable): String = when {
        error is AppError.Http && error.status in setOf(400, 401) ->
            "Ссылка недействительна или устарела. Запросите новую"
        else -> common(error)
    }

    fun common(error: Throwable): String =
        (error as? AppError ?: AppError.Unexpected(error)).defaultMessage()

    private fun restricted(error: AppError.Http): String {
        val details = error.serverMessage?.takeIf { it.isNotBlank() }
        return if (details == null) {
            "Доступ к аккаунту ограничен"
        } else {
            "Доступ к аккаунту ограничен: $details"
        }
    }
}
