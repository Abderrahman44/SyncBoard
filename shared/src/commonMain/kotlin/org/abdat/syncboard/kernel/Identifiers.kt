package org.abdat.syncboard.kernel

import kotlin.jvm.JvmInline

@JvmInline
value class SessionId(val value: String)

@JvmInline
value class BoardId(val value: String)

@JvmInline
value class PeerId(val value: String)

@JvmInline
value class ItemId(val value: String)
