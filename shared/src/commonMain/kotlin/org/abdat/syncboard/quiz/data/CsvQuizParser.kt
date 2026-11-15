package org.abdat.syncboard.quiz.data

import org.abdat.syncboard.quiz.domain.Question
import org.abdat.syncboard.quiz.domain.QuizLimits

data class CsvParseError(
    val lineNumber: Int,
    val message: String,
)

data class CsvQuizResult(
    val questions: List<Question>,
    val errors: List<CsvParseError>,
) {
    val isSuccess: Boolean get() = errors.isEmpty() && questions.isNotEmpty()
}

/**
 * RFC 4180-compliant CSV parser for quiz questions.
 * Handles quoted fields, embedded commas, newlines, and escaped quotes ("").
 */
object CsvQuizParser {

    const val CSV_HEADER: String =
        "Question Number,Category,Question,Option A,Option B,Option C,Option D,Correct Answer,Explanation"

    const val SAMPLE_CSV_ROW: String =
        "1,Types of Machine Learning,Which type of machine learning uses unlabeled input data to build models based on data similarities?,Supervised learning,Unsupervised learning,Reinforcement learning,Direct learning,B,\"Unsupervised learning builds models on unlabeled input data by calculating similarities, such as grouping objects in clustering.\""

    val AI_PROMPT_TEMPLATE: String = buildString {
        appendLine("Generate a downloadable CSV file (.csv) for a multiple-choice quiz using this exact header row:")
        appendLine(CSV_HEADER)
        appendLine()
        appendLine("Strict formatting rules:")
        appendLine("1. Include all 9 columns in every row; all 4 options (Option A to Option D) must be non-empty.")
        appendLine("2. \"Correct Answer\" must be a single letter: A, B, C, or D (do NOT write the full option text).")
        appendLine("3. Follow RFC 4180: wrap any field containing commas, quotes, or newlines in double quotes (\"...\"), and escape internal double quotes by doubling them (\"\").")
        appendLine("4. Keep Question and Option texts under ${QuizLimits.MAX_PROMPT_LENGTH} characters, and Category under ${QuizLimits.MAX_CATEGORY_LENGTH} characters.")
        appendLine("5. Provide the final result as a downloadable .csv file.")
        appendLine()
        appendLine("Example row:")
        appendLine(SAMPLE_CSV_ROW)
        appendLine()
        append("Topic: ")
    }

    fun parse(csvText: String): CsvQuizResult {
        val records = parseRecords(csvText)
        if (records.isEmpty()) {
            return CsvQuizResult(
                questions = emptyList(),
                errors = listOf(CsvParseError(1, "CSV file is empty")),
            )
        }

        val headerRow = records.first()
        val headerMap = mapHeaders(headerRow.fields)
        val dataRows = records.drop(1)

        if (dataRows.isEmpty()) {
            return CsvQuizResult(
                questions = emptyList(),
                errors = listOf(CsvParseError(1, "CSV has header but no data rows")),
            )
        }

        val questions = mutableListOf<Question>()
        val errors = mutableListOf<CsvParseError>()

        dataRows.forEach { record ->
            // Skip completely empty lines
            if (record.fields.all { it.isBlank() }) return@forEach

            val rowErrors = mutableListOf<String>()

            fun getField(column: Column): String? {
                val index = headerMap[column] ?: return null
                return record.fields.getOrNull(index)?.trim()
            }

            val prompt = getField(Column.QUESTION)
            if (prompt.isNullOrBlank()) {
                rowErrors.add("Question prompt is missing or blank")
            } else if (prompt.length > QuizLimits.MAX_PROMPT_LENGTH) {
                rowErrors.add("Question prompt exceeds ${QuizLimits.MAX_PROMPT_LENGTH} characters")
            }

            val category = getField(Column.CATEGORY)?.takeIf { it.isNotBlank() } ?: "General"
            if (category.length > QuizLimits.MAX_CATEGORY_LENGTH) {
                rowErrors.add("Category exceeds ${QuizLimits.MAX_CATEGORY_LENGTH} characters")
            }

            val optA = getField(Column.OPTION_A)
            val optB = getField(Column.OPTION_B)
            val optC = getField(Column.OPTION_C)
            val optD = getField(Column.OPTION_D)

            val rawOptions = listOf(optA, optB, optC, optD)
            val options = mutableListOf<String>()
            rawOptions.forEachIndexed { i, opt ->
                val label = ('A' + i)
                if (opt.isNullOrBlank()) {
                    rowErrors.add("Option $label is missing or empty")
                } else if (opt.length > QuizLimits.MAX_OPTION_LENGTH) {
                    rowErrors.add("Option $label exceeds ${QuizLimits.MAX_OPTION_LENGTH} characters")
                } else {
                    options.add(opt)
                }
            }

            val rawCorrect = getField(Column.CORRECT_ANSWER)
            val correctIndex = parseCorrectAnswer(rawCorrect)
            if (correctIndex == null) {
                rowErrors.add("Invalid correct answer '${rawCorrect ?: ""}'. Expected A, B, C, D or 0, 1, 2, 3")
            }

            val explanation = getField(Column.EXPLANATION)?.takeIf { it.isNotBlank() }

            if (rowErrors.isNotEmpty()) {
                errors.add(CsvParseError(record.lineNumber, rowErrors.joinToString("; ")))
            } else {
                questions.add(
                    Question(
                        position = questions.size,
                        category = category,
                        prompt = prompt!!,
                        options = options,
                        correctIndex = correctIndex!!,
                        explanation = explanation,
                    )
                )
            }
        }

        return CsvQuizResult(questions, errors)
    }

    private fun parseCorrectAnswer(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        return when (raw.trim().uppercase()) {
            "A", "0" -> 0
            "B", "1" -> 1
            "C", "2" -> 2
            "D", "3" -> 3
            else -> null
        }
    }

    private enum class Column {
        QUESTION_NUMBER,
        CATEGORY,
        QUESTION,
        OPTION_A,
        OPTION_B,
        OPTION_C,
        OPTION_D,
        CORRECT_ANSWER,
        EXPLANATION,
    }

    private fun mapHeaders(headers: List<String>): Map<Column, Int> {
        val map = mutableMapOf<Column, Int>()
        headers.forEachIndexed { index, header ->
            val clean = header.trim().lowercase().replace("_", " ").replace("-", " ")
            when {
                clean in setOf("question number", "number", "no", "#", "id", "q#", "qno") ->
                    map[Column.QUESTION_NUMBER] = index
                clean in setOf("category", "topic", "tag", "subject") ->
                    map[Column.CATEGORY] = index
                clean in setOf("question", "prompt", "question text", "query") ->
                    map[Column.QUESTION] = index
                clean in setOf("option a", "a", "choice a") ->
                    map[Column.OPTION_A] = index
                clean in setOf("option b", "b", "choice b") ->
                    map[Column.OPTION_B] = index
                clean in setOf("option c", "c", "choice c") ->
                    map[Column.OPTION_C] = index
                clean in setOf("option d", "d", "choice d") ->
                    map[Column.OPTION_D] = index
                clean in setOf("correct answer", "correct", "answer", "solution") ->
                    map[Column.CORRECT_ANSWER] = index
                clean in setOf("explanation", "explain", "rationale", "notes") ->
                    map[Column.EXPLANATION] = index
            }
        }
        return map
    }

    private data class RawRecord(val lineNumber: Int, val fields: List<String>)

    /**
     * Parses the CSV string into records with 1-based start line numbers.
     * Complies with RFC 4180 for quotes, escaped quotes, and multiline values.
     */
    private fun parseRecords(text: String): List<RawRecord> {
        val records = mutableListOf<RawRecord>()
        val fields = mutableListOf<String>()
        val currentField = StringBuilder()

        var inQuotes = false
        var currentLineNumber = 1
        var recordStartLine = 1
        var i = 0
        val length = text.length

        fun commitField() {
            fields.add(currentField.toString())
            currentField.clear()
        }

        fun commitRecord() {
            commitField()
            if (fields.any { it.isNotEmpty() }) {
                records.add(RawRecord(recordStartLine, fields.toList()))
            }
            fields.clear()
            recordStartLine = currentLineNumber
        }

        while (i < length) {
            val c = text[i]

            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < length && text[i + 1] == '"') {
                        currentField.append('"')
                        i++ // Skip second quote
                    } else {
                        inQuotes = false
                    }
                } else {
                    if (c == '\n') currentLineNumber++
                    currentField.append(c)
                }
            } else {
                when (c) {
                    '"' -> {
                        inQuotes = true
                    }
                    ',' -> {
                        commitField()
                    }
                    '\r' -> {
                        if (i + 1 < length && text[i + 1] == '\n') {
                            i++
                        }
                        currentLineNumber++
                        commitRecord()
                    }
                    '\n' -> {
                        currentLineNumber++
                        commitRecord()
                    }
                    else -> {
                        currentField.append(c)
                    }
                }
            }
            i++
        }

        if (fields.isNotEmpty() || currentField.isNotEmpty() || inQuotes) {
            commitRecord()
        }

        return records
    }
}
