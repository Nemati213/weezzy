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

    const val TARGET_UNAVAILABLE = "Этот профиль больше недоступен — показываем следующий"
}
