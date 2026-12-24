package ru.itmo.nemat.weezzy.team

import ru.itmo.nemat.weezzy.auth.AuthErrors
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.network.defaultMessage
import ru.itmo.nemat.weezzy.team.application.TeamApplicationStatus

object TeamInput {
    const val APPLICATION_MESSAGE_MAX = 2000

    fun applicationMessageError(message: String): String? =
        if (message.trim().length > APPLICATION_MESSAGE_MAX) {
            "Не больше $APPLICATION_MESSAGE_MAX символов"
        } else {
            null
        }
}

object TeamErrors {
    const val NOT_SENT = "Отклик не отправлен. Попробуйте ещё раз"
    const val PROFILE_HIDDEN =
        "Ваш профиль скрыт, поэтому откликнуться нельзя. Сделайте его видимым и попробуйте снова"
    const val PROFILE_INCOMPLETE =
        "Профиль не заполнен, поэтому откликнуться нельзя. Заполните его во вкладке «Профиль»"
    private const val ALREADY_DECIDED = "Команда уже ответила на этот отклик"

    fun sendApplication(error: Throwable): String = when {
        error is AppError.Network ->
            "Нет соединения. Не удалось проверить, отправлен ли отклик. Попробуйте ещё раз"
        error is AppError.Http && error.status == 400 ->
            "Проверьте сообщение: не больше ${TeamInput.APPLICATION_MESSAGE_MAX} символов"
        error is AppError.Http && error.status == 404 ->
            "Набор закрыт или команда больше недоступна"
        error is AppError.Http && error.status == 409 ->
            "Сейчас на эту позицию нельзя откликнуться"
        else -> common(error)
    }

    fun withdrawApplication(error: Throwable): String = when {
        error is AppError.Network -> "Нет соединения. Не удалось отозвать отклик. Попробуйте ещё раз"
        error is AppError.Http && error.status == 404 -> "Отклик не найден"
        error is AppError.Http && error.status == 409 -> ALREADY_DECIDED
        else -> common(error)
    }

    fun teamDetails(error: Throwable): String = when {
        error is AppError.Http && error.status == 404 ->
            "Состав недоступен: команда в архиве или временно скрыта"
        else -> common(error)
    }

    fun leaveTeam(error: Throwable): String = when {
        error is AppError.Network ->
            "Нет соединения. Не удалось выйти из команды. Попробуйте ещё раз"
        error is AppError.Http && error.status == 404 -> "Команда не найдена"
        error is AppError.Http && error.status == 409 ->
            "Команда уже в архиве, выйти из неё нельзя"
        else -> common(error)
    }

    fun decision(status: TeamApplicationStatus, teamName: String): String = when (status) {
        TeamApplicationStatus.ACCEPTED -> "Команда «$teamName» уже приняла ваш отклик"
        TeamApplicationStatus.DECLINED -> "Команда «$teamName» отклонила ваш отклик"
        else -> "Команда «$teamName» уже ответила на ваш отклик"
    }

    fun common(error: Throwable): String = when {
        error is AppError.Http && error.status == 403 -> AuthErrors.restricted(error)
        else -> (error as? AppError ?: AppError.Unexpected(error)).defaultMessage()
    }
}
