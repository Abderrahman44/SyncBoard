package org.abdat.syncboard.kernel

/** A single-line user text broke the text rules. Never carries the rejected input. */
class InvalidText(val reason: Reason) : SyncBoardError() {
    enum class Reason { Blank, TooLong, BadCharacter }
}

/** All text length limits in one place (domain_design §9.5). */
data class TextLimits(
    val sessionName: Int = 40,
    val displayName: Int = 32,
    val boardTitle: Int = 80,
)

/** Rules for names and titles typed by a user or reported by a device (domain_design §9.2). */
object TextRules {

    /**
     * Trims [raw], then rejects, in order: a blank result, control characters, line breaks and
     * bidi override/isolate characters, then a result longer than [max]. Fails with [InvalidText].
     */
    fun singleLine(raw: String, max: Int): Result<String> {
        val text = raw.trim()
        val reason = when {
            text.isEmpty() -> InvalidText.Reason.Blank
            text.any(::isBadCharacter) -> InvalidText.Reason.BadCharacter
            text.length > max -> InvalidText.Reason.TooLong
            else -> return Result.success(text)
        }
        return Result.failure(InvalidText(reason))
    }

    /**
     * Cleans the text of a board text item: `\r\n`, `\r` and Unicode line separators become `\n`,
     * and every other control character except `\t` is dropped. Never fails; limits are checked by
     * the board.
     */
    fun boardText(raw: String): String = buildString(raw.length) {
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            when {
                c == '\r' -> {
                    append('\n')
                    if (i + 1 < raw.length && raw[i + 1] == '\n') i++
                }
                c == '\u2028' || c == '\u2029' -> append('\n')
                c == '\n' || c == '\t' -> append(c)
                c.isISOControl() -> Unit
                else -> append(c)
            }
            i++
        }
    }

    /** Control characters (which include `\n`, `\r` and `\t`), Unicode line breaks and bidi controls. */
    private fun isBadCharacter(c: Char): Boolean =
        c.isISOControl() || c == ' ' || c == ' ' || c in '‪'..'‮' || c in '⁦'..'⁩'
}
