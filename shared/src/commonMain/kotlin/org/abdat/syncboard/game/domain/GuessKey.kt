package org.abdat.syncboard.game.domain

/**
 * Normalizes words and guesses to comparable keys (design D7, SRS §3.11).
 *
 * Implements the six steps:
 * 1. lowercasing it;
 * 2. replacing Latin letters with diacritics by their base letters;
 * 3. removing Arabic diacritics (U+064B–U+065F, U+0670) and tatweel (U+0640), mapping أ إ آ ٱ to ا, ة to ه and ى to ي;
 * 4. turning every character that is not a letter or digit into a space and collapsing the spaces;
 * 5. dropping a leading article word (the, a, an, le, la, les, l, un, une, des), or a leading ال followed by at least two letters;
 * 6. removing the spaces.
 */
object GuessKey {

    private val ARTICLES = setOf(
        "the", "a", "an",
        "le", "la", "les", "l", "un", "une", "des",
    )

    fun of(text: String): String {
        // Step 1: lowercasing it
        val step1 = text.lowercase()

        // Step 2: replacing Latin letters with diacritics by their base letters
        val step2 = foldLatin(step1)

        // Step 3: removing Arabic diacritics and tatweel, mapping أ إ آ ٱ to ا, ة to ه and ى to ي
        val step3 = normalizeArabic(step2)

        // Step 4: turning every character that is not a letter or digit into a space and collapsing the spaces
        val step4 = collapseNonLettersDigits(step3)

        // Step 5: dropping a leading article word, or a leading ال followed by at least two letters
        val step5 = dropLeadingArticle(step4)

        // Step 6: removing the spaces
        return step5.replace(" ", "")
    }

    private fun foldLatin(s: String): String = buildString(s.length) {
        for (c in s) {
            when (c) {
                'à', 'á', 'â', 'ã', 'ä', 'å', 'ā', 'ă', 'ą' -> append('a')
                'æ' -> append("ae")
                'ç', 'ć', 'ĉ', 'ċ', 'č' -> append('c')
                'ď', 'đ' -> append('d')
                'è', 'é', 'ê', 'ë', 'ē', 'ĕ', 'ė', 'ę', 'ě' -> append('e')
                'ĝ', 'ğ', 'ġ', 'ģ' -> append('g')
                'ĥ', 'ħ' -> append('h')
                'ì', 'í', 'î', 'ï', 'ĩ', 'ī', 'ĭ', 'į', 'ı' -> append('i')
                'ĳ' -> append("ij")
                'ĵ' -> append('j')
                'ķ', 'ĸ' -> append('k')
                'ĺ', 'ļ', 'ľ', 'ŀ', 'ł' -> append('l')
                'ñ', 'ń', 'ņ', 'ň', 'ŋ' -> append('n')
                'ò', 'ó', 'ô', 'õ', 'ö', 'ø', 'ō', 'ŏ', 'ő' -> append('o')
                'œ' -> append("oe")
                'ŕ', 'ŗ', 'ř' -> append('r')
                'ś', 'ŝ', 'ş', 'š' -> append('s')
                'ß' -> append("ss")
                'ţ', 'ť', 'ŧ' -> append('t')
                'ù', 'ú', 'û', 'ü', 'ũ', 'ū', 'ŭ', 'ů', 'ű', 'ų' -> append('u')
                'ŵ' -> append('w')
                'ý', 'ÿ', 'ŷ' -> append('y')
                'ź', 'ż', 'ž' -> append('z')
                else -> append(c)
            }
        }
    }

    private fun normalizeArabic(s: String): String = buildString(s.length) {
        for (c in s) {
            when (c) {
                // Diacritics (tashkeel U+064B..U+065F, U+0670) and tatweel (U+0640)
                in '\u064B'..'\u065F', '\u0670', '\u0640' -> Unit
                'أ', 'إ', 'آ', 'ٱ' -> append('ا')
                'ة' -> append('ه')
                'ى' -> append('ي')
                else -> append(c)
            }
        }
    }

    private fun collapseNonLettersDigits(s: String): String = buildString(s.length) {
        var inSpace = false
        for (c in s) {
            if (c.isLetter() || c.isDigit()) {
                append(c)
                inSpace = false
            } else {
                if (!inSpace && length > 0) {
                    append(' ')
                    inSpace = true
                }
            }
        }
        if (isNotEmpty() && this[length - 1] == ' ') {
            deleteAt(length - 1)
        }
    }

    private fun dropLeadingArticle(s: String): String {
        if (s.isEmpty()) return s
        val words = s.split(' ')
        if (words.isEmpty()) return s

        val first = words.first()
        if (first in ARTICLES && words.size > 1) {
            return words.drop(1).joinToString(" ")
        }

        if (first.startsWith("ال")) {
            val remainder = first.substring(2)
            if (remainder.length >= 2 && remainder.all { it.isLetter() }) {
                return (listOf(remainder) + words.drop(1)).joinToString(" ")
            }
        }

        return s
    }
}
