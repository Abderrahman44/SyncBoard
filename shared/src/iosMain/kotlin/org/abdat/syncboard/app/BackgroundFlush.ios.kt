package org.abdat.syncboard.app

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskInvalid

actual fun flushInBackground(scope: CoroutineScope, flush: suspend () -> Unit) {
    val app = UIApplication.sharedApplication
    var task = UIBackgroundTaskInvalid
    task = app.beginBackgroundTaskWithExpirationHandler { app.endBackgroundTask(task) }
    scope.launch {
        try {
            flush()
        } finally {
            app.endBackgroundTask(task)
        }
    }
}
