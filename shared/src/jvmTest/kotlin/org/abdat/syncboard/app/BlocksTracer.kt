package org.abdat.syncboard.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block

// TODO(redesign-home-blocks): delete this tracer and its screenshot test once the real Home tiles exist.

internal val TracerEnglish = listOf(
    "Join a class", "Host", "Draw & Guess", "Quiz", "My boards", "Import a board",
    "Connect AI", "Type an address", "Scan QR",
)

internal val TracerFrench = listOf(
    "Rejoindre une classe", "Animer", "Dessine et devine", "Quiz", "Mes tableaux", "Importer un tableau",
    "Connecter l'IA", "Saisir une adresse", "Scanner le QR",
)

/** A throwaway 3-column tile grid that tests Unbounded label width at phone size (redesign risk §9). */
@Composable
internal fun BlocksTracer(labels: List<String>) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val fills = listOf(colors.accentLive, colors.primary, colors.accentGame, colors.accentQuiz, colors.surface, colors.surface, colors.accentAi, colors.surface, colors.surface)
    Column(
        Modifier.fillMaxSize().background(colors.chrome).padding(spacing.screenHorizontal),
        verticalArrangement = Arrangement.spacedBy(spacing.blockGap),
    ) {
        Text("Ready to play!", style = SyncBoardTheme.typography.display)
        Text("Everyone on the same Wi-Fi draws together.", style = SyncBoardTheme.typography.body, color = colors.onSurfaceMuted)
        labels.chunked(3).forEachIndexed { row, chunk ->
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.blockGap)) {
                chunk.forEachIndexed { col, label ->
                    val fill = fills[row * 3 + col]
                    val text = if (fill == colors.primary) colors.onPrimary else if (fill == colors.surface) colors.onSurface else colors.onAccent
                    Box(
                        Modifier.weight(1f).height(96.dp).block(SyncBoardTheme.shapes.lg, fill = fill),
                        contentAlignment = Alignment.BottomStart,
                    ) {
                        Text(
                            label,
                            Modifier.padding(spacing.sm),
                            style = SyncBoardTheme.typography.label,
                            color = text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Start,
                        )
                    }
                }
            }
        }
    }
}
