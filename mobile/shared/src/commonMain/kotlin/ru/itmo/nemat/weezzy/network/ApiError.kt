package ru.itmo.nemat.weezzy.network

import io.ktor.client.call.body
import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.CancellationException
import kotlinx.io.IOException
import kotlinx.serialization.Serializable

@Serializable
data class ApiErrorResponse(
    val status: Int? = null,
    val error: String? = null,
    val message: String? = null,
)

sealed class AppError : Exception() {
    data object Network : AppError()

    data class Http(val status: Int, val serverMessage: String?) : AppError()

    data class Unexpected(override val cause: Throwable) : AppError()
}

suspend fun Throwable.toAppError(): AppError = when (this) {
    is CancellationException -> throw this
    is AppError -> this
    is ResponseException -> AppError.Http(
        status = response.status.value,
        serverMessage = runCatching { response.body<ApiErrorResponse>().message }.getOrNull(),
    )
    is IOException -> AppError.Network
    else -> AppError.Unexpected(this)
}

suspend inline fun <T> apiCall(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e.toAppError())
}

fun Throwable.isTemporary(): Boolean =
    this !is AppError.Http || status == 429 || status >= 500

fun AppError.defaultMessage(): String = when (this) {
    AppError.Network -> "Нет соединения с сервером. Проверьте интернет и попробуйте ещё раз"
    is AppError.Http -> when (status) {
        429 -> "Слишком много попыток. Подождите немного и попробуйте снова"
        in 500..599 -> "Сервер временно недоступен. Попробуйте позже"
        else -> "Не удалось выполнить запрос (код $status)"
    }
    is AppError.Unexpected -> "Что-то пошло не так. Попробуйте ещё раз"
}
