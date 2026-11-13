package org.abdat.syncboard.quiz.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.quiz.data.CsvQuizParser
import org.abdat.syncboard.quiz.data.SqlDelightQuizBanks
import org.abdat.syncboard.quiz.domain.QuizReferee
import org.abdat.syncboard.quiz.domain.QuizSettings
import org.abdat.syncboard.session.application.HostQuizHooks
import org.abdat.syncboard.session.data.SyncHarness
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.QuizMessage
import org.abdat.syncboard.session.domain.QuizPhase
import org.abdat.syncboard.session.domain.SessionKind
import org.abdat.syncboard.session.domain.SessionRole
import org.abdat.syncboard.storage.createDatabase
import org.abdat.syncboard.storage.inMemoryDriver
import kotlinx.coroutines.Dispatchers

class QuizSessionIntegrationTest {

    private val mlQuizCsv = """
        Question Number,Category,Question,Option A,Option B,Option C,Option D,Correct Answer,Explanation
        1,Types of Machine Learning,Which type of machine learning uses unlabeled input data to build models based on data similarities?,Supervised learning,Unsupervised learning,Reinforcement learning,Direct learning,B,"Unsupervised learning builds models on unlabeled input data by calculating similarities, such as grouping objects in clustering."
        2,Prediction Tasks,What is the key difference between classification and regression prediction tasks?,"Classification outputs discrete class values, while regression outputs continuous values.","Classification outputs continuous values, while regression outputs discrete class values.","Classification uses unlabeled data, while regression requires reinforcement signals.","Classification is unsupervised, while regression is semi-supervised.",A,"Classification predicts discrete categorical values, whereas regression predicts continuous numeric values."
        3,Classification Algorithms,How does Logistic Regression perform binary classification based on linear regression?,By replacing weight parameters with decision tree split nodes.,By introducing a non-linear sigmoid function and setting a threshold to estimate class probabilities.,By fitting continuous data points using higher-degree polynomial functions.,By performing distance-based clustering on unlabeled samples.,B,Logistic regression builds on linear regression by introducing a sigmoid function to output conditional probabilities for binary classification.
        4,Model Effectiveness,Which pattern indicates that a machine learning model is suffering from overfitting?,Large training error and large generalization error.,Small training error and small generalization error.,"Small training error on the training set, but large generalization error on new test samples.",Large training error and small generalization error.,C,Overfitting occurs when a trained model fits training data very closely (small training error) but fails to generalize to unseen test samples (large generalization error).
        5,Model Concepts,What is the primary distinction between model parameters and hyperparameters?,"Parameters are set manually by users, while hyperparameters are learned automatically from data.","Parameters are learned or estimated automatically from training data, while hyperparameters are configurations set outside the model to guide training.",Hyperparameters are the final coefficients calculated in linear regression.,"Parameters include settings like learning rate, batch size, and the number of trees in a random forest.",B,"Parameters (such as weights and biases) are learned automatically from data, whereas hyperparameters (such as learning rate, batch size, or k) are manually configured."
        6,Feature Selection,"Which feature selection approach incorporates selection directly into the model training process using regularization (e.g., LASSO)?",Filter methods,Wrapper methods,Embedded methods,Manual heuristic search,C,"Embedded methods treat feature selection as part of model building, using regularization constraints (like LASSO) to reduce feature space complexity."
        7,Ensemble Learning,The Random Forest algorithm is constructed by combining which core techniques?,Boosting and Support Vector Machines,Bagging (bootstrap sampling) and Classification/Regression Trees (CART),k-Means clustering and Naive Bayes classifiers,Linear regression and polynomial feature mapping,B,Random Forest combines Bagging (bootstrap aggregation) with CART decision trees to aggregate predictions for improved accuracy and stability.
        8,Model Evaluation,"In classification performance evaluation, what is the formula for Precision?",TP / (TP + FP),TP / (TP + FN),(TP + TN) / (P + N),2 * Precision * Recall,A,Precision measures the proportion of true positives among all predicted positive cases: TP / (TP + FP).
        9,Cross-Validation,How does k-fold cross-validation evaluate classifier performance?,"It divides the dataset into k subsets, iteratively training on k-1 subsets and validating on 1 subset, then averaging accuracy across the k iterations.",It trains k separate models on the full dataset without using validation sets.,It evaluates scalar reward signals received from interacting with an environment.,It creates k polynomial feature transformations to reduce underfitting.,A,"k-fold cross-validation splits data into k subsets, uses each unique subset once as a validation set while training on the remaining k-1 subsets, and averages the results."
        10,Algorithms Overview,Which of the following algorithms belongs to Unsupervised Learning?,Linear Regression,Support Vector Machine (SVM),k-Nearest Neighbors (k-NN),k-Means Clustering,D,k-Means clustering is an unsupervised algorithm that groups unlabeled data into k clusters based on within-cluster similarity.
    """.trimIndent()

    @Test
    fun `import overview ml quiz csv and play full quiz match`() = runTest {
        val parseResult = CsvQuizParser.parse(mlQuizCsv)

        assertTrue(parseResult.errors.isEmpty(), "CSV parsing should have 0 errors, but had: ${parseResult.errors}")
        assertEquals(10, parseResult.questions.size)

        // Verify correct answer mappings
        assertEquals(1, parseResult.questions[0].correctIndex) // B -> 1
        assertEquals(0, parseResult.questions[1].correctIndex) // A -> 0
        assertEquals(1, parseResult.questions[2].correctIndex) // B -> 1
        assertEquals(2, parseResult.questions[3].correctIndex) // C -> 2
        assertEquals(3, parseResult.questions[9].correctIndex) // D -> 3

        // Store into SqlDelightQuizBanks
        val db = createDatabase(inMemoryDriver())
        val repo = SqlDelightQuizBanks(db = db, io = Dispatchers.Unconfined)
        val createdBank = repo.create("Machine Learning", "ML", parseResult.questions).getOrThrow()

        val banks = repo.observeBanks().first()
        assertEquals(1, banks.size)
        assertEquals("Machine Learning", banks[0].name)
        assertEquals(10, banks[0].questionCount)

        val categories = repo.getCategories(createdBank.id)
        assertEquals(10, categories.size)

        // Run full match with QuizReferee
        val hostPeer = Peer(PeerId("host-peer"), DisplayName.parse("Teacher").getOrThrow(), SessionRole.Host, canDraw = true, presenceSlot = 0)
        val studentPeer = Peer(PeerId("student-peer"), DisplayName.parse("Student").getOrThrow(), SessionRole.Student, canDraw = true, presenceSlot = 1)

        val referee = QuizReferee(hostPeer)
        referee.configure(QuizSettings(rounds = 2, seconds = 10, bankId = createdBank.id, hostPlays = true), now = 1000L)
        referee.join(studentPeer, now = 1000L)

        // Start match with 2 questions
        val questionsToPlay = parseResult.questions.take(2)
        val startEffects = referee.start(questionsToPlay, now = 1000L)

        // Verify bank sent upfront without leaking correctIndex
        val bankBroadcast = startEffects.filterIsInstance<org.abdat.syncboard.quiz.domain.QuizEffect.Broadcast>()
            .map { it.message }
            .filterIsInstance<QuizMessage.Bank>()
            .firstOrNull()
        assertNotNull(bankBroadcast)
        assertEquals(2, bankBroadcast.bank.questions.size)
        assertEquals("Types of Machine Learning", bankBroadcast.bank.questions[0].category)

        // State is in Question 0
        assertEquals(QuizPhase.Question, referee.phase)

        // Student answers Q0 correctly (Option 1 = B), Host answers Q0 incorrectly (Option 0 = A)
        val s0Effects = referee.submitAnswer(studentPeer.id, questionIndex = 0, optionIndex = 1, now = 2000L)
        val h0Effects = referee.submitAnswer(hostPeer.id, questionIndex = 0, optionIndex = 0, now = 3000L)

        // Self-paced: match remains in Question phase; players progress individually
        assertEquals(QuizPhase.Question, referee.phase)
        val studentProg1 = referee.getProgress(studentPeer.id)
        assertNotNull(studentProg1)
        assertEquals(1, studentProg1.selectedAnswers.size)
        assertEquals(false, studentProg1.completed)

        // Student answers Q1 correctly (Option 0 = A), then taps Finish
        referee.submitAnswer(studentPeer.id, questionIndex = 1, optionIndex = 0, now = 4000L)
        assertEquals(false, studentProg1.completed, "answering the last question must not finish")
        val s1Effects = referee.finish(studentPeer.id, now = 4000L)
        val studentKeyEffect = s1Effects.filterIsInstance<org.abdat.syncboard.quiz.domain.QuizEffect.SendTo>()
            .firstOrNull { it.message is QuizMessage.Key }
        assertNotNull(studentKeyEffect, "Finished student must receive individual QuizMessage.Key")
        assertEquals(studentPeer.id, studentKeyEffect.peer)
        val studentKey = studentKeyEffect.message as QuizMessage.Key
        assertEquals(2, studentKey.key.items.size)
        assertEquals(1, studentKey.key.items[0].correctIndex)
        assertEquals(0, studentKey.key.items[1].correctIndex)

        val studentProgFinal = referee.getProgress(studentPeer.id)
        assertNotNull(studentProgFinal)
        assertTrue(studentProgFinal.completed)
        assertTrue(studentProgFinal.score > 0, "Student should have earned points")

        // Host has not finished yet, match is still Question phase
        assertEquals(QuizPhase.Question, referee.phase)

        // Host answers Q1 (Option 1 = B, incorrect) and finishes
        referee.submitAnswer(hostPeer.id, questionIndex = 1, optionIndex = 1, now = 5000L)
        val h1Effects = referee.finish(hostPeer.id, now = 5000L)

        // All active players have completed -> transitions to Podium!
        assertEquals(QuizPhase.Podium, referee.phase)
        val podiumBroadcast = h1Effects.filterIsInstance<org.abdat.syncboard.quiz.domain.QuizEffect.Broadcast>()
            .firstOrNull { (it.message as? QuizMessage.State)?.state?.phase == QuizPhase.Podium }
        assertNotNull(podiumBroadcast)
    }

    @Test
    fun `offline network disconnection preserves quiz bank and recovers state upon reconnect`() = runTest {
        val parseResult = CsvQuizParser.parse(mlQuizCsv)
        val questions = parseResult.questions.take(3)

        val db = createDatabase(inMemoryDriver())
        val repo = SqlDelightQuizBanks(db = db, io = Dispatchers.Unconfined)
        val bank = repo.create("ML Quiz", "ML", questions).getOrThrow()

        lateinit var hostActor: QuizHost
        val quizHooks = object : HostQuizHooks {
            override fun admitted(peer: Peer) { hostActor.admitted(peer) }
            override fun left(peerId: PeerId) { hostActor.left(peerId) }
            override fun removed(peerId: PeerId) { hostActor.removed(peerId) }
            override fun received(from: Peer, message: QuizMessage) { hostActor.received(from, message) }
        }

        val h = SyncHarness(this, seed = 42, kind = SessionKind.Quiz, quizHooks = quizHooks)
        h.startHost()

        hostActor = QuizHost(
            hostedQuiz = h.host.asHostedQuiz(),
            quizBanks = repo,
            initialSettings = QuizSettings(rounds = 3, seconds = 15, bankId = bank.id, hostPlays = false),
            now = h.now,
        )

        // Student connects
        val studentDevice = h.addStudent("student1")
        val studentSession = checkNotNull(studentDevice.session)
        h.advance(200)

        // Host launches quiz match
        hostActor.start()
        h.advance(300)

        // Student received upfront bank and state
        val receivedBank = studentSession.quizBank.value
        assertNotNull(receivedBank, "Student must have received upfront quiz bank")
        assertEquals(3, receivedBank.questions.size)
        assertEquals(QuizPhase.Question, studentSession.quizState.value?.state?.phase)

        // --- SIMULATE OFFLINE DISCONNECTION ---
        h.net.partition("student1")
        h.advance(500)

        // Offline student RETAINS the quiz bank
        val bankWhileOffline = studentSession.quizBank.value
        assertNotNull(bankWhileOffline, "Offline student session must preserve quizBank in memory")
        assertEquals(3, bankWhileOffline.questions.size)

        // --- SIMULATE RECONNECTION ---
        h.net.heal()
        var waited = 0L
        while (studentSession.status.value !is org.abdat.syncboard.session.domain.ConnectionStatus.Live && waited < 10_000L) {
            h.advance(250)
            waited += 250
        }
        assertTrue(studentSession.status.value is org.abdat.syncboard.session.domain.ConnectionStatus.Live, "Student should be Live after reconnecting")

        // Student reconnected: bank is still intact
        assertEquals(3, studentSession.quizBank.value?.questions?.size)

        // Student submits answer for active question 0 after reconnecting
        studentSession.sendQuiz(QuizMessage.Answer(questionIndex = 0, optionIndex = 1))
        h.advance(500)

        // Match remains in Question phase, student is on Q1
        val stateAfterQ0 = studentSession.quizState.value?.state
        assertEquals(QuizPhase.Question, stateAfterQ0?.phase)

        // Student submits remaining answers (Q1 and Q2)
        studentSession.sendQuiz(QuizMessage.Answer(questionIndex = 1, optionIndex = 0))
        h.advance(500)
        studentSession.sendQuiz(QuizMessage.Answer(questionIndex = 2, optionIndex = 1))
        h.advance(500)

        // Answering everything does not finish: no key yet
        assertEquals(null, studentSession.quizKey.value)
        studentSession.sendQuiz(QuizMessage.Finish)
        h.advance(500)

        // Student receives individual answer key upon completion
        val key = studentSession.quizKey.value
        assertNotNull(key, "Completed student must receive answer key")
        assertEquals(3, key.items.size)

        // Since host does not play (hostPlays = false) and all student players completed, match moves to Podium
        val finalState = studentSession.quizState.value?.state
        assertEquals(QuizPhase.Podium, finalState?.phase)
    }

    @Test
    fun `another player answering sends no frame to a student still answering`() = runTest {
        val questions = CsvQuizParser.parse(mlQuizCsv).questions.take(3)
        val db = createDatabase(inMemoryDriver())
        val repo = SqlDelightQuizBanks(db = db, io = Dispatchers.Unconfined)
        val bank = repo.create("ML Quiz", "ML", questions).getOrThrow()

        lateinit var hostActor: QuizHost
        val quizHooks = object : HostQuizHooks {
            override fun admitted(peer: Peer) { hostActor.admitted(peer) }
            override fun left(peerId: PeerId) { hostActor.left(peerId) }
            override fun removed(peerId: PeerId) { hostActor.removed(peerId) }
            override fun received(from: Peer, message: QuizMessage) { hostActor.received(from, message) }
        }
        val h = SyncHarness(this, seed = 7, kind = SessionKind.Quiz, quizHooks = quizHooks)
        h.startHost()
        hostActor = QuizHost(
            hostedQuiz = h.host.asHostedQuiz(),
            quizBanks = repo,
            initialSettings = QuizSettings(rounds = 3, seconds = 60, bankId = bank.id, hostPlays = true),
            now = h.now,
        )
        val a = checkNotNull(h.addStudent("a").session)
        val b = checkNotNull(h.addStudent("b").session)
        h.advance(200)
        hostActor.start()
        h.advance(300)

        val bStateBefore = b.quizState.value
        assertNotNull(bStateBefore)

        // Student A and the host answer; student B (still answering) must receive nothing new.
        a.sendQuiz(QuizMessage.Answer(questionIndex = 0, optionIndex = 1))
        hostActor.submitAnswer(questionIndex = 0, optionIndex = 1)
        h.advance(500)
        assertTrue(b.quizState.value === bStateBefore, "B must not receive a state frame")

        // A finishes and starts receiving live standings; B still receives nothing.
        a.sendQuiz(QuizMessage.Answer(questionIndex = 1, optionIndex = 0))
        a.sendQuiz(QuizMessage.Answer(questionIndex = 2, optionIndex = 1))
        a.sendQuiz(QuizMessage.Finish)
        h.advance(500)
        assertNotNull(a.quizKey.value)
        val aStanding = a.quizState.value?.state
        assertEquals(QuizPhase.Question, aStanding?.phase)
        assertTrue(aStanding?.progress?.first { it.peerId == PeerId("a") }?.completed == true)
        assertTrue(b.quizState.value === bStateBefore, "B must not receive a state frame")

        // B answering is reflected live on A's results screen.
        b.sendQuiz(QuizMessage.Answer(questionIndex = 0, optionIndex = 1))
        h.advance(500)
        assertEquals(1, a.quizState.value?.state?.progress?.first { it.peerId == PeerId("b") }?.questionsAnswered)
    }
}
