package com.replica.core.common

/**
 * 与异常分离的结果类型。UI 层只消费它，仓储层的取消/IO 异常统一折叠成 [Error]。
 */
sealed interface AppResult<out T> {
    data class Success<out T>(val value: T) : AppResult<T>
    data class Error(
        val error: AppError,
        val cause: Throwable? = null,
    ) : AppResult<Nothing>
}

enum class AppError {
    IO,
    NETWORK,
    AUTH,
    NOT_FOUND,
    UNSUPPORTED_PROTOCOL,
    CANCELLED,
    UNKNOWN,
}

inline fun <T, R> AppResult<T>.map(transform: (T) -> R): AppResult<R> =
    when (this) {
        is AppResult.Success -> AppResult.Success(transform(value))
        is AppResult.Error -> this
    }

fun <T> T.asSuccess(): AppResult<T> = AppResult.Success(this)

fun Throwable.toAppError(): AppError = when (this) {
    is java.io.IOException -> AppError.IO
    is java.net.SocketTimeoutException -> AppError.NETWORK
    else -> AppError.UNKNOWN
}

/** 把挂起块包成 [AppResult]，取消异常会向上传播。 */
suspend fun <T> appResultOf(block: suspend () -> T): AppResult<T> =
    try {
        AppResult.Success(block())
    } catch (cancellation: kotlin.coroutines.cancellation.CancellationException) {
        throw cancellation
    } catch (t: Throwable) {
        AppResult.Error(t.toAppError(), t)
    }
