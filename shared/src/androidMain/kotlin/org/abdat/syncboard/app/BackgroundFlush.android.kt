package org.abdat.syncboard.app

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

actual fun flushInBackground(scope: CoroutineScope, flush: suspend () -> Unit) {
    scope.launch { flush() }
}
