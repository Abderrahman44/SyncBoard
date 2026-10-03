package org.abdat.syncboard.storage

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.io.File
import java.util.Properties

/** Opens `syncboard.db` in [directory], creating the directory if needed. */
actual class DatabaseDriverFactory(private val directory: File = appDataDir()) {
    actual fun create(): SqlDriver {
        directory.mkdirs()
        return JdbcSqliteDriver(
            url = "jdbc:sqlite:${File(directory, DATABASE_NAME).absolutePath}",
            properties = Properties().apply { put("foreign_keys", "true") },
            schema = SyncBoardDatabase.Schema,
        )
    }
}

/** The per-user application data folder, following each desktop OS's convention. */
fun appDataDir(): File {
    val os = System.getProperty("os.name").lowercase()
    val home = System.getProperty("user.home")
    val base = when {
        "win" in os -> System.getenv("APPDATA")?.let(::File) ?: File(home, "AppData/Roaming")
        "mac" in os -> File(home, "Library/Application Support")
        else -> System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }?.let(::File) ?: File(home, ".local/share")
    }
    return File(base, "SyncBoard")
}
