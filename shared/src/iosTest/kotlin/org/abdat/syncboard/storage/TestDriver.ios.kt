package org.abdat.syncboard.storage

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import app.cash.sqldelight.driver.native.wrapConnection
import co.touchlab.sqliter.DatabaseConfiguration

actual fun inMemoryDriver(): SqlDriver = NativeSqliteDriver(
    DatabaseConfiguration(
        name = null,
        inMemory = true,
        version = SyncBoardDatabase.Schema.version.toInt(),
        create = { connection -> wrapConnection(connection) { SyncBoardDatabase.Schema.create(it) } },
        extendedConfig = DatabaseConfiguration.Extended(foreignKeyConstraints = true),
    ),
)
