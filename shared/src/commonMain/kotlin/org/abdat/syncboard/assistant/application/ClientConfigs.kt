package org.abdat.syncboard.assistant.application

import org.abdat.syncboard.assistant.domain.AiClient
import org.abdat.syncboard.assistant.domain.ClientEntry
import org.abdat.syncboard.assistant.domain.ClientStatus
import org.abdat.syncboard.assistant.domain.SetUpResult

/**
 * The AI clients' own config files (mcp-client-setup spec, design E2–E3). Only the desktop has them.
 * [check] reads only and compares token hashes; [setUp] writes only when the user presses a button.
 */
interface ClientConfigs {
    suspend fun check(port: Int, tokenHash: String?): Map<AiClient, ClientStatus>
    suspend fun setUp(client: AiClient, entry: ClientEntry): SetUpResult
}
