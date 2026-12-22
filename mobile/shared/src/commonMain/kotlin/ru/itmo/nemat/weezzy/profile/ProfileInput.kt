package ru.itmo.nemat.weezzy.profile

import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.network.defaultMessage

object ProfileInput {
    const val DISPLAY_NAME_MAX = 80
    const val USERNAME_MIN = 3
    const val BIO_MAX = 500
    const val FACULTY_MAX = 120
    const val STUDY_PROGRAM_MAX = 160
    val COURSES = 1..6
    private val usernamePattern = Regex("^[A-Za-z0-9_]{3,20}$")
    private val telegramPattern = Regex("^[A-Za-z0-9_]{5,32}$")
    private val telegramPrefixes = listOf(
        "https://t.me/", "http://t.me/", "t.me/", "https://telegram.me/", "telegram.me/", "@",
    )

    fun normalizeUsername(input: String): String = input.trim().removePrefix("@")

    fun usernameError(username: String): String? = when {
        username.isEmpty() -> "Укажите ник"
        !usernamePattern.matches(username) -> "Ник: 3–20 символов, латиница, цифры и _"
        else -> null
    }

    fun normalizeTelegram(input: String): String {
        var value = input.trim()
        telegramPrefixes.forEach { prefix ->
            if (value.startsWith(prefix, ignoreCase = true)) value = value.substring(prefix.length)
        }
        return value.trimEnd('/')
    }

    fun telegramError(input: String): String? {
        val username = normalizeTelegram(input)
        return when {
            username.isEmpty() -> "Укажите Telegram — его увидят только после взаимного лайка"
            !telegramPattern.matches(username) -> "Ник: 5–32 символа, латиница, цифры и _"
            else -> null
        }
    }

    fun telegramUrl(username: String): String = "https://t.me/${normalizeTelegram(username)}"

    fun requiredTextError(value: String, max: Int, emptyMessage: String): String? = when {
        value.isBlank() -> emptyMessage
        value.trim().length > max -> "Не больше $max символов"
        else -> null
    }
}

object ProfileErrors {
    const val USERNAME_TAKEN = "Этот ник занят, попробуйте другой"
    private val usernameCooldown =
        Regex("^Username can be changed again at: (\\d{4})-(\\d{2})-(\\d{2})")

    fun username(error: Throwable, currentUsername: String?): String? {
        val message = (error as? AppError.Http)?.takeIf { it.status == 409 }?.serverMessage
            ?: return null
        usernameCooldown.find(message)?.destructured?.let { (year, month, day) ->
            return listOfNotNull(
                "Сменить ник можно будет $day.$month.$year",
                currentUsername?.let { "Пока оставьте @$it" },
            ).joinToString(". ")
        }
        return if (message.startsWith("Username is not available")) USERNAME_TAKEN else null
    }

    fun photo(error: Throwable): String = when {
        error is AppError.Http && error.status == 409 && error.serverMessage
            ?.contains("not found", ignoreCase = true) == true ->
            "Фото не загрузилось в хранилище. Попробуйте ещё раз"
        error is AppError.Http && error.status == 409 ->
            "Можно загрузить не больше ${ProfileRepository.MAX_PHOTOS} фото"
        error is AppError.Http && error.status == 400 ->
            "Это фото не подходит: нужен JPEG, PNG или WebP до 10 МБ"
        error is AppError.Http && error.status == 403 ->
            "Хранилище отклонило загрузку. Попробуйте ещё раз"
        else -> common(error)
    }

    fun activation(error: Throwable): String = when {
        error is AppError.Http && error.status == 409 ->
            "Профиль ещё не заполнен до конца — проверьте отмеченные шаги"
        else -> common(error)
    }

    fun common(error: Throwable): String =
        (error as? AppError ?: AppError.Unexpected(error)).defaultMessage()
}
