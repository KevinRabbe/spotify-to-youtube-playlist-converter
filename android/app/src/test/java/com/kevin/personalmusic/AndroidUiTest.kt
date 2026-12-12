package com.kevin.personalmusic

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class AndroidUiTest {
    @Test
    fun durationUsesCompactMinuteAndSecondFormat() {
        assertEquals("—", AndroidUi.duration(0))
        assertEquals("—", AndroidUi.duration(-5))
        assertEquals("0:07", AndroidUi.duration(7))
        assertEquals("12:34", AndroidUi.duration(754))
    }

    @Test
    fun storageSizesUseStableEnglishDecimalFormatting() {
        assertEquals("0 B", AndroidUi.bytes(0))
        assertEquals("1 KB", AndroidUi.bytes(1024))
        assertEquals("2 MB", AndroidUi.bytes(2L * 1024 * 1024))
        assertEquals("1.5 GB", AndroidUi.bytes(1536L * 1024 * 1024))
    }

    @Test
    fun homeSectionSelectionPreservesOrderAndRejectsUnknownEntries() {
        val saved = listOf("favorites", "unknown", "recently_played", "favorites")
        assertEquals(listOf("favorites", "recently_played"), HomeSectionSelection.normalize(saved))
        assertEquals(listOf("favorites", "recently_played", "manual_playlists"), HomeSectionSelection.toggle(HomeSectionSelection.normalize(saved), "manual_playlists", true))
        assertEquals(listOf("recently_played"), HomeSectionSelection.toggle(HomeSectionSelection.normalize(saved), "favorites", false))
        assertEquals(saved.take(1), HomeSectionSelection.toggle(saved.take(1), "unknown", true))
    }

    @Test
    fun homeSectionReorderingHonorsBoundaries() {
        val sections = listOf("favorites", "recently_played", "manual_playlists")
        assertEquals(listOf("recently_played", "favorites", "manual_playlists"), HomeSectionSelection.move(sections, "recently_played", -1))
        assertEquals(sections, HomeSectionSelection.move(sections, "favorites", -1))
        assertEquals(sections, HomeSectionSelection.move(sections, "missing", 1))
    }

    @Test
    fun homeRuleDraftKeepsOverridesPartialAndCanRestoreOnePreset() {
        val draft = HomeRuleDraft()
        val effective = mapOf("favorites" to "favoriteRule", "recently_played" to "recentRule")
        val defaults = mapOf("favorites" to "defaultFavorite", "recently_played" to "defaultRecent")

        assertEquals("favoriteRule", draft.rulesForEditing("favorites", effective, defaults))
        draft.edit("favorites", "editedFavorite")
        assertEquals(mapOf("favorites" to "editedFavorite"), draft.snapshot())
        assertEquals("editedFavorite", draft.rulesForEditing("favorites", effective, defaults))
        draft.restorePreset("favorites")
        assertEquals(mapOf("favorites" to null), draft.snapshot())
        assertEquals("defaultFavorite", draft.rulesForEditing("favorites", effective, defaults))
        assertEquals("recentRule", draft.rulesForEditing("recently_played", effective, defaults))
        assertEquals(true, draft.isRestore("favorites"))
        draft.clear()
        assertEquals(true, draft.isEmpty())
    }

    @Test
    fun homeRuleDraftRejectsSectionsWithoutRules() {
        val draft = HomeRuleDraft()
        runCatching { draft.edit("manual_playlists", "{}") }.onSuccess { error("Manual playlists do not have rules.") }
        runCatching { draft.restorePreset("smart_playlists") }.onSuccess { error("Pinned smart playlists do not have a Home rule preset.") }
        assertEquals(true, draft.isEmpty())
    }

    @Test
    fun equalizerSettingsRoundTripClampsLevelsAndPresetsHaveFiveBands() {
        val settings = EqualizerSettings(true, listOf(-2000, -300, 0, 400, 1800))
        val restored = EqualizerPolicy.decodeSettings(EqualizerPolicy.encodeSettings(settings))
        assertEquals(true, restored.enabled)
        assertEquals(listOf(-1200, -300, 0, 400, 1200), restored.levelsMillibels)
        assertEquals(listOf(0, 0, 0, 0, 0), EqualizerPolicy.decodeSettings("damaged").levelsMillibels)
        assertEquals(5, EqualizerPolicy.presets.getValue("Vocal").size)
    }

    @Test
    fun equalizerChangesOnlyConfiguredToneInDecodedPcm() {
        fun rms(frequencyHz: Int, settings: EqualizerSettings): Double {
            val processor = EqualizerAudioProcessor(settings)
            processor.configure(AudioProcessor.AudioFormat(48_000, 1, C.ENCODING_PCM_16BIT))
            val input = ByteBuffer.allocateDirect(48_000 * 2 * 2).order(ByteOrder.nativeOrder())
            repeat(48_000 * 2) { index ->
                val value = (0.1 * Short.MAX_VALUE * sin(2 * PI * frequencyHz * index / 48_000)).toInt()
                input.putShort(value.toShort())
            }
            input.flip()
            processor.queueInput(input)
            val output = processor.getOutput().order(ByteOrder.nativeOrder())
            output.position(48_000) // Ignore the filter startup transient.
            var sumSquares = 0.0
            var count = 0
            while (output.remaining() >= Short.SIZE_BYTES) {
                val sample = output.getShort().toDouble() / Short.MAX_VALUE
                sumSquares += sample * sample
                count++
            }
            processor.reset()
            return sqrt(sumSquares / count)
        }

        val flat = EqualizerSettings(false, EqualizerPolicy.presets.getValue("Flat"))
        val bassBoost = EqualizerSettings(true, listOf(1_200, 0, 0, 0, 0))
        val lowBandGain = rms(60, bassBoost) / rms(60, flat)
        val midBandGain = rms(1_000, bassBoost) / rms(1_000, flat)
        assertTrue("Bass band should measurably boost its configured tone (gain=$lowBandGain)", lowBandGain > 2.5)
        assertTrue("Bass band should leave the mid band near its flat level (gain=$midBandGain)", midBandGain in 0.8..1.2)
    }

    @Test
    fun equalizerProcessesInterleavedFloatPcmWithoutLosingChannelAlignment() {
        val processor = EqualizerAudioProcessor(EqualizerSettings(true, listOf(1_200, 0, 0, 0, 0)))
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        val frames = 48_000
        val input = ByteBuffer.allocateDirect(frames * 2 * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
        repeat(frames) { frame ->
            val sample = (0.1 * sin(2 * PI * 60 * frame / 48_000)).toFloat()
            input.putFloat(sample)
            input.putFloat(-sample)
        }
        input.flip()
        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        output.position(24_000 * 2 * Float.SIZE_BYTES)
        var leftSquares = 0.0
        var rightSquares = 0.0
        repeat(24_000) {
            val left = output.getFloat().toDouble()
            val right = output.getFloat().toDouble()
            leftSquares += left * left
            rightSquares += right * right
        }
        processor.reset()
        val leftRms = sqrt(leftSquares / 24_000)
        val rightRms = sqrt(rightSquares / 24_000)
        assertTrue("Float PCM bass tone should be boosted", leftRms > 0.2)
        assertTrue("Stereo channels should retain equal, opposite signal energy", kotlin.math.abs(leftRms - rightRms) < 0.0001)
    }

    @Test
    fun playbackVolumeIsClampedAndMapsToVisiblePercent() {
        assertEquals(1f, PlaybackVolumePolicy.sanitize(Float.NaN))
        assertEquals(1f, PlaybackVolumePolicy.sanitize(Float.POSITIVE_INFINITY))
        assertEquals(0f, PlaybackVolumePolicy.sanitize(-0.2f))
        assertEquals(1f, PlaybackVolumePolicy.sanitize(1.5f))
        assertEquals(35, PlaybackVolumePolicy.progress(0.35f))
        assertEquals(0.35f, PlaybackVolumePolicy.volume(35))
        assertEquals(0f, PlaybackVolumePolicy.volume(-1))
        assertEquals(1f, PlaybackVolumePolicy.volume(101))
        assertEquals("35%", PlaybackVolumePolicy.label(0.35f))
    }

    @Test
    fun crossfadeUsesBoundedEqualPowerEnvelopeAndReadableDurations() {
        assertEquals(0, CrossfadePolicy.sanitize(-500))
        assertEquals(0, CrossfadePolicy.sanitize(750))
        assertEquals(3_000, CrossfadePolicy.sanitize(3_999))
        assertEquals(CrossfadePolicy.MAX_DURATION_MS, CrossfadePolicy.sanitize(99_000))
        assertEquals("Off", CrossfadePolicy.label(0))
        assertEquals("5 sec", CrossfadePolicy.label(5_000))

        val start = CrossfadePolicy.gains(0f)
        val middle = CrossfadePolicy.gains(0.5f)
        val end = CrossfadePolicy.gains(1f)
        assertEquals(1f, start.outgoing)
        assertEquals(0f, start.incoming)
        assertEquals(1f, middle.outgoing * middle.outgoing + middle.incoming * middle.incoming, 0.0001f)
        assertEquals(0f, end.outgoing)
        assertEquals(1f, end.incoming)
        assertEquals(0f, CrossfadePolicy.gains(-1f).incoming)
        assertEquals(1f, CrossfadePolicy.gains(2f).incoming)
    }

    @Test
    fun crossfadeHoldsDuringRebufferAndCancelsOnlyForAnExplicitPause() {
        assertEquals(CrossfadeTickAction.ADVANCE, CrossfadePolicy.tickAction(playWhenReady = true, isPlaying = true))
        assertEquals(CrossfadeTickAction.HOLD_FOR_BUFFERING, CrossfadePolicy.tickAction(playWhenReady = true, isPlaying = false))
        assertEquals(CrossfadeTickAction.CANCEL, CrossfadePolicy.tickAction(playWhenReady = false, isPlaying = false))
    }

    @Test
    fun loudnessNormalizationTargetsQuietAndLoudTracksWithinSafeGainBounds() {
        val quiet = LoudnessNormalizationPolicy()
        var quietGain = 1f
        repeat(30) { quietGain = quiet.gainForBlock(blockRms = 0.03, durationSeconds = 0.1, enabled = true) }
        assertTrue("Quiet material should be raised", quietGain > 1f)
        assertTrue("Quiet material must not exceed the configured gain ceiling", quietGain <= LoudnessNormalizationPolicy.MAX_GAIN.toFloat())

        val loud = LoudnessNormalizationPolicy()
        var loudGain = 1f
        repeat(30) { loudGain = loud.gainForBlock(blockRms = 0.25, durationSeconds = 0.1, enabled = true) }
        assertTrue("Loud material should be reduced", loudGain < 1f)
        assertTrue("Loud material must not fall below the configured gain floor", loudGain >= LoudnessNormalizationPolicy.MIN_GAIN.toFloat())
        assertEquals(1f, quiet.gainForBlock(blockRms = 0.03, durationSeconds = 0.1, enabled = false))
        loud.reset()
        assertEquals(1f, loud.gainForBlock(blockRms = 0.25, durationSeconds = 0.1, enabled = false))
    }

    @Test
    fun librarySearchFiltersAndSortsTracksAndPersonalTags() {
        val first = Track("a", "Night Drive", "North", "Signals", 210, "", "", 100, true, playCount = 4, tags = listOf("road trip"))
        val second = Track("b", "Quiet Rain", "South", "Weather", 180, "", "", 90, false, playCount = 1, tags = listOf("calm", "Road Trip"))
        val all = listOf(first, second)
        assertEquals(listOf(first), LibraryBrowserModel.visible(all, "NIGHT", false, false, false, emptySet()))
        assertEquals(listOf(second), LibraryBrowserModel.visible(all, "calm", false, false, false, emptySet()))
        assertEquals(listOf(first), LibraryBrowserModel.visible(all, "", true, false, false, emptySet()))
        assertEquals(listOf(second), LibraryBrowserModel.visible(all, "", false, true, false, setOf("b")))
        assertEquals(listOf(first, second), LibraryBrowserModel.visible(all, "", false, false, false, emptySet(), sortField = "Title", ascending = true))
        assertEquals(listOf("North", "South"), LibraryBrowserModel.artists(all).map { it.name })
        assertEquals(listOf("calm", "road trip"), LibraryBrowserModel.tags(all).map { it.name })
        assertEquals(2, LibraryBrowserModel.tags(all).last().tracks.size)
    }

    @Test
    fun collectionScopeFiltersOnlyTracksPresentInTheSelectedAuthorizedCollection() {
        val first = Track("a", "Night Drive", "North", "Signals", 210, "", "", 100, true)
        val second = Track("b", "Quiet Rain", "South", "Weather", 180, "", "", 90, false)
        val third = Track("c", "Morning Light", "East", "Daybreak", 190, "", "", 80, false)
        assertEquals(listOf(third, first), LibraryBrowserModel.visible(listOf(first, second, third), "", false, false, false, emptySet(), collectionTrackIds = setOf("a", "c")))
        assertEquals(emptyList<Track>(), LibraryBrowserModel.visible(listOf(first, second), "", false, false, false, emptySet(), collectionTrackIds = emptySet()))
        assertEquals(listOf(first), LibraryBrowserModel.visible(listOf(first, second), "", true, false, false, emptySet(), collectionTrackIds = setOf("a", "b")))
        val collections = listOf(MusicCollection("one", "One", setOf("a")))
        assertEquals(null, LibraryBrowserModel.collectionScopeIds(null, collections))
        assertEquals(setOf("a"), LibraryBrowserModel.collectionScopeIds("one", collections))
        assertEquals(emptySet<String>(), LibraryBrowserModel.collectionScopeIds("removed", collections))
    }

    @Test
    fun advancedRuleResultsComposeWithLibraryScopeAndQuickFilters() {
        val favorite = Track("a", "Night Drive", "North", "Signals", 210, "", "", 100, true)
        val other = Track("b", "Quiet Rain", "South", "Weather", 180, "", "", 90, false)
        val rows = listOf(favorite, other)
        assertEquals(
            listOf(favorite),
            LibraryBrowserModel.visible(rows, "", favoritesOnly = true, downloadedOnly = false, offlineMode = false, downloadedIds = emptySet(), collectionTrackIds = setOf("a", "b"), ruleTrackIds = setOf("a")),
        )
        assertEquals(
            emptyList<Track>(),
            LibraryBrowserModel.visible(rows, "", favoritesOnly = false, downloadedOnly = false, offlineMode = false, downloadedIds = emptySet(), collectionTrackIds = setOf("a"), ruleTrackIds = setOf("b")),
        )
    }

    @Test
    fun smartRuleValuePolicyHandlesNumbersBooleansAndRelativeDates() {
        assertEquals(4L, RuleEditorPolicy.parseValue("play_count", "gte", "4"))
        assertEquals(true, RuleEditorPolicy.parseValue("favorite", "eq", "TRUE"))
        assertEquals(90, RuleEditorPolicy.parseValue("last_played_at", "older_than_days", "90"))
        assertEquals("Jazz", RuleEditorPolicy.parseValue("artist", "contains", " Jazz "))
        assertEquals(true, RuleEditorPolicy.valueIsList("custom_tags", "eq"))
        assertEquals(listOf("eq", "neq"), RuleEditorPolicy.operators("favorite"))
    }

    @Test
    fun smartRuleValuePolicyRejectsInvalidComparisonsAndLists() {
        assertEquals(false, runCatching { RuleEditorPolicy.parseValue("favorite", "gt", "1") }.isSuccess)
        assertEquals(false, runCatching { RuleEditorPolicy.parseValue("play_count", "gte", "many") }.isSuccess)
        assertEquals(false, runCatching { RuleEditorPolicy.parseValue("added_at", "older_than_days", "0") }.isSuccess)
    }

    @Test
    fun statisticsPeriodAndMetricLabelsUseDistinctAvailableWindows() {
        assertEquals(listOf("30d", "12m", "all"), StatisticsPresentationModel.periods)
        assertEquals("12 months", StatisticsPresentationModel.periodLabel("12m"))
        assertEquals("Meaningful plays", StatisticsPresentationModel.metricLabel("meaningful_plays"))
        assertEquals("5 sec", StatisticsPresentationModel.metricValue(5_000, "listened_ms"))
        assertEquals("1 h 30 min", StatisticsPresentationModel.metricValue(90 * 60_000L, "listened_ms"))
        assertEquals("7", StatisticsPresentationModel.metricValue(7, "plays"))
        assertEquals(0, StatisticsPresentationModel.barHeightPermille(0, 100))
        assertEquals(250, StatisticsPresentationModel.barHeightPermille(25, 100))
        assertEquals(1000, StatisticsPresentationModel.barHeightPermille(150, 100))
        val days = StatisticsPresentationModel.bucketSequence("30d", "2026-01-01", "2026-01-30")
        assertEquals(30, days.size)
        assertEquals("2026-01-01", days.first())
        assertEquals("2026-01-30", days.last())
        val months = StatisticsPresentationModel.bucketSequence("12m", "2025-12-01", "2026-11-30")
        assertEquals(12, months.size)
        assertEquals("2025-12", months.first())
        assertEquals("2026-11", months.last())
    }

    @Test
    fun globalSearchCoversTrackMetadataTagsPlaylistsAndGroups() {
        val north = Track("a", "Night Drive", "North", "Signals", 210, "", "", 100, true, tags = listOf("road trip"))
        val south = Track("b", "Quiet Rain", "South", "Signals", 180, "", "", 90, false)
        assertEquals(listOf(north), GlobalSearchModel.tracks(listOf(north, south), "ROAD TRIP"))
        assertEquals(listOf(north, south), GlobalSearchModel.tracks(listOf(north, south), "signals"))
        assertEquals(listOf("Evening", "Evening Drive"), GlobalSearchModel.playlists(listOf(
            MusicPlaylist("2", "Evening Drive", emptyList(), "manual"),
            MusicPlaylist("1", "Evening", emptyList(), "imported"),
        ), "evening").map { it.name })
        assertEquals(listOf("North"), GlobalSearchModel.groups(LibraryBrowserModel.artists(listOf(north, south)), "north").map { it.name })
        assertEquals(emptyList<Track>(), GlobalSearchModel.tracks(listOf(north), " "))
    }

    @Test
    fun queueInsertPolicyAddsNextAfterCurrentAndAppendAtTail() {
        assertEquals(0, PlaybackQueuePolicy.insertionIndex(0, -1, true))
        assertEquals(3, PlaybackQueuePolicy.insertionIndex(5, 2, true))
        assertEquals(5, PlaybackQueuePolicy.insertionIndex(5, 4, true))
        assertEquals(5, PlaybackQueuePolicy.insertionIndex(5, 2, false))
        assertEquals(0, PlaybackQueuePolicy.insertionIndex(-2, -1, false))
    }

    @Test
    fun queueReorderingCannotMoveCurrentTrackOrCrossItsPosition() {
        assertEquals(true, PlaybackQueuePolicy.canMoveUpcoming(3, 2, 1, 5))
        assertEquals(false, PlaybackQueuePolicy.canMoveUpcoming(1, 2, 1, 5))
        assertEquals(false, PlaybackQueuePolicy.canMoveUpcoming(2, 1, 1, 5))
        assertEquals(false, PlaybackQueuePolicy.canMoveUpcoming(4, 5, 1, 5))
    }

    @Test
    fun selectionSurvivesFiltersAndSelectVisibleAddsWithoutDuplicates() {
        val selected = TrackSelectionPolicy.toggle(emptySet(), "a")
        val afterFilter = TrackSelectionPolicy.selectVisible(selected, listOf("a", "b"))
        assertEquals(setOf("a", "b"), afterFilter)
        assertEquals(1, TrackSelectionPolicy.visibleCount(afterFilter, listOf("b", "c")))
        assertEquals(setOf("b"), TrackSelectionPolicy.toggle(afterFilter, "a"))
        assertEquals(emptySet<String>(), TrackSelectionPolicy.clear())
    }

    @Test
    fun manualPlaylistMovePreservesEveryEntryAndRejectsBoundaryMoves() {
        val ids = listOf("a", "b", "a")
        assertEquals(listOf("b", "a", "a"), PlaylistOrderPolicy.move(ids, 0, 1))
        assertEquals(null, PlaylistOrderPolicy.move(ids, 2, 1))
    }

    @Test
    fun repeatModeCyclesOffAllOneAndBackOff() {
        assertEquals(2, RepeatModePolicy.next(0))
        assertEquals(1, RepeatModePolicy.next(2))
        assertEquals(0, RepeatModePolicy.next(1))
        assertEquals(0, RepeatModePolicy.next(-1))
    }
}
