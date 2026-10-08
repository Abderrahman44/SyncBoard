package org.abdat.syncboard.board.data

import org.abdat.syncboard.board.application.SoundProbe

/** Reads a clip's length with the platform's own audio code (add-sound-seeking design D2). */
expect class PlatformSoundProbe() : SoundProbe
