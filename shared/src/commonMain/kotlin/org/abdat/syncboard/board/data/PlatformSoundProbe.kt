package org.abdat.syncboard.board.data

import org.abdat.syncboard.board.application.SoundProbe
import org.abdat.syncboard.board.domain.MediaType

/**
 * Reads a clip's length with the platform's own audio code (add-sound-seeking design D2).
 * The member is restated so the commonMain-only metadata compile sees it implemented.
 */
expect class PlatformSoundProbe() : SoundProbe {
    override suspend fun durationMillis(bytes: ByteArray, type: MediaType): Long?
}
