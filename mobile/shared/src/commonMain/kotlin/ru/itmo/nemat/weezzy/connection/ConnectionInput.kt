package ru.itmo.nemat.weezzy.connection

import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.network.defaultMessage

object ConnectionErrors {
    fun isTargetUnavailable(error: Throwable): Boolean =
        error is AppError.Http && error.status in setOf(403, 404, 409)

    fun vote(error: Throwable): String = when (error) {
        AppError.Network -> "Нет соединения — ответ не сохранился. Попробуйте ещё раз"
        is AppError -> error.defaultMessage()
        else -> AppError.Unexpected(error).defaultMessage()
    }

    fun removeVote(error: Throwable): String = when (error) {
        AppError.Network -> "Нет соединения — решение не отменено. Попробуйте ещё раз"
        is AppError -> error.defaultMessage()
        else -> AppError.Unexpected(error).defaultMessage()
    }

    fun profileVote(error: Throwable): String = when {
        error is AppError.Http && error.status == 403 -> PROFILE_UNAVAILABLE
        isTargetUnavailable(error) -> profileAction(error)
        else -> vote(error)
    }

    fun profileAction(error: Throwable): String = when {
        error is AppError.Http && error.status == 404 -> PROFILE_UNAVAILABLE
        error is AppError.Http && error.status == 409 -> PROFILE_DELETED
        error is AppError -> error.defaultMessage()
        else -> AppError.Unexpected(error).defaultMessage()
    }

    const val TARGET_UNAVAILABLE = "Этот профиль больше недоступен — показываем следующий"
    const val PROFILE_UNAVAILABLE = "Профиль недоступен"
    const val PROFILE_DELETED = "Пользователь удалил профиль"
}
