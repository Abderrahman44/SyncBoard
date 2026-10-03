package org.abdat.syncboard.storage

import app.cash.sqldelight.db.SqlDriver

/**
 * Opens the app database for this platform, with foreign keys on. Only `data` adapters and the
 * composition root may use the `storage` package (enforced by `ArchitectureTest`).
 */
expect class DatabaseDriverFactory {
    fun create(): SqlDriver
}

/** The database file name on every platform. */
internal const val DATABASE_NAME = "syncboard.db"

fun createDatabase(driver: SqlDriver): SyncBoardDatabase = SyncBoardDatabase(driver)
