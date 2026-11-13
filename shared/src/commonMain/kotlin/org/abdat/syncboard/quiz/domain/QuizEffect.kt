package org.abdat.syncboard.quiz.domain

import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.QuizMessage

/**
 * Effects emitted by the pure [QuizReferee] state machine for [QuizHost] to execute.
 */
sealed interface QuizEffect {
    /** Broadcasts [message] to every connected player. */
    data class Broadcast(val message: QuizMessage) : QuizEffect

    /** Sends [message] to one player on its reliable lane. */
    data class SendTo(val peer: PeerId, val message: QuizMessage) : QuizEffect

    /** Applies [message] to the host's own quiz view only; nothing goes on the wire. */
    data class HostView(val message: QuizMessage) : QuizEffect
}
