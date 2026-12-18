package com.metrolist.shared.viewmodels

import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.entities.toSongItem
import com.metrolist.shared.db.withHistoricalMetadata
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.podcasts
import com.metrolist.shared.generated.resources.recently_played
import com.metrolist.shared.model.HomePageData
import com.metrolist.shared.model.EpisodeItem
import com.metrolist.shared.model.HomeSection
import com.metrolist.shared.model.PodcastItem
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.isPodcastBrowseId
import com.metrolist.shared.settings.BlockedContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.getString

/**
 * The Home podcasts chip is built locally instead of from YouTube's recommended series, so it can only
 * show approved podcast channels: a recently played row (when there is history) above the channels row.
 */
internal object ApprovedPodcastsHome {
    private const val MAX_RECENT = 20

    /** A filtered feed holding podcast shelves is the podcasts chip, whatever browse id YouTube gave the chip itself. */
    fun isPodcastFeed(page: HomePageData): Boolean =
        page.sections.any { section ->
            section.browseId.isPodcastBrowseId() || section.items.any { it is PodcastItem || it is EpisodeItem }
        }

    /** Replaces a podcasts feed from YouTube with the approved-only page, keeping the chips YouTube sent. */
    suspend fun approvedOnly(
        page: HomePageData,
        database: MusicDatabase,
    ): HomePageData = if (isPodcastFeed(page)) load(database).copy(chips = page.chips) else page

    suspend fun load(database: MusicDatabase): HomePageData {
        val sections = mutableListOf<HomeSection>()
        val recent = recentlyPlayed(database)
        if (recent.isNotEmpty()) {
            sections += HomeSection(title = getString(Res.string.recently_played), items = recent)
        }
        val channels =
            BlockedContent.approvedPodcasts().map {
                PodcastItem(id = it.id, title = it.name, thumbnail = it.thumbnail, channelId = it.id)
            }
        if (channels.isNotEmpty()) {
            sections += HomeSection(title = getString(Res.string.podcasts), items = channels)
        }
        return HomePageData(sections = sections)
    }

    // History is newest first; keep the latest play of each song from an approved podcast channel.
    private suspend fun recentlyPlayed(database: MusicDatabase): List<SongItem> =
        try {
            database
                .dao()
                .events()
                .first()
                .asSequence()
                .map { it.withHistoricalMetadata().song.toSongItem() }
                .filter(BlockedContent::isApprovedPodcastSong)
                .distinctBy { it.id }
                .take(MAX_RECENT)
                .toList()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
}
