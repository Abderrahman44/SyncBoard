package org.abdat.syncboard

class JVMPlatform : Platform {
    override val name: String = "Java ${System.getProperty("java.version")}"
    override val deviceName: String = "${System.getProperty("user.name")}'s computer"
}

actual fun getPlatform(): Platform = JVMPlatform()
