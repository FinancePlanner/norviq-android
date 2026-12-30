package org.norviq.core.data

import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors

private const val THREADS = 4

/** What each of [blocks] gives, run on four threads that begin together. For what must hold in whatever order. */
internal fun <T> atOnce(blocks: List<() -> T>): List<T> {
    require(blocks.size == THREADS) { "One block for each thread" }
    val start = CyclicBarrier(THREADS)
    val threads = Executors.newFixedThreadPool(THREADS)
    return try {
        threads.invokeAll(
            blocks.map { block ->
                Callable {
                    start.await()
                    block()
                }
            }
        ).map { it.get() }
    } finally {
        threads.shutdown()
    }
}
