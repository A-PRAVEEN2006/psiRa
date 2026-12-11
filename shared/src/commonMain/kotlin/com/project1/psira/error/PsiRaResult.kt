package com.project1.psira.error

/**
 * Functional result wrapper enforcing explicit error handling across PsiRa layers.
 */
sealed class PsiRaResult<out T> {
    data class Success<out T>(val data: T) : PsiRaResult<T>()
    data class Failure(val error: PsiRaError) : PsiRaResult<Nothing>()

    val isSuccess: Boolean get() = this is Success
    val isFailure: Boolean get() = this is Failure

    fun getOrNull(): T? = when (this) {
        is Success -> data
        is Failure -> null
    }

    fun errorOrNull(): PsiRaError? = when (this) {
        is Success -> null
        is Failure -> error
    }

    inline fun <R> map(transform: (T) -> R): PsiRaResult<R> = when (this) {
        is Success -> Success(transform(data))
        is Failure -> this
    }

    inline fun onSuccess(action: (T) -> Unit): PsiRaResult<T> {
        if (this is Success) action(data)
        return this
    }

    inline fun onFailure(action: (PsiRaError) -> Unit): PsiRaResult<T> {
        if (this is Failure) action(error)
        return this
    }

    companion object {
        inline fun <T> catching(
            mapper: (Throwable) -> PsiRaError = { PsiRaError.Unknown(it.message) },
            block: () -> T
        ): PsiRaResult<T> {
            return try {
                Success(block())
            } catch (t: Throwable) {
                Failure(mapper(t))
            }
        }
    }
}
