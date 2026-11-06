package org.abdat.syncboard.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import org.abdat.syncboard.board.ui.KeepScreenOn
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.game.presentation.GameAction
import org.abdat.syncboard.game.presentation.GameUiState
import org.abdat.syncboard.game.presentation.GameViewModel
import org.abdat.syncboard.session.domain.GamePhase

@Composable
fun GameScreen(viewModel: GameViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    KeepScreenOn(enabled = state.isHost)

    NavigationBackHandler(
        rememberNavigationEventState(NavigationEventInfo.None),
        onBackCompleted = { viewModel.onAction(GameAction.Back) },
    )

    GameScreenContent(
        state = state,
        onAction = viewModel::onAction,
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
fun GameScreenContent(
    state: GameUiState,
    onAction: (GameAction) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing

    // Full-screen states for students when ended or removed
    if (state.isEnded || state.isRemoved) {
        FullScreenNotice(
            title = if (state.isRemoved) "Removed from game" else "Game ended",
            body = if (state.isRemoved) "The host removed you from the game." else "The game has ended.",
            buttonText = "Back to Home",
            onClick = { onAction(GameAction.BackToHome) },
        )
        return
    }

    Box(modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Reconnecting banner
            if (state.isReconnecting) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(colors.warning)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                        .padding(vertical = spacing.xs),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Reconnecting to game…",
                        style = SyncBoardTheme.typography.caption,
                        color = colors.onPrimary,
                    )
                }
            }

            val contentModifier = Modifier.weight(1f).fillMaxWidth()
            when (state.phase) {
                GamePhase.Lobby -> LobbyContent(
                    state = state,
                    onAction = onAction,
                    modifier = contentModifier,
                )
                GamePhase.Choosing -> ChoosingContent(
                    state = state,
                    onAction = onAction,
                    modifier = contentModifier,
                )
                GamePhase.Podium -> PodiumContent(
                    state = state,
                    onAction = onAction,
                    modifier = contentModifier,
                )
                GamePhase.Round, GamePhase.Reveal -> RoundContent(
                    state = state,
                    onAction = onAction,
                    modifier = contentModifier,
                )
            }
        }

        // Dialogs
        if (state.isLeaveConfirmationOpen) {
            LeaveGameDialog(onAction)
        }
        if (state.isEndGameConfirmationOpen) {
            EndGameDialog(onAction)
        }
        state.removeConfirmation?.let { player ->
            RemovePlayerDialog(player, onAction)
        }
    }
}
