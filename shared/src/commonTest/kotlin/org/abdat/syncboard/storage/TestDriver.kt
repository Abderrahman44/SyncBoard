package org.abdat.syncboard.storage

import app.cash.sqldelight.db.SqlDriver

/** A fresh, empty in-memory database with the current schema and foreign keys on. */
expect fun inMemoryDriver(): SqlDriver
