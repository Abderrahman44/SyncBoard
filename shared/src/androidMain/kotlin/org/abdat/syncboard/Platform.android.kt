package org.abdat.syncboard

import android.os.Build

class AndroidPlatform : Platform {
    override val name: String = "Android ${Build.VERSION.SDK_INT}"
    override val deviceName: String = Build.MODEL
}

actual fun getPlatform(): Platform = AndroidPlatform()
