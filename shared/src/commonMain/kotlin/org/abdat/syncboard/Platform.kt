package org.abdat.syncboard

interface Platform {
    val name: String

    /** Human name shown to peers and on the "This device" card. */
    val deviceName: String
}

expect fun getPlatform(): Platform
