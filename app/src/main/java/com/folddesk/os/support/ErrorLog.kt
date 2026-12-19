package com.folddesk.os.support

import android.util.Log

/**
 * Records a failure that FoldDesk caught and carried on from, instead of dropping it silently.
 * It goes to the system log (which bug reports already read) and to the "Errors FoldDesk caught" list
 * in every bug and crash report. Returns the same [Result], so a call keeps its type.
 */
fun <T> Result<T>.logFailure(where: String): Result<T> {
    exceptionOrNull()?.let { BugReporter.noteError(where, it) }
    return this
}

internal object ErrorLog {
    const val TAG = "FoldDesk"

    /** android.util.Log is a stub in plain JVM unit tests; never let logging itself fail. */
    fun warn(where: String, error: Throwable) {
        runCatching { Log.w(TAG, "$where: ${error.javaClass.simpleName}: ${error.message}", error) }
    }
}
