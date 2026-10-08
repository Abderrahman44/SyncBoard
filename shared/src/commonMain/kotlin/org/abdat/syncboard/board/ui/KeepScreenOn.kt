package org.abdat.syncboard.board.ui

import androidx.compose.runtime.Composable

/**
 * While [enabled], the screen does not turn off by itself (hosting-keep-alive spec): a host keeps
 * presenting. Android sets the view's keep-screen-on flag; on iOS `IosHostingKeepAlive` already
 * disables auto-lock for the whole session; desktops have no auto-lock to fight.
 */
@Composable
internal expect fun KeepScreenOn(enabled: Boolean)
