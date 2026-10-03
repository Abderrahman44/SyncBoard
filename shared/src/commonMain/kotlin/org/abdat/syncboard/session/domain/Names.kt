package org.abdat.syncboard.session.domain

import kotlin.jvm.JvmInline
import org.abdat.syncboard.kernel.TextLimits
import org.abdat.syncboard.kernel.TextRules

/** A valid session name: one line, 1…[TextLimits.sessionName] characters. */
@JvmInline
value class SessionName private constructor(val value: String) {

    companion object {
        /** Fails with [org.abdat.syncboard.kernel.InvalidText]. */
        fun parse(raw: String, limits: TextLimits = TextLimits()): Result<SessionName> =
            TextRules.singleLine(raw, limits.sessionName).map(::SessionName)
    }
}

/** A person's or device's name: one line, 1…[TextLimits.displayName] characters. Personal data, so [toString] is redacted. */
@JvmInline
value class DisplayName private constructor(val value: String) {

    override fun toString(): String = "DisplayName(len=${value.length})"

    companion object {
        private val FALLBACK = parse("SyncBoard device").getOrThrow()

        /** Fails with [org.abdat.syncboard.kernel.InvalidText]. */
        fun parse(raw: String, limits: TextLimits = TextLimits()): Result<DisplayName> =
            TextRules.singleLine(raw, limits.displayName).map(::DisplayName)

        /**
         * Platform device names are outside the user's control, so they are made safe instead of
         * rejected: the first characters that fit if they are valid, else "SyncBoard device".
         */
        fun fromDevice(raw: String): DisplayName =
            parse(raw.take(TextLimits().displayName)).getOrDefault(FALLBACK)
    }
}
