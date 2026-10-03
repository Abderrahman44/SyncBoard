package org.abdat.syncboard

import androidx.compose.ui.window.ComposeUIViewController
import org.abdat.syncboard.storage.DatabaseDriverFactory

fun MainViewController() = ComposeUIViewController { App(DatabaseDriverFactory()) }
