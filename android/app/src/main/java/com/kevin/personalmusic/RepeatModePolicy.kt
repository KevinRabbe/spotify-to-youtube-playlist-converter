package com.kevin.personalmusic

/** Cycles Media3 repeat modes in the order users see in the playback control. */
internal object RepeatModePolicy {
    fun next(mode: Int): Int = when (mode) {
        0 -> 2 // off -> all
        2 -> 1 // all -> one
        else -> 0 // one (or unknown) -> off
    }
}
