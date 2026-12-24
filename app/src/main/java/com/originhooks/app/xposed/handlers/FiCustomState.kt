package com.originhooks.app.xposed.handlers

/**
 * Shared in-memory Custom FI / SR state inside the `com.vivo.gamecube` process.
 * LSPosed RemotePreferences are read-only from hooked apps, so live edits persist
 * in GameCube's own SharedPreferences (`game_cube_assistantui`) and mirror here.
 */
object FiCustomState {
    @Volatile var enabled: Boolean = false
    @Volatile var source: Int = 60
    @Volatile var target: Int = 120
}

object SrCustomState {
    @Volatile var enabled: Boolean = false
    @Volatile var source: Int = 60
    @Volatile var target: Int = 120
}
