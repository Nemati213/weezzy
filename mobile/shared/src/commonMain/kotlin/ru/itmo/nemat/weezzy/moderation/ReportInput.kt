package ru.itmo.nemat.weezzy.moderation

import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.network.defaultMessage

val ProfileReportReason.title: String
    get() = when (this) {
        ProfileReportReason.SPAM -> "Спам или реклама"
        ProfileReportReason.HARASSMENT -> "Оскорбления или преследование"
        ProfileReportReason.INAPPROPRIATE_CONTENT -> "Неприемлемый контент"
        ProfileReportReason.FAKE_PROFILE -> "Фейковый профиль"
        ProfileReportReason.OTHER -> "Другое"
    }

object ReportInput {
    const val COMMENT_MAX = 1000

    fun reasonError(reason: ProfileReportReason?): String? =
        if (reason == null) "Выберите причину" else null

    fun commentError(reason: ProfileReportReason?, comment: String): String? = when {
        comment.trim().length > COMMENT_MAX -> "Не больше $COMMENT_MAX символов"
        reason == ProfileReportReason.OTHER && comment.isBlank() -> "Опишите, что случилось"
        else -> null
    }
}

object ReportErrors {
    fun create(error: Throwable): String = when {
        error is AppError.Http && error.status == 409 &&
            error.serverMessage?.contains("deleted", ignoreCase = true) == true ->
            "Пользователь удалил профиль"
        error is AppError.Http && error.status == 409 ->
            "Вы уже отправили жалобу на этот профиль — она на рассмотрении"
        error is AppError.Http && error.status == 404 -> "Профиль недоступен"
        error is AppError.Http && error.status == 400 -> "Проверьте причину и комментарий"
        error is AppError -> error.defaultMessage()
        else -> AppError.Unexpected(error).defaultMessage()
    }
}
