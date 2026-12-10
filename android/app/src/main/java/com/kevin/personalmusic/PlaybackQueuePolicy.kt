package com.kevin.personalmusic

/** Calculates the insertion point for an explicit next/append action. */
internal object PlaybackQueuePolicy {
    fun insertionIndex(itemCount: Int, currentIndex: Int, playNext: Boolean): Int {
        val count = itemCount.coerceAtLeast(0)
        if (!playNext) return count
        return (currentIndex + 1).coerceIn(0, count)
    }

    fun canMoveUpcoming(fromIndex: Int, toIndex: Int, currentIndex: Int, itemCount: Int): Boolean =
        fromIndex > currentIndex && toIndex > currentIndex &&
            fromIndex in 0 until itemCount && toIndex in 0 until itemCount
}
