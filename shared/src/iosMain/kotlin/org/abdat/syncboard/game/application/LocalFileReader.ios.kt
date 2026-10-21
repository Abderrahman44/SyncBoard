package org.abdat.syncboard.game.application

actual fun platformLocalFileReader(): LocalFileReader = LocalFileReader { path, _ ->
    Result.failure(UnsupportedOperationException("Local file reading is only supported on desktop: $path"))
}
