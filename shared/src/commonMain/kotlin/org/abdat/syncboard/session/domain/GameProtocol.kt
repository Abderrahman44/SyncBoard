package org.abdat.syncboard.session.domain

import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.PeerId

const val GAME_MAX_SCORE: Int = 2000

/**
 * The game protocol as domain values (design D2). `GameMessage` is a peer-visible part of
 * Draw & Guess that travels over the wire as a `game` frame. The protocol layer owns these
 * types because they ride on the session transport; the *rules* live in `game/domain`.
 */
sealed interface GameMessage {

    // ── Host → student ──────────────────────────────────────────────────

    /** A full snapshot of the game state; sent on every phase/score/roster change and to each joiner. */
    data class State(val state: PublicGameState) : GameMessage

    /** One new public feed entry (a guess line, timeout, etc.); cheaper than a full snapshot. */
    data class Feed(val entry: FeedEntry) : GameMessage

    /** The object of the round, sent only to the drawer. [round] lets the client drop stale secrets. */
    data class Secret(val round: Int, val name: String, val picture: ObjectPicture?) : GameMessage

    /** A private "close" notice, sent only to the author of a close guess. */
    data class Close(val text: String) : GameMessage

    // ── Student → host ──────────────────────────────────────────────────

    /** A guess text from a guesser. */
    data class Guess(val text: String) : GameMessage

    /** The drawer submits a secret custom word during Choosing phase. */
    data class ChooseWord(val word: String) : GameMessage

    /** The drawer asks the host to clear the game board. */
    data object ClearRequest : GameMessage
}

// ─── Public state ────────────────────────────────────────────────────────────

enum class GamePhase { Lobby, Choosing, Round, Reveal, Podium }

data class GameSettingsWire(
    val rounds: Int,
    val seconds: Int,
    val deck: String,
    val hostPlays: Boolean,
    val customWords: Boolean = false,
)

data class PublicGameState(
    val phase: GamePhase,
    val settings: GameSettingsWire,
    /** 1-based; null in the Lobby. */
    val round: Int? = null,
    /** Milliseconds left in the current round or reveal; null in the Lobby and Podium. */
    val remaining: Long? = null,
    /** The drawer's peer id; only in Round. */
    val drawer: PeerId? = null,
    /** The hint (blanks); only in Round. */
    val hint: String? = null,
    val scores: List<ScoreLine>,
    val feed: List<FeedEntry>,
    /** Present only in the Reveal phase. */
    val reveal: RevealInfo? = null,
)

data class ScoreLine(
    val peer: PeerId,
    val name: DisplayName,
    val points: Int,
    val online: Boolean,
)

enum class FeedEntryKind { Drawing, Wrong, Guessed, Timeout, Skipped, DrawerLeft, DrawerSkipped }

data class FeedEntry(
    val kind: FeedEntryKind,
    /** The peer associated with the entry, if any (e.g. drawer, guesser). */
    val peer: PeerId? = null,
    /** Human-readable text, e.g. the wrong guess or "Ada guessed it!". */
    val text: String? = null,
)

/** The picture of a game object: an emoji text, an asset hash or nothing. */
sealed interface ObjectPicture {
    /** 1–16 characters, no letters or digits. */
    data class Emoji(val text: String) : ObjectPicture

    /** 64 lowercase hex chars (SHA-256). */
    data class Asset(val id: AssetId) : ObjectPicture
}

enum class RoundOutcome { Guessed, Timeout, Skipped, DrawerLeft }

data class RevealInfo(
    val name: String,
    val picture: ObjectPicture?,
    val outcome: RoundOutcome,
    /** Non-null only when [outcome] is [RoundOutcome.Guessed]. */
    val guesser: PeerId? = null,
    /** Points awarded to the guesser, if any. */
    val points: Int? = null,
    /** Points awarded to the drawer (50), if guessed. */
    val drawerPoints: Int? = null,
)
