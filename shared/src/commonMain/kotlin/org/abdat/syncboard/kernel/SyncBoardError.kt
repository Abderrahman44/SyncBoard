package org.abdat.syncboard.kernel

/**
 * Base of every domain failure. Each bounded context seals its own subtype; the wording is
 * decided by the presentation layer, so failures carry data only.
 */
abstract class SyncBoardError : Exception()
