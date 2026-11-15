package org.abdat.syncboard.quiz.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CsvQuizParserTest {

    @Test
    fun `parses valid CSV with letters for correct answers`() {
        val csv = """
            Question Number,Category,Question,Option A,Option B,Option C,Option D,Correct Answer,Explanation
            1,Math,What is 2+2?,3,4,5,6,B,Basic arithmetic
            2,Science,Which gas do plants absorb?,Oxygen,Nitrogen,Carbon Dioxide,Hydrogen,C,Photosynthesis
        """.trimIndent()

        val result = CsvQuizParser.parse(csv)
        assertTrue(result.isSuccess)
        assertEquals(2, result.questions.size)

        val q1 = result.questions[0]
        assertEquals(0, q1.position)
        assertEquals("Math", q1.category)
        assertEquals("What is 2+2?", q1.prompt)
        assertEquals(listOf("3", "4", "5", "6"), q1.options)
        assertEquals(1, q1.correctIndex) // B -> 1
        assertEquals("Basic arithmetic", q1.explanation)

        val q2 = result.questions[1]
        assertEquals(1, q2.position)
        assertEquals("Science", q2.category)
        assertEquals(2, q2.correctIndex) // C -> 2
    }

    @Test
    fun `parses valid CSV with numeric indices for correct answers`() {
        val csv = """
            Question Number,Category,Question,Option A,Option B,Option C,Option D,Correct Answer,Explanation
            1,General,First option is right?,Yes,No,Maybe,Never,0,Zero based index
            2,General,Last option is right?,No,No,No,Yes,3,Three is fourth
        """.trimIndent()

        val result = CsvQuizParser.parse(csv)
        assertTrue(result.isSuccess)
        assertEquals(0, result.questions[0].correctIndex)
        assertEquals(3, result.questions[1].correctIndex)
    }

    @Test
    fun `handles quoted fields with commas and newlines and escaped quotes`() {
        val csv = """
            "Question Number","Category","Question","Option A","Option B","Option C","Option D","Correct Answer","Explanation"
            1,"Machine Learning","What is ""overfitting""?","High train error, high test error","Low train error,
            high test error","Good generalization","None of the above",B,"Occurs when model learns ""noise""."
        """.trimIndent()

        val result = CsvQuizParser.parse(csv)
        assertTrue(result.isSuccess)
        assertEquals(1, result.questions.size)
        val q = result.questions[0]
        assertEquals("Machine Learning", q.category)
        assertEquals("What is \"overfitting\"?", q.prompt)
        assertTrue(q.options[1].contains("\n"))
        assertEquals("Occurs when model learns \"noise\".", q.explanation)
    }

    @Test
    fun `reports line-numbered errors on invalid rows`() {
        val csv = """
            Question Number,Category,Question,Option A,Option B,Option C,Option D,Correct Answer,Explanation
            1,Math,Valid question,1,2,3,4,A,Fine
            2,Math,Missing an option,1,,3,4,A,Bad
            3,Math,Invalid answer,1,2,3,4,Z,Bad
            4,Math,,1,2,3,4,A,Missing prompt
        """.trimIndent()

        val result = CsvQuizParser.parse(csv)
        assertFalse(result.isSuccess)
        assertEquals(3, result.errors.size)
        assertEquals(3, result.errors[0].lineNumber)
        assertTrue(result.errors[0].message.contains("Option B is missing or empty"))
        assertEquals(4, result.errors[1].lineNumber)
        assertTrue(result.errors[1].message.contains("Invalid correct answer 'Z'"))
        assertEquals(5, result.errors[2].lineNumber)
        assertTrue(result.errors[2].message.contains("Question prompt is missing"))
    }

    @Test
    fun `reports error on empty CSV`() {
        val result = CsvQuizParser.parse("")
        assertFalse(result.isSuccess)
        assertEquals(1, result.errors.size)
    }

    @Test
    fun `AI prompt template header and sample row parse with zero errors`() {
        assertTrue(CsvQuizParser.AI_PROMPT_TEMPLATE.contains(CsvQuizParser.CSV_HEADER))
        assertTrue(CsvQuizParser.AI_PROMPT_TEMPLATE.contains(CsvQuizParser.SAMPLE_CSV_ROW))

        val sampleCsv = "${CsvQuizParser.CSV_HEADER}\n${CsvQuizParser.SAMPLE_CSV_ROW}"
        val result = CsvQuizParser.parse(sampleCsv)
        assertTrue(result.isSuccess, "Expected sample CSV row to parse without errors, but got: ${result.errors}")
        assertEquals(1, result.questions.size)
        val q = result.questions.first()
        assertEquals("Types of Machine Learning", q.category)
        assertEquals(1, q.correctIndex)
    }
}
