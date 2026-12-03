package to.wim.planner.data.model

import kotlinx.coroutines.CancellationException

/**
 * [runCatching] for suspending work: a cancelled coroutine stays cancelled instead of going on
 * with a failure as its result.
 */
suspend fun <T> runSuspendCatching(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e)
}
