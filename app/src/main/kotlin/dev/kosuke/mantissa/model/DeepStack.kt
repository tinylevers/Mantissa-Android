package dev.kosuke.mantissa.model

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors

private const val DEEP_STACK_BYTES = 16L * 1024 * 1024

/**
 * Threads for parsing, evaluating and recording. The parser and the tree walks recurse once per level and
 * once per term, so a long line needs far more stack than the default worker threads have.
 */
internal val deepStackDispatcher: CoroutineDispatcher by lazy {
    val threads = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
    Executors.newFixedThreadPool(threads) { task ->
        Thread(null, task, "mantissa-compute", DEEP_STACK_BYTES).apply { isDaemon = true }
    }.asCoroutineDispatcher()
}
