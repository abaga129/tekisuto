package com.abaga129.tekisuto.support

import android.os.SystemClock

/** Polls [condition] until it's true, failing with [description] after [timeoutMs]. */
fun waitUntil(timeoutMs: Long = 10_000, description: String = "condition", condition: () -> Boolean) {
    val deadline = SystemClock.uptimeMillis() + timeoutMs
    while (true) {
        if (runCatching(condition).getOrDefault(false)) return
        if (SystemClock.uptimeMillis() > deadline) {
            FailureScreenshots.capture()
            throw AssertionError("Timed out after ${timeoutMs}ms waiting for $description")
        }
        SystemClock.sleep(POLL_MS)
    }
}

/**
 * Retries [block] (usually an Espresso check) until it stops throwing, then returns its
 * result. Rethrows the last failure after [timeoutMs]. For work the app does off the main
 * thread, which Espresso doesn't wait for on its own.
 */
fun <T> eventually(timeoutMs: Long = 10_000, block: () -> T): T {
    val deadline = SystemClock.uptimeMillis() + timeoutMs
    while (true) {
        try {
            return block()
        } catch (e: Throwable) {
            if (SystemClock.uptimeMillis() > deadline) {
                FailureScreenshots.capture()
                throw e
            }
            SystemClock.sleep(POLL_MS)
        }
    }
}

private const val POLL_MS = 200L
