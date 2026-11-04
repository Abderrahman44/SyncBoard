package org.abdat.syncboard.quiz.application

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ActiveQuiz {
    private val _host = MutableStateFlow<QuizHost?>(null)
    val host: StateFlow<QuizHost?> = _host.asStateFlow()

    fun registerHost(quizHost: QuizHost) {
        _host.value = quizHost
    }

    fun clear() {
        _host.value = null
    }
}
