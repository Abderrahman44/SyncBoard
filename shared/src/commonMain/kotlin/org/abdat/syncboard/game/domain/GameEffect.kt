package org.abdat.syncboard.game.domain

import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.GameMessage

/**
 * Effects emitted by the pure [Referee] state machine for [GameHost] to execute (design D4).
 */
sealed interface GameEffect {
    /** Broadcasts [message] to every connected player. */
    data class Broadcast(val message: GameMessage) : GameEffect

    /** Sends [message] to one player on its reliable lane. */
    data class SendTo(val peer: PeerId, val message: GameMessage) : GameEffect

    /** Grants drawing permission to [peer] and removes it from all other students. */
    data class SetDrawer(val peer: PeerId?) : GameEffect

    /** Clears the game session drawing board. */
    data object ClearDrawing : GameEffect
}
