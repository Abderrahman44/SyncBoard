package org.abdat.syncboard.board.application

import org.abdat.syncboard.kernel.AssetId

/**
 * Source of image assets referenced by game decks, for asset garbage collection (design D11).
 */
fun interface DeckAssets {
    suspend fun referenced(): Set<AssetId>
}
