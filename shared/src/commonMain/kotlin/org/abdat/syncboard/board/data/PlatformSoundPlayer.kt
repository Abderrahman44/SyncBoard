package org.abdat.syncboard.board.data

import org.abdat.syncboard.board.application.SoundPlayer

/** The platform's own audio player (design D9): javax.sound, MediaPlayer or AVAudioPlayer. */
expect class PlatformSoundPlayer() : SoundPlayer
