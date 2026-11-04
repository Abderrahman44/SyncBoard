package org.abdat.syncboard.quiz.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.abdat.syncboard.quiz.application.QuizBanks
import org.abdat.syncboard.quiz.domain.CategorySummary
import org.abdat.syncboard.quiz.domain.Question
import org.abdat.syncboard.quiz.domain.QuizBank
import org.abdat.syncboard.quiz.domain.QuizBankSummary
import org.abdat.syncboard.quiz.domain.QuizLimits
import org.abdat.syncboard.storage.SyncBoardDatabase

sealed class QuizBankError(message: String) : Exception(message) {
    class InvalidName(val name: String) : QuizBankError("Quiz bank name must be 1-${QuizLimits.MAX_NAME_LENGTH} chars, had '$name'")
    class InvalidSubject(val subject: String) : QuizBankError("Quiz bank subject must be 1-${QuizLimits.MAX_SUBJECT_LENGTH} chars, had '$subject'")
    class EmptyQuestions : QuizBankError("Quiz bank must have at least 1 question")
    class TooManyQuestions(val count: Int) : QuizBankError("Quiz bank cannot exceed ${QuizLimits.MAX_QUESTIONS_PER_BANK} questions, had $count")
}

class SqlDelightQuizBanks(
    private val db: SyncBoardDatabase,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : QuizBanks {

    override fun observeBanks(): Flow<List<QuizBankSummary>> {
        return db.quizBankQueries.selectAllBanksWithCount()
            .asFlow()
            .mapToList(io)
            .map { rows ->
                rows.map { row ->
                    QuizBankSummary(
                        id = row.id,
                        name = row.name,
                        subject = row.subject,
                        createdAt = row.createdAt,
                        filePath = row.filePath,
                        questionCount = row.questionCount.toInt(),
                    )
                }
            }
    }

    override suspend fun getBank(id: String): QuizBank? = withContext(io) {
        val bankRow = db.quizBankQueries.selectBankById(id).executeAsOneOrNull() ?: return@withContext null
        val questionRows = db.quizBankQueries.selectQuestionsForBank(id).executeAsList()
        val questions = questionRows.map { row ->
            Question(
                position = row.position.toInt(),
                category = row.category,
                prompt = row.question,
                options = listOf(row.optionA, row.optionB, row.optionC, row.optionD),
                correctIndex = row.correct.toInt(),
                explanation = row.explanation,
            )
        }
        QuizBank(
            id = bankRow.id,
            name = bankRow.name,
            subject = bankRow.subject,
            createdAt = bankRow.createdAt,
            filePath = bankRow.filePath,
            questions = questions,
        )
    }

    override suspend fun getCategories(bankId: String): List<CategorySummary> = withContext(io) {
        db.quizBankQueries.selectCategoriesForBank(bankId).executeAsList().map { row ->
            CategorySummary(
                category = row.category,
                questionCount = row.questionCount.toInt(),
            )
        }
    }

    override suspend fun getQuestions(bankId: String, categories: Set<String>): List<Question> = withContext(io) {
        val rows = if (categories.isEmpty()) {
            db.quizBankQueries.selectQuestionsForBank(bankId).executeAsList()
        } else {
            db.quizBankQueries.selectQuestionsForBankByCategories(bankId, categories).executeAsList()
        }
        rows.map { row ->
            Question(
                position = row.position.toInt(),
                category = row.category,
                prompt = row.question,
                options = listOf(row.optionA, row.optionB, row.optionC, row.optionD),
                correctIndex = row.correct.toInt(),
                explanation = row.explanation,
            )
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    override suspend fun create(
        name: String,
        subject: String,
        questions: List<Question>,
        filePath: String?,
    ): Result<QuizBank> = withContext(io) {
        val cleanName = name.trim()
        if (cleanName.isEmpty() || cleanName.length > QuizLimits.MAX_NAME_LENGTH) {
            return@withContext Result.failure(QuizBankError.InvalidName(name))
        }
        val cleanSubject = subject.trim()
        if (cleanSubject.isEmpty() || cleanSubject.length > QuizLimits.MAX_SUBJECT_LENGTH) {
            return@withContext Result.failure(QuizBankError.InvalidSubject(subject))
        }
        if (questions.isEmpty()) {
            return@withContext Result.failure(QuizBankError.EmptyQuestions())
        }
        if (questions.size > QuizLimits.MAX_QUESTIONS_PER_BANK) {
            return@withContext Result.failure(QuizBankError.TooManyQuestions(questions.size))
        }

        val id = Uuid.random().toString()
        val timestamp = now()

        val normalizedQuestions = questions.mapIndexed { index, q ->
            q.copy(position = index)
        }

        db.transaction {
            db.quizBankQueries.insertBank(
                id = id,
                name = cleanName,
                subject = cleanSubject,
                createdAt = timestamp,
                filePath = filePath,
            )
            normalizedQuestions.forEach { q ->
                db.quizBankQueries.insertQuestion(
                    bankId = id,
                    position = q.position.toLong(),
                    category = q.category,
                    question = q.prompt,
                    optionA = q.options[0],
                    optionB = q.options[1],
                    optionC = q.options[2],
                    optionD = q.options[3],
                    correct = q.correctIndex.toLong(),
                    explanation = q.explanation,
                )
            }
        }

        val created = QuizBank(
            id = id,
            name = cleanName,
            subject = cleanSubject,
            createdAt = timestamp,
            filePath = filePath,
            questions = normalizedQuestions,
        )
        Result.success(created)
    }

    override suspend fun delete(id: String): Result<Unit> = withContext(io) {
        db.transaction {
            db.quizBankQueries.deleteQuestionsForBank(id)
            db.quizBankQueries.deleteBank(id)
        }
        Result.success(Unit)
    }
}
