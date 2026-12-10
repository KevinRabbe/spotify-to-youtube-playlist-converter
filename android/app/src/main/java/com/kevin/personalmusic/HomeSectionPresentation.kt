package com.kevin.personalmusic

/** Keeps track-list sections visually distinct from compact rediscovery collections. */
internal object HomeSectionPresentation {
    val trackListSections = setOf("recently_played", "favorites", "recently_added", "frequently_played")
    val featuredSections = setOf("forgotten_favorites")

    fun usesTrackList(sectionId: String): Boolean = sectionId in trackListSections
    fun isFeatured(sectionId: String): Boolean = sectionId in featuredSections
}
