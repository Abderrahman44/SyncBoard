package org.abdat.syncboard.kernel

/**
 * Ink is stored by meaning, never as ARGB, so each client resolves it for its own theme
 * (for example, "Black" renders light on a dark board).
 */
enum class InkColor { Black, Red, Blue, Green, Purple, Amber }
