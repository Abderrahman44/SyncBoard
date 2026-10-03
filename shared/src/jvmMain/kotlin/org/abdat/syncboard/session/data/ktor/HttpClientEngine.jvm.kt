package org.abdat.syncboard.session.data.ktor

import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.cio.CIO

actual fun httpClientEngine(): HttpClientEngineFactory<*> = CIO
