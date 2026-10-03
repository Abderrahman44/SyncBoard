package org.abdat.syncboard.storage

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.DatabaseConfiguration

actual class DatabaseDriverFactory {
    actual fun create(): SqlDriver = NativeSqliteDriver(
        schema = SyncBoardDatabase.Schema,
        name = DATABASE_NAME,
        onConfiguration = { it.copy(extendedConfig = DatabaseConfiguration.Extended(foreignKeyConstraints = true)) },
    )
}
