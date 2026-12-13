package com.kevin.personalmusic

enum class LibrarySwipeDirection { LEFT, RIGHT }

/** Classifies deliberate horizontal swipes without treating diagonal scrolling as an action. */
object LibrarySwipePolicy {
    fun direction(distanceX: Int, distanceY: Int, minimumDistance: Int): LibrarySwipeDirection? {
        if (minimumDistance <= 0 || kotlin.math.abs(distanceX) < minimumDistance) return null
        if (kotlin.math.abs(distanceX) < kotlin.math.abs(distanceY) * 1.4f) return null
        return if (distanceX > 0) LibrarySwipeDirection.RIGHT else LibrarySwipeDirection.LEFT
    }
}
