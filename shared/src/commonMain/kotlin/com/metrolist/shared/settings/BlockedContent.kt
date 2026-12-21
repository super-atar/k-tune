package com.metrolist.shared.settings

import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.AlbumPage
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.ArtistPageResult
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.EpisodeItem
import com.metrolist.shared.model.HomeSection
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.PodcastItem
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.model.isNonMusicalVideo
import com.metrolist.shared.model.isPodcast
import com.metrolist.shared.model.isPodcastBrowseId
import com.metrolist.shared.model.isVideoSong
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Which approved artists are shown: Haredi artists only, or Haredi and Dati artists. The choice is made once. Until it is made, only Haredi artists count. */
object ApprovedAudience {
    const val HAREDI = "HAREDI"
    const val BOTH = "BOTH"
}

object BlockedContent {
    private val json = Json { ignoreUnknownKeys = true }
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    internal fun notifyChanged() {
        _version.value++
    }

    private fun csvSet(value: String): Set<String> =
        value
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

    private data class BlockSources(
        val songs: String,
        val artists: String,
        val songIds: String,
        val dislikedIds: String,
        val artistIds: String,
        val approvedArtists: String,
        val remoteSongIds: String,
        val remoteDatiArtistsJson: String,
        val remoteApprovedPodcastsJson: String,
        val audience: String,
    )

    private class BlockLists(
        val sources: BlockSources,
    ) {
        val storedSongs =
            try {
                json.decodeFromString<List<BlockedSong>>(sources.songs)
            } catch (_: Exception) {
                emptyList()
            }
        val storedArtists =
            try {
                json.decodeFromString<List<BlockedArtist>>(sources.artists)
            } catch (_: Exception) {
                emptyList()
            }
        val localSongIds = csvSet(sources.songIds) + csvSet(sources.dislikedIds) + storedSongs.map { it.id }
        val songIds = localSongIds + csvSet(sources.remoteSongIds)
        val artistIds = csvSet(sources.artistIds) + storedArtists.map { it.id }
        val songs = storedSongs + (localSongIds - storedSongs.mapTo(mutableSetOf()) { it.id }).map { BlockedSong(it, it) }
        val artists = storedArtists + (artistIds - storedArtists.mapTo(mutableSetOf()) { it.id }).map { BlockedArtist(it, it) }
        val artistNames = artists.map { it.name.normalizedArtistName() }.filter(String::isNotBlank).toSet()
        // The main file lists Haredi artists. Dati artists come from a second file and count only for the "both" choice.
        private fun decodeArtists(value: String): List<ApprovedArtist> =
            try {
                json.decodeFromString<List<ApprovedArtist>>(value)
            } catch (_: Exception) {
                emptyList()
            }
        val approvedArtists =
            (
                decodeArtists(sources.approvedArtists) +
                    if (sources.audience == ApprovedAudience.BOTH) decodeArtists(sources.remoteDatiArtistsJson) else emptyList()
            ).distinctBy { it.id }
        val approvedArtistIds = approvedArtists.map { it.id }.toSet()

        // Approved podcast channels count for every audience and never appear in the approved artists list.
        val approvedPodcasts = decodeArtists(sources.remoteApprovedPodcastsJson).distinctBy { it.id }
        val approvedPodcastIds = approvedPodcasts.map { it.id }.toSet()
    }

    private val cacheLock = SynchronizedObject()
    private var cachedLists: BlockLists? = null

    private fun lists(): BlockLists {
        val settings = Settings.shared
        val sources =
            BlockSources(
                settings.blockedSongsJson,
                settings.blockedArtistsJson,
                settings.blockedSongIds,
                settings.dislikedSongIds,
                settings.blockedArtistIds,
                settings.approvedArtistsJson,
                settings.remoteBlockedSongIds,
                settings.remoteDatiArtistsJson,
                settings.remoteApprovedPodcastsJson,
                settings.approvedAudience,
            )
        return synchronized(cacheLock) {
            cachedLists?.takeIf { it.sources == sources } ?: BlockLists(sources).also { cachedLists = it }
        }
    }

    private fun storedSongs(): List<BlockedSong> = lists().storedSongs

    fun songs(): List<BlockedSong> = lists().songs

    fun artists(): List<BlockedArtist> = lists().artists

    fun songIds(): Set<String> = lists().songIds

    fun artistIds(): Set<String> = lists().artistIds

    /** Content is always limited to approved artists; tests turn this off to parse fixtures that carry no artists. */
    internal var approvedOnlyEnforced: Boolean = true

    fun approvedArtists(): List<ApprovedArtist> = lists().approvedArtists

    /** Podcast channels from the remote podcasts file. */
    fun approvedPodcasts(): List<ApprovedArtist> = lists().approvedPodcasts.also { podcasts -> podcasts.forEach { PodcastImages.mark(it.thumbnail) } }

    /** Songs from an approved podcast channel are played as audio only. */
    fun isApprovedPodcastSong(song: SongItem): Boolean {
        val podcastIds = lists().approvedPodcastIds
        return song.artists.any { artist -> artist.id?.let { it in podcastIds } == true }
    }

    fun approveArtist(artist: ArtistTiny) {
        val id = artist.id ?: return
        approveArtist(id = id, name = artist.name, thumbnail = artist.thumbnail)
    }

    fun approveArtist(
        id: String,
        name: String,
        thumbnail: String? = null,
    ) {
        if (id.isBlank() || ApprovedArtistsRemote.isConfigured) return
        val approved = ApprovedArtist(id = id, name = name.ifBlank { id }, thumbnail = thumbnail)
        saveApprovedArtists(listOf(approved) + approvedArtists().filterNot { it.id == id })
    }

    fun unapproveArtist(artistId: String) {
        if (artistId.isBlank() || ApprovedArtistsRemote.isConfigured) return
        saveApprovedArtists(approvedArtists().filterNot { it.id == artistId })
    }

    private fun saveApprovedArtists(artists: List<ApprovedArtist>) {
        Settings.shared.approvedArtistsJson = json.encodeToString(artists.distinctBy { it.id })
        _version.value += 1
    }

    fun isSongBlocked(songId: String?): Boolean = !songId.isNullOrBlank() && songId in songIds()

    /** Like [isBlocked], and also drops songs YouTube Music labels as AI-generated. Use it for Home, radio and suggestions. */
    fun isHiddenFromFeeds(song: SongItem): Boolean = feedSnapshot().isBlocked(song)

    fun isArtistBlocked(artistId: String?): Boolean = !artistId.isNullOrBlank() && artistId in artistIds()

    fun isBlocked(song: SongItem): Boolean = snapshot().isBlocked(song)

    fun isBlocked(item: YTItem): Boolean = isBlocked(item, snapshot())

    fun isBlocked(
        item: YTItem,
        snapshot: SongBlockSnapshot,
    ): Boolean {
        markPodcastImage(item, snapshot)
        return isBlockedItem(item, snapshot)
    }

    // Pictures of approved podcast channels and their episodes are marked so the image loader skips them.
    private fun markPodcastImage(
        item: YTItem,
        snapshot: SongBlockSnapshot,
    ) {
        val ids = snapshot.approvedPodcastIds
        val channelId =
            when (item) {
                is PodcastItem -> item.channelId
                is EpisodeItem -> item.author?.id
                is ArtistItem -> item.id
                else -> null
            }
        if (channelId != null && channelId in ids) PodcastImages.mark(item.thumbnail)
    }

    private fun isBlockedItem(
        item: YTItem,
        snapshot: SongBlockSnapshot,
    ): Boolean =
        when (item) {
            is SongItem -> {
                snapshot.isBlocked(item)
            }

            is ArtistItem -> {
                snapshot.isArtistBlocked(ArtistTiny(item.id, item.title)) || AiSlopBlocklist.matches(item)
            }

            is AlbumItem -> {
                item.artists.any(snapshot::isArtistBlocked) ||
                    snapshot.isOutsideApprovedArtists(item.artists) ||
                    (!Settings.shared.explicitOnly && Settings.shared.hideExplicit && item.isExplicit) ||
                    (Settings.shared.explicitOnly && !item.isExplicit) ||
                    AiSlopBlocklist.matches(item)
            }

            else -> {
                (Settings.shared.hidePodcasts && item.isPodcast) || AiSlopBlocklist.matches(item)
            }
        }

    fun filterSongs(
        songs: List<SongItem>,
        snapshot: SongBlockSnapshot = snapshot(),
    ): List<SongItem> = songs.filterNot(snapshot::isBlocked)

    // Home and browse pages. With approved-only mode on, only songs, albums and approved artists remain,
    // since playlists, mixes and podcasts cannot be checked for unapproved artists.
    fun filterHomeItems(
        items: List<YTItem>,
        snapshot: SongBlockSnapshot = snapshot(),
    ): List<YTItem> {
        val visible = filterItems(items, snapshot)
        return if (snapshot.isApprovedOnly) visible.filterNot(snapshot::isHiddenFromHome) else visible
    }

    // Search results. With approved-only mode on, artists that are not approved and playlists the user
    // did not create in the app are hidden as well.
    // Approving artists happens in settings and searches the repository directly.
    fun filterSearchItems(
        items: List<YTItem>,
        snapshot: SongBlockSnapshot = snapshot(),
    ): List<YTItem> {
        val visible = filterItems(items, snapshot)
        return if (snapshot.isApprovedOnly) visible.filterNot { snapshot.isHiddenFromSearch(it) } else visible
    }

    fun filterPlayableSongs(
        songs: List<SongItem>,
        snapshot: SongBlockSnapshot = snapshot(),
    ): List<SongItem> = songs.filterNot { it.isUnavailable || snapshot.isBlocked(it) }

    fun filterItems(
        items: List<YTItem>,
        snapshot: SongBlockSnapshot = snapshot(),
    ): List<YTItem> = items.filterNot { isBlocked(it, snapshot) }.let { if (it.size == items.size) items else it }

    suspend fun refreshAiSlopBlocklist(force: Boolean = false) {
        AiSlopBlocklist.refresh(force)
    }

    fun filterItemSections(
        sections: Map<String, List<YTItem>>,
        snapshot: SongBlockSnapshot = snapshot(),
    ): Map<String, List<YTItem>> =
        sections
            .mapNotNull { (title, items) ->
                if (title == "header") {
                    title to items
                } else {
                    val filteredItems = filterItems(items, snapshot)
                    if (filteredItems.isEmpty()) null else title to filteredItems
                }
            }.toMap()

    // Home and browse sections are feeds.
    fun filterSections(
        sections: List<HomeSection>,
        snapshot: SongBlockSnapshot = feedSnapshot(),
    ): List<HomeSection> =
        sections
            .mapNotNull { section ->
                if (Settings.shared.hidePodcasts && section.browseId.isPodcastBrowseId()) return@mapNotNull null
                if (snapshot.isHeadedByUnapprovedArtist(section.headerBrowseId)) return@mapNotNull null
                val items = filterHomeItems(section.items, snapshot)
                if (items.isEmpty() && section.continuation == null) null else section.copy(items = items)
            }

    // Tracks of an approved artist's album can carry a different or unlinked artist credit, so in approved-only mode
    // they take the album's artists instead of being hidden.
    fun filterAlbumPage(page: AlbumPage): AlbumPage {
        val snapshot = snapshot()
        val albumApproved = !snapshot.isOutsideApprovedArtists(page.album.artists)
        val songs =
            if (albumApproved) {
                page.songs.map { song ->
                    if (snapshot.isOutsideApprovedArtists(song.artists)) song.copy(artists = page.album.artists) else song
                }
            } else {
                page.songs
            }
        return page.copy(
            songs = filterSongs(songs, snapshot),
            otherVersions = filterItems(page.otherVersions).filterIsInstance<AlbumItem>(),
            artistAlbums = filterItems(page.artistAlbums).filterIsInstance<AlbumItem>(),
        )
    }

    // Suggested queries are plain text that cannot be matched to an artist, so none are shown in approved-only mode.
    fun filterSearchQueries(queries: List<String>): List<String> = if (snapshot().isApprovedOnly) emptyList() else queries

    // Albums on an artist's own browse page carry no linked artist credit (a localized type label such as the Hebrew
    // word for album is read as an artist name), so they take the artist the page belongs to.
    fun attributeToBrowseOwner(
        items: List<YTItem>,
        browseId: String?,
    ): List<YTItem> {
        val ownerId = browseId?.takeIf { it.startsWith("MPAD") }?.let { artistChannelId.find(it)?.value } ?: return items
        val owner = listOf(ArtistTiny(ownerId, ""))
        return items.map { item ->
            if (item is AlbumItem && item.artists.none { !it.id.isNullOrBlank() }) item.copy(artists = owner) else item
        }
    }

    fun filterArtistPage(page: ArtistPageResult): ArtistPageResult = page.copy(sections = filterItemSections(page.sections))

    fun contentFiltersChanged() {
        _version.value += 1
    }

    fun rememberDislikedSong(song: SongItem) {
        if (song.id.isBlank()) return
        val blockedSong =
            BlockedSong(
                id = song.id,
                title = song.title.ifBlank { song.id },
                artistNames = song.artists.map { it.name }.filter { it.isNotBlank() },
                thumbnail = song.thumbnail,
            )
        saveSongs(listOf(blockedSong) + songs().filterNot { it.id == song.id })
    }

    fun unblockSong(songId: String) {
        if (songId.isBlank()) return
        saveSongs(storedSongs().filterNot { it.id == songId })
        Settings.shared.setSongBlocked(songId, false)
    }

    fun blockArtist(artist: ArtistTiny) {
        val id = artist.id ?: return
        blockArtist(id = id, name = artist.name, thumbnail = artist.thumbnail)
    }

    fun blockArtist(
        id: String,
        name: String,
        thumbnail: String? = null,
    ) {
        if (id.isBlank()) return
        val blockedArtist =
            BlockedArtist(
                id = id,
                name = name.ifBlank { id },
                thumbnail = thumbnail,
            )
        saveArtists(listOf(blockedArtist) + artists().filterNot { it.id == id })
        ContentUndoHints.request(ContentUndoPage.BLOCKED_ARTISTS)
    }

    fun unblockArtist(artistId: String) {
        if (artistId.isBlank()) return
        saveArtists(artists().filterNot { it.id == artistId })
    }

    private fun saveSongs(songs: List<BlockedSong>) {
        val distinct = songs.distinctBy { it.id }
        Settings.shared.blockedSongsJson = json.encodeToString(distinct)
        Settings.shared.blockedSongIds = distinct.joinToString(",") { it.id }
        _version.value += 1
    }

    private fun saveArtists(artists: List<BlockedArtist>) {
        val distinct = artists.distinctBy { it.id }
        Settings.shared.blockedArtistsJson = json.encodeToString(distinct)
        Settings.shared.blockedArtistIds = distinct.joinToString(",") { it.id }
        _version.value += 1
    }

    /** Filters for the user's own collections, search, playback, albums and artists. AI-labeled songs stay visible with a badge. */
    fun snapshot(): SongBlockSnapshot = snapshot(aiSongIds = emptySet())

    /** Filters for feeds: Home, browse, radio and autoplay, search suggestions and playlist suggestions. */
    fun feedSnapshot(): SongBlockSnapshot = snapshot(aiSongIds = AiSongLabels.labeledIds)

    /** Browse pages opened from an artist are that artist's collection; other browse pages are feeds. */
    fun browseSnapshot(artistId: String?): SongBlockSnapshot = if (artistId == null) feedSnapshot() else snapshot()

    private fun snapshot(aiSongIds: Set<String>): SongBlockSnapshot {
        val lists = lists()
        return SongBlockSnapshot(
            songIds = lists.songIds,
            aiSongIds = aiSongIds,
            artistIds = lists.artistIds,
            artistNames = lists.artistNames,
            approvedOnly = approvedOnlyEnforced,
            approvedArtistIds = lists.approvedArtistIds,
            approvedPodcastIds = lists.approvedPodcastIds,
            explicitOnly = Settings.shared.explicitOnly,
            hideExplicit = Settings.shared.hideExplicit,
            hideVideoSongs = Settings.shared.hideVideoSongs,
            hideNonMusicalVideos = Settings.shared.hideNonMusicalVideos,
            hidePodcasts = Settings.shared.hidePodcasts,
            hideShortSongs = Settings.shared.hideShortSongs,
            minimumSongDurationSeconds = Settings.shared.minimumSongDurationSeconds.toLong(),
            aiSlopBlocklist = AiSlopBlocklist.snapshot(),
        )
    }
}

@ConsistentCopyVisibility
data class SongBlockSnapshot internal constructor(
    private val songIds: Set<String>,
    private val aiSongIds: Set<String>,
    private val artistIds: Set<String>,
    private val artistNames: Set<String>,
    private val approvedOnly: Boolean,
    private val approvedArtistIds: Set<String>,
    internal val approvedPodcastIds: Set<String>,
    private val explicitOnly: Boolean,
    private val hideExplicit: Boolean,
    private val hideVideoSongs: Boolean,
    private val hideNonMusicalVideos: Boolean,
    private val hidePodcasts: Boolean,
    private val hideShortSongs: Boolean,
    private val minimumSongDurationSeconds: Long,
    private val aiSlopBlocklist: AiSlopBlockSnapshot,
) {
    internal fun isArtistBlocked(artist: ArtistTiny): Boolean = artist.isBlockedBy(artistIds, artistNames)

    internal val isApprovedOnly: Boolean get() = approvedOnly

    // "Similar to <artist>" shelves carry the artist's name and photo in their header even when the items are approved.
    internal fun isHeadedByUnapprovedArtist(headerBrowseId: String?): Boolean =
        approvedOnly && headerBrowseId != null && artistChannelId.matches(headerBrowseId) &&
            headerBrowseId !in approvedArtistIds

    internal fun isHiddenFromSearch(item: YTItem): Boolean =
        when (item) {
            is ArtistItem -> isHiddenFromHome(item)
            is PlaylistItem -> approvedOnly && !item.isLocal
            is PodcastItem -> approvedOnly && !isApprovedPodcastChannel(item.channelId)
            is EpisodeItem -> approvedOnly && !isApprovedPodcastChannel(item.author?.id)
            else -> false
        }

    internal fun isHiddenFromHome(item: YTItem): Boolean =
        approvedOnly &&
            when (item) {
                is SongItem, is AlbumItem -> false
                is ArtistItem -> item.id !in approvedArtistIds && item.id !in approvedPodcastIds
                is PodcastItem -> !isApprovedPodcastChannel(item.channelId)
                is EpisodeItem -> !isApprovedPodcastChannel(item.author?.id)
                else -> true
            }

    private fun isApprovedPodcastChannel(channelId: String?): Boolean = channelId != null && channelId in approvedPodcastIds

    // With approved-only mode on, content is allowed only when at least one of its artists is approved.
    // Approval is matched by channel id only: a name can belong to a different, unapproved artist.
    internal fun isOutsideApprovedArtists(artists: List<ArtistTiny>): Boolean =
        approvedOnly && artists.none { artist -> artist.id?.takeIf(String::isNotBlank)?.let { it in approvedArtistIds || it in approvedPodcastIds } == true }

    // True when none of the given artist channel ids is approved.
    internal fun isOutsideApprovedArtistIds(artistIds: Collection<String>): Boolean = approvedOnly && artistIds.none { it in approvedArtistIds || it in approvedPodcastIds }

    fun isBlocked(song: SongItem): Boolean {
        if (song.artists.any { artist -> artist.id?.let { it in approvedPodcastIds } == true }) PodcastImages.mark(song.thumbnail)
        if (song.isUnavailable) return false
        return song.id in songIds ||
            (!song.isLocal && !song.isUploaded && !song.isPodcast && song.id in aiSongIds) ||
            song.artists.any { it.isBlockedBy(artistIds, artistNames) } ||
            isOutsideApprovedArtists(song.artists) ||
            song.canonicalArtists.orEmpty().any { it.isBlockedBy(artistIds, artistNames) } ||
            (!explicitOnly && hideExplicit && song.isExplicit) ||
            (explicitOnly && !song.isExplicit) ||
            (hideVideoSongs && song.isVideoSong) ||
            (hideNonMusicalVideos && song.isNonMusicalVideo) ||
            (hidePodcasts && song.isPodcast) ||
            (
                hideShortSongs &&
                    song.duration?.let { duration ->
                        duration > 0L && duration < minimumSongDurationSeconds
                    } == true
            ) || aiSlopBlocklist.matches(song)
    }
}

@Serializable
data class BlockedSong(
    val id: String,
    val title: String,
    val artistNames: List<String> = emptyList(),
    val thumbnail: String? = null,
)

@Serializable
data class ApprovedArtist(
    val id: String,
    val name: String,
    val thumbnail: String? = null,
)

@Serializable
data class BlockedArtist(
    val id: String,
    val name: String,
    val thumbnail: String? = null,
)

private fun ArtistTiny.isBlockedBy(
    artistIds: Set<String>,
    artistNames: Set<String>,
): Boolean {
    val id = id?.takeIf(String::isNotBlank)
    return if (id != null) id in artistIds else name.normalizedArtistName() in artistNames
}

private val artistChannelId = Regex("UC[A-Za-z0-9_-]{22}")

private fun String.normalizedArtistName(): String = trim().lowercase()
