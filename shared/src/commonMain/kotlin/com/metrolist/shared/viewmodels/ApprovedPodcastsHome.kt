package com.metrolist.shared.viewmodels

import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.entities.toSongItem
import com.metrolist.shared.db.withHistoricalMetadata
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.podcasts
import com.metrolist.shared.generated.resources.recently_played
import com.metrolist.shared.model.Chip
import com.metrolist.shared.model.HomePageData
import com.metrolist.shared.model.HomeSection
import com.metrolist.shared.model.PodcastItem
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.isPodcastChip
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

    // Browse id of our own chip. It starts with the podcast prefix, so the "hide podcasts" setting hides it too.
    private const val CHIP_BROWSE_ID = "FEmusic_podcasts_approved"

    @Volatile private var chipTitle: String? = null

    suspend fun loadChipTitle() {
        if (chipTitle == null) chipTitle = getString(Res.string.podcasts)
    }

    /** Drops every podcasts chip YouTube sent and adds our own chip, which is never loaded from YouTube. */
    fun withOwnChip(chips: List<Chip>): List<Chip> {
        val title = chipTitle ?: return chips
        val others = chips.filterNot { it.isPodcastChip || it.title.trim().equals(title, ignoreCase = true) }
        return others + Chip(title = title, params = null, browseId = CHIP_BROWSE_ID)
    }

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
