package org.abdat.syncboard.designsystem.adaptive

import androidx.compose.ui.platform.ClipEntry

/** A plain-text clipboard entry; each platform wraps text differently. */
expect fun plainTextClipEntry(text: String): ClipEntry
