package org.norviq.core.analytics

/**
 * Runs [block], which calls an SDK, and says whether it worked. An SDK may throw anything, such as a class R8 took
 * out. Its message can hold what it was given, so only the class is written to [log].
 */
@Suppress("TooGenericExceptionCaught")
internal inline fun attempt(name: String, log: (String) -> Unit, block: () -> Unit): Boolean = try {
    block()
    true
} catch (failure: Throwable) {
    log("$name: ${failure.javaClass.name}")
    false
}
