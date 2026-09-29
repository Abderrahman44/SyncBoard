package org.abdat.syncboard

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform