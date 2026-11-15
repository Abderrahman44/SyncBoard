package org.abdat.syncboard.quiz.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.quiz.domain.Question
import org.abdat.syncboard.storage.createDatabase
import org.abdat.syncboard.storage.inMemoryDriver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SqlDelightQuizBanksTest {

    private val db = createDatabase(inMemoryDriver())
    private val repo = SqlDelightQuizBanks(db = db)

    private fun sampleQuestions(): List<Question> = listOf(
        Question(
            position = 0,
            category = "Supervised",
            prompt = "What is classification?",
            options = listOf("Continuous", "Discrete", "Reinforced", "Unsupervised"),
            correctIndex = 1,
            explanation = "Classification produces discrete classes",
        ),
        Question(
            position = 1,
            category = "Supervised",
            prompt = "What is regression?",
            options = listOf("Continuous", "Discrete", "Clustering", "Dimension reduction"),
            correctIndex = 0,
            explanation = "Regression outputs continuous values",
        ),
        Question(
            position = 2,
            category = "Unsupervised",
            prompt = "What is k-means?",
            options = listOf("Regression", "Classification", "Clustering", "Boosting"),
            correctIndex = 2,
            explanation = "k-means clusters data points",
        ),
    )

    @Test
    fun `creates bank and queries back by ID`() = runTest {
        val questions = sampleQuestions()
        val result = repo.create(
            name = "Machine Learning",
            subject = "ML",
            questions = questions,
            filePath = "/path/to/quiz.csv",
        )
        assertTrue(result.isSuccess)
        val created = result.getOrThrow()

        val loaded = repo.getBank(created.id)
        assertNotNull(loaded)
        assertEquals("Machine Learning", loaded.name)
        assertEquals("ML", loaded.subject)
        assertEquals(3, loaded.questions.size)
        assertEquals("/path/to/quiz.csv", loaded.filePath)

        val summaries = repo.observeBanks().first()
        assertEquals(1, summaries.size)
        assertEquals(3, summaries[0].questionCount)
    }

    @Test
    fun `queries categories and counts`() = runTest {
        val created = repo.create("ML", "ML", sampleQuestions()).getOrThrow()
        val categories = repo.getCategories(created.id)

        assertEquals(2, categories.size)
        val supervised = categories.first { it.category == "Supervised" }
        assertEquals(2, supervised.questionCount)
        val unsupervised = categories.first { it.category == "Unsupervised" }
        assertEquals(1, unsupervised.questionCount)
    }

    @Test
    fun `filters questions by selected categories`() = runTest {
        val created = repo.create("ML", "ML", sampleQuestions()).getOrThrow()

        // Filter only Supervised
        val supervisedOnly = repo.getQuestions(created.id, setOf("Supervised"))
        assertEquals(2, supervisedOnly.size)
        assertTrue(supervisedOnly.all { it.category == "Supervised" })

        // Filter empty category set returns all questions
        val all = repo.getQuestions(created.id, emptySet())
        assertEquals(3, all.size)
    }

    @Test
    fun `deleting bank cascades to questions`() = runTest {
        val created = repo.create("ML", "ML", sampleQuestions()).getOrThrow()
        assertNotNull(repo.getBank(created.id))

        repo.delete(created.id)
        assertNull(repo.getBank(created.id))
        assertEquals(0, repo.getQuestions(created.id).size)
    }
}
