package com.example.weather_app.core

/**
 * 统一业务结果。Repository 边界返回 AppResult，不向上抛领域异常；
 * 协程取消仍抛 CancellationException，不包装成 Failure。
 */
sealed interface AppResult<out T> {
    data class Success<out T>(val value: T) : AppResult<T>

    data class Failure(
        val error: AppError,
        val detail: String? = null,
        val retryable: Boolean = error in AppError.retryableSet,
    ) : AppResult<Nothing>
}

inline fun <T, R> AppResult<T>.map(block: (T) -> R): AppResult<R> = when (this) {
    is AppResult.Success -> AppResult.Success(block(value))
    is AppResult.Failure -> this
}

inline fun <T, R> AppResult<T>.flatMap(block: (T) -> AppResult<R>): AppResult<R> = when (this) {
    is AppResult.Success -> block(value)
    is AppResult.Failure -> this
}

fun <T> AppResult<T>.valueOrNull(): T? = (this as? AppResult.Success)?.value

fun AppResult<*>.failureOrNull(): AppResult.Failure? = this as? AppResult.Failure

/** 仅在测试与内部断言使用；面向 UI 的代码请显式处理 Failure。 */
fun <T> AppResult<T>.getOrThrow(): T = when (this) {
    is AppResult.Success -> value
    is AppResult.Failure -> throw IllegalStateException("${error.name}: ${detail ?: error.defaultMessage}")
}
