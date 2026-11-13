package org.abdat.syncboard.game.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import kotlinx.collections.immutable.persistentListOf
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.game.domain.RankedScore
import org.abdat.syncboard.game.presentation.DeckOptionUi
import org.abdat.syncboard.game.presentation.FeedLineUi
import org.abdat.syncboard.game.presentation.GameTool
import org.abdat.syncboard.game.presentation.GameUiState
import org.abdat.syncboard.game.presentation.ScoreLineUi
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.ObjectPicture
import org.abdat.syncboard.session.domain.RevealInfo
import org.abdat.syncboard.session.domain.RoundOutcome
import org.abdat.syncboard.session.domain.SessionRole

// region Fixtures

private fun sampleStrokes() = persistentListOf(
    FreehandStroke(
        id = ItemId("s1"),
        points = listOf(
            Point(120f, 160f),
            Point(140f, 140f),
            Point(180f, 140f),
            Point(200f, 160f),
            Point(200f, 220f),
            Point(180f, 240f),
            Point(140f, 240f),
            Point(120f, 220f),
            Point(120f, 160f),
        ),
        ink = InkColor.Black,
        width = StrokeWidth.Medium,
    ),
    FreehandStroke(
        id = ItemId("s2"),
        points = listOf(
            Point(150f, 180f),
            Point(150f, 200f),
            Point(170f, 200f),
            Point(170f, 180f),
        ),
        ink = InkColor.Blue,
        width = StrokeWidth.Thin,
    ),
)

internal fun sampleHostLobbyState() = GameUiState(
    sessionId = SessionId("game-1"),
    boardId = BoardId("board-1"),
    sessionName = "Draw & Guess Party",
    phase = GamePhase.Lobby,
    role = SessionRole.Host,
    isHost = true,
    availableDecks = persistentListOf(
        DeckOptionUi("builtin-fr", "Objets du quotidien", 50, true, "Français"),
        DeckOptionUi("builtin-en", "Everyday things", 50, true, "English"),
        DeckOptionUi("builtin-ar", "أشياء يومية", 50, true, "العربية"),
    ),
    settingsRounds = 5,
    settingsSeconds = 60,
    settingsDeckId = "builtin-fr",
    settingsHostPlays = true,
    canStart = true,
    scores = persistentListOf(
        ScoreLineUi(PeerId("host"), "Marie (Host)", 0, isLocal = true),
        ScoreLineUi(PeerId("p1"), "Karim", 0),
        ScoreLineUi(PeerId("p2"), "Hélène", 0),
        ScoreLineUi(PeerId("p3"), "Lucas", 0),
        ScoreLineUi(PeerId("p4"), "Élise", 0),
    ),
    joinLink = "syncboard://join?host=192.168.1.42&port=8080",
)

internal fun sampleStudentLobbyState() = GameUiState(
    sessionId = SessionId("game-1"),
    boardId = BoardId("board-1"),
    sessionName = "Draw & Guess Party",
    phase = GamePhase.Lobby,
    role = SessionRole.Student,
    isHost = false,
    settingsRounds = 5,
    settingsSeconds = 60,
    settingsDeckId = "builtin-fr",
    scores = persistentListOf(
        ScoreLineUi(PeerId("host"), "Marie (Host)", 0),
        ScoreLineUi(PeerId("p1"), "Karim", 0, isLocal = true),
        ScoreLineUi(PeerId("p2"), "Hélène", 0),
        ScoreLineUi(PeerId("p3"), "Lucas", 0),
    ),
)

internal fun sampleDrawerChoosingState() = GameUiState(
    sessionId = SessionId("game-1"),
    boardId = BoardId("board-1"),
    sessionName = "Draw & Guess Party",
    phase = GamePhase.Choosing,
    role = SessionRole.Student,
    isDrawer = true,
    isChoosing = true,
    canChooseWord = true,
    drawerName = "Karim",
    customWordInput = "Éléphant",
    remainingMillis = 12_000L,
    currentRound = 2,
    totalRounds = 5,
    scores = persistentListOf(
        ScoreLineUi(PeerId("p1"), "Karim", 120, isDrawer = true, isLocal = true),
        ScoreLineUi(PeerId("host"), "Marie", 80),
        ScoreLineUi(PeerId("p2"), "Hélène", 50),
    ),
)

internal fun sampleGuesserWaitingState() = GameUiState(
    sessionId = SessionId("game-1"),
    boardId = BoardId("board-1"),
    sessionName = "Draw & Guess Party",
    phase = GamePhase.Choosing,
    role = SessionRole.Student,
    isDrawer = false,
    isChoosing = true,
    canChooseWord = false,
    drawerName = "Marie",
    remainingMillis = 11_000L,
    currentRound = 2,
    totalRounds = 5,
    scores = persistentListOf(
        ScoreLineUi(PeerId("host"), "Marie", 80, isDrawer = true),
        ScoreLineUi(PeerId("p1"), "Karim", 120),
        ScoreLineUi(PeerId("p2"), "Hélène", 50, isLocal = true),
    ),
)

internal fun sampleDrawerRoundState() = GameUiState(
    sessionId = SessionId("game-1"),
    boardId = BoardId("board-1"),
    sessionName = "Draw & Guess Party",
    phase = GamePhase.Round,
    role = SessionRole.Student,
    isDrawer = true,
    secret = GameMessage.Secret(1, "Éléphant", ObjectPicture.Emoji("🐘")),
    currentRound = 2,
    totalRounds = 5,
    remainingMillis = 42_000L,
    activeTool = GameTool.Pen,
    penInk = InkColor.Black,
    penWidth = StrokeWidth.Medium,
    items = sampleStrokes(),
    scores = persistentListOf(
        ScoreLineUi(PeerId("p1"), "Karim", 120, isDrawer = true, isLocal = true),
        ScoreLineUi(PeerId("p2"), "Hélène", 80),
        ScoreLineUi(PeerId("host"), "Marie", 50),
    ),
    feed = persistentListOf(
        FeedLineUi("Hélène guessed it!", isClose = false, isSystem = true),
    ),
)

internal fun sampleGuesserRoundState() = GameUiState(
    sessionId = SessionId("game-1"),
    boardId = BoardId("board-1"),
    sessionName = "Draw & Guess Party",
    phase = GamePhase.Round,
    role = SessionRole.Student,
    isDrawer = false,
    drawerName = "Karim",
    hint = "E _ _ _ _ _ _ _",
    currentRound = 2,
    totalRounds = 5,
    remainingMillis = 35_000L,
    guessText = "Elephnt",
    isGuessFieldEnabled = true,
    items = sampleStrokes(),
    scores = persistentListOf(
        ScoreLineUi(PeerId("p1"), "Karim", 120, isDrawer = true),
        ScoreLineUi(PeerId("p2"), "Hélène", 80),
        ScoreLineUi(PeerId("host"), "Marie", 50, isLocal = true),
    ),
    feed = persistentListOf(
        FeedLineUi("Lucas: Lion", isClose = false, isSystem = false),
        FeedLineUi("Elephnt is close!", isClose = true, isSystem = false),
        FeedLineUi("Hélène guessed it!", isClose = false, isSystem = true),
    ),
)

internal fun sampleRevealState() = GameUiState(
    sessionId = SessionId("game-1"),
    boardId = BoardId("board-1"),
    sessionName = "Draw & Guess Party",
    phase = GamePhase.Reveal,
    role = SessionRole.Student,
    currentRound = 2,
    totalRounds = 5,
    reveal = RevealInfo(
        name = "Éléphant",
        picture = ObjectPicture.Emoji("🐘"),
        outcome = RoundOutcome.Guessed,
        guesser = PeerId("p2"),
        points = 88,
        drawerPoints = 50,
    ),
    scores = persistentListOf(
        ScoreLineUi(PeerId("p1"), "Karim", 170),
        ScoreLineUi(PeerId("p2"), "Hélène", 168, isLocal = true),
        ScoreLineUi(PeerId("host"), "Marie", 80),
    ),
    feed = persistentListOf(
        FeedLineUi("Hélène guessed it! (+88 pts)", isClose = false, isSystem = true),
    ),
)

internal fun samplePodiumState() = GameUiState(
    sessionId = SessionId("game-1"),
    boardId = BoardId("board-1"),
    sessionName = "Draw & Guess Party",
    phase = GamePhase.Podium,
    role = SessionRole.Student,
    currentRound = 5,
    totalRounds = 5,
    podiumScores = persistentListOf(
        RankedScore(1, PeerId("p1"), DisplayName.parse("Karim").getOrThrow(), 420, true),
        RankedScore(2, PeerId("p2"), DisplayName.parse("Hélène").getOrThrow(), 380, true),
        RankedScore(3, PeerId("p3"), DisplayName.parse("Lucas").getOrThrow(), 250, true),
        RankedScore(4, PeerId("p4"), DisplayName.parse("Élise").getOrThrow(), 180, true),
        RankedScore(5, PeerId("local"), DisplayName.parse("Marie").getOrThrow(), 120, true),
    ),
    scores = persistentListOf(
        ScoreLineUi(PeerId("p1"), "Karim", 420),
        ScoreLineUi(PeerId("p2"), "Hélène", 380),
        ScoreLineUi(PeerId("p3"), "Lucas", 250),
        ScoreLineUi(PeerId("p4"), "Élise", 180),
        ScoreLineUi(PeerId("local"), "Marie", 120, isLocal = true),
    ),
)

// endregion

// region 1. Host Lobby Previews

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameHostLobbyPreviewCompactLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    GameScreenContent(sampleHostLobbyState())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameHostLobbyPreviewCompactDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    GameScreenContent(sampleHostLobbyState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameHostLobbyPreviewExpandedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    GameScreenContent(sampleHostLobbyState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameHostLobbyPreviewExpandedDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    GameScreenContent(sampleHostLobbyState())
}

// endregion

// region 2. Student Lobby Previews

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameStudentLobbyPreviewCompactLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    GameScreenContent(sampleStudentLobbyState())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameStudentLobbyPreviewCompactDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    GameScreenContent(sampleStudentLobbyState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameStudentLobbyPreviewExpandedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    GameScreenContent(sampleStudentLobbyState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameStudentLobbyPreviewExpandedDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    GameScreenContent(sampleStudentLobbyState())
}

// endregion

// region 3. Drawer Choosing Word Previews

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameDrawerChoosingPreviewCompactLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    GameScreenContent(sampleDrawerChoosingState())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameDrawerChoosingPreviewCompactDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    GameScreenContent(sampleDrawerChoosingState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameDrawerChoosingPreviewExpandedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    GameScreenContent(sampleDrawerChoosingState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameDrawerChoosingPreviewExpandedDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    GameScreenContent(sampleDrawerChoosingState())
}

// endregion

// region 4. Guesser Waiting Previews

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameGuesserWaitingPreviewCompactLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    GameScreenContent(sampleGuesserWaitingState())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameGuesserWaitingPreviewCompactDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    GameScreenContent(sampleGuesserWaitingState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameGuesserWaitingPreviewExpandedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    GameScreenContent(sampleGuesserWaitingState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameGuesserWaitingPreviewExpandedDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    GameScreenContent(sampleGuesserWaitingState())
}

// endregion

// region 5. Drawer Round Previews

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameDrawerRoundPreviewCompactLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    GameScreenContent(sampleDrawerRoundState())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameDrawerRoundPreviewCompactDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    GameScreenContent(sampleDrawerRoundState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameDrawerRoundPreviewExpandedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    GameScreenContent(sampleDrawerRoundState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameDrawerRoundPreviewExpandedDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    GameScreenContent(sampleDrawerRoundState())
}

// endregion

// region 6. Guesser Round Previews

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameGuesserRoundPreviewCompactLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    GameScreenContent(sampleGuesserRoundState())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameGuesserRoundPreviewCompactDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    GameScreenContent(sampleGuesserRoundState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameGuesserRoundPreviewExpandedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    GameScreenContent(sampleGuesserRoundState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameGuesserRoundPreviewExpandedDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    GameScreenContent(sampleGuesserRoundState())
}

// endregion

// region 7. Reveal Previews

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameRevealPreviewCompactLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    GameScreenContent(sampleRevealState())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameRevealPreviewCompactDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    GameScreenContent(sampleRevealState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameRevealPreviewExpandedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    GameScreenContent(sampleRevealState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameRevealPreviewExpandedDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    GameScreenContent(sampleRevealState())
}

// endregion

// region 8. Podium Previews

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GamePodiumPreviewCompactLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    GameScreenContent(samplePodiumState())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GamePodiumPreviewCompactDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    GameScreenContent(samplePodiumState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GamePodiumPreviewExpandedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    GameScreenContent(samplePodiumState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GamePodiumPreviewExpandedDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    GameScreenContent(samplePodiumState())
}

// endregion
