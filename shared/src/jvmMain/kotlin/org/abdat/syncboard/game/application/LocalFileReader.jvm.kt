package org.abdat.syncboard.game.application

import java.io.File

actual fun platformLocalFileReader(): LocalFileReader = LocalFileReader { path, maxBytes ->
    runCatching {
        val file = File(path)
        require(file.isAbsolute) { "Path must be absolute: $path" }
        require(file.exists() && file.isFile) { "File does not exist or is not a regular file: $path" }
        require(file.length() <= maxBytes) { "File size ${file.length()} exceeds limit of $maxBytes bytes" }
        file.readBytes()
    }
}
