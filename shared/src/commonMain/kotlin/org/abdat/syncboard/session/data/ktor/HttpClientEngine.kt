package org.abdat.syncboard.session.data.ktor

import io.ktor.client.engine.HttpClientEngineFactory

/** The client engine of this platform (design D10): CIO on Android and desktop, Darwin on iOS. */
expect fun httpClientEngine(): HttpClientEngineFactory<*>
