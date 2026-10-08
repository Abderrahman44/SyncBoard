package org.abdat.syncboard.discovery.domain

import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.SessionName

/**
 * What a host advertises over mDNS (session-discovery spec, design D3). Received records are
 * untrusted: [decode] applies the text rules and size caps and returns null for anything else.
 * The PIN itself is never part of a record, only whether one is required.
 */
data class ServiceRecord(
    val protocolVersion: Int,
    val sessionId: String,
    val name: SessionName,
    val host: DisplayName,
    val pinRequired: Boolean,
) {

    fun encode(): Map<String, String> = mapOf(
        KEY_PV to protocolVersion.toString(),
        KEY_SID to sessionId,
        KEY_NAME to name.value,
        KEY_HOST to host.value,
        KEY_PIN to if (pinRequired) "1" else "0",
    )

    companion object {
        const val SERVICE_TYPE = "_syncboard._tcp"

        /** DNS-SD caps each `key=value` string at 255 bytes. */
        const val MAX_ENTRY_BYTES = 255
        const val MAX_SESSION_ID_LENGTH = 64

        private const val KEY_PV = "pv"
        private const val KEY_SID = "sid"
        private const val KEY_NAME = "name"
        private const val KEY_HOST = "host"
        private const val KEY_PIN = "pin"

        /**
         * `SyncBoard-` plus the first 8 hex digits of the session id: ASCII, short and unique per
         * session, so no platform renames or truncates it. The name users see comes from TXT.
         */
        fun instanceName(sessionId: String): String =
            "SyncBoard-" + sessionId.filter { it.isDigit() || it.lowercaseChar() in 'a'..'f' }.take(8).ifEmpty { "session" }

        /** Null unless every field passes its rule (design D3). Unknown keys are ignored. */
        fun decode(txt: Map<String, String>): ServiceRecord? {
            if (txt.any { (key, value) -> (key.encodeToByteArray().size + 1 + value.encodeToByteArray().size) > MAX_ENTRY_BYTES }) return null
            val pv = txt[KEY_PV]?.takeIf { it.length <= 9 && it.isNotEmpty() && it.all(Char::isDigit) }?.toInt() ?: return null
            val sid = txt[KEY_SID]?.takeIf { it.length in 1..MAX_SESSION_ID_LENGTH && it.all { c -> c in '!'..'~' } } ?: return null
            val name = txt[KEY_NAME]?.let { SessionName.parse(it).getOrNull() } ?: return null
            val host = txt[KEY_HOST]?.let { DisplayName.parse(it).getOrNull() } ?: return null
            val pin = when (txt[KEY_PIN]) {
                "1" -> true
                "0", null -> false
                else -> return null
            }
            return ServiceRecord(pv, sid, name, host, pin)
        }
    }
}
