package org.abdat.syncboard.app

import kotlinx.coroutines.CoroutineScope

/**
 * Runs [flush] in [scope] when the app goes to the background. On iOS it also asks the system
 * for background time, so the write finishes before the app is suspended.
 */
expect fun flushInBackground(scope: CoroutineScope, flush: suspend () -> Unit)
