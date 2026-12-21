package com.metrolist.shared.api

import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.SearchContinuation
import com.metrolist.shared.model.SearchResultPage
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Parses regular YouTube (non-Music) search responses into playable items owned by their uploader channel. */
internal object YouTubeWebSearchParser {
    fun parse(response: JsonObject): SearchResultPage {
        val items = mutableListOf<YTItem>()
        var continuation: String? = null

        // Results and the continuation token sit at different depths in first pages and continuation pages,
        // so walk the whole tree instead of following one fixed path.
        fun walk(element: JsonElement) {
            when (element) {
                is JsonObject -> {
                    element["videoRenderer"]?.jsonObject?.let { parseVideo(it)?.let(items::add) }
                    element["continuationItemRenderer"]?.jsonObject?.let { renderer ->
                        continuation =
                            renderer["continuationEndpoint"]
                                ?.jsonObject
                                ?.get("continuationCommand")
                                ?.jsonObject
                                ?.get("token")
                                ?.jsonPrimitive
                                ?.contentOrNull
                                ?: continuation
                    }
                    element.values.forEach(::walk)
                }

                is JsonArray -> {
                    element.forEach(::walk)
                }

                else -> {}
            }
        }
        walk(response)
        return SearchResultPage(items.distinctBy { it.id }, continuation?.let { SearchContinuation(it, authenticated = false) })
    }

    /** Parses the videos tab of a regular YouTube channel; every video belongs to the channel itself. */
    fun parseChannelVideos(
        response: JsonObject,
        channelId: String,
    ): List<SongItem> {
        val channelName =
            response["metadata"]
                ?.jsonObject
                ?.get("channelMetadataRenderer")
                ?.jsonObject
                ?.get("title")
                ?.jsonPrimitive
                ?.contentOrNull
                .orEmpty()
        val artists = listOf(ArtistTiny(id = channelId, name = channelName))
        val items = mutableListOf<SongItem>()

        // The tab layout changes between a classic video renderer and the newer lockup view model, so accept both.
        fun walk(element: JsonElement) {
            when (element) {
                is JsonObject -> {
                    element["videoRenderer"]?.jsonObject?.let { parseChannelVideoRenderer(it, artists)?.let(items::add) }
                    element["lockupViewModel"]?.jsonObject?.let { parseLockup(it, artists)?.let(items::add) }
                    element.values.forEach(::walk)
                }

                is JsonArray -> {
                    element.forEach(::walk)
                }

                else -> {}
            }
        }
        walk(response)
        return items.distinctBy { it.id }
    }

    /** Token that loads the next page of a channel's videos tab or of its continuation response; null on the last page. */
    fun channelVideosContinuation(response: JsonObject): String? {
        var token: String? = null

        fun walk(element: JsonElement) {
            when (element) {
                is JsonObject -> {
                    element["continuationItemRenderer"]
                        ?.jsonObject
                        ?.get("continuationEndpoint")
                        ?.jsonObject
                        ?.get("continuationCommand")
                        ?.jsonObject
                        ?.get("token")
                        ?.jsonPrimitive
                        ?.contentOrNull
                        ?.let { token = it }
                    element.values.forEach(::walk)
                }

                is JsonArray -> {
                    element.forEach(::walk)
                }

                else -> {}
            }
        }
        walk(response)
        return token
    }

    private fun parseChannelVideoRenderer(
        renderer: JsonObject,
        artists: List<ArtistTiny>,
    ): SongItem? {
        val id = renderer["videoId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val title = renderer["title"]?.jsonObject?.runsText()?.takeIf { it.isNotBlank() } ?: return null
        val duration =
            parseDurationSeconds(
                renderer["lengthText"]
                    ?.jsonObject
                    ?.get("simpleText")
                    ?.jsonPrimitive
                    ?.contentOrNull,
            ) ?: return null
        val thumbnail =
            renderer["thumbnail"]
                ?.jsonObject
                ?.get("thumbnails")
                ?.jsonArray
                ?.lastOrNull()
                ?.jsonObject
                ?.get("url")
                ?.jsonPrimitive
                ?.contentOrNull
        return SongItem(id = id, title = title, thumbnail = thumbnail, artists = artists, album = null, duration = duration)
    }

    private fun parseLockup(
        lockup: JsonObject,
        artists: List<ArtistTiny>,
    ): SongItem? {
        if (lockup["contentType"]?.jsonPrimitive?.contentOrNull != "LOCKUP_CONTENT_TYPE_VIDEO") return null
        val id = lockup["contentId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val title =
            lockup["metadata"]
                ?.jsonObject
                ?.get("lockupMetadataViewModel")
                ?.jsonObject
                ?.get("title")
                ?.jsonObject
                ?.get("content")
                ?.jsonPrimitive
                ?.contentOrNull
                ?.takeIf { it.isNotBlank() } ?: return null
        val image =
            lockup["contentImage"]
                ?.jsonObject
                ?.get("thumbnailViewModel")
                ?.jsonObject
        val thumbnail =
            image
                ?.get("image")
                ?.jsonObject
                ?.get("sources")
                ?.jsonArray
                ?.lastOrNull()
                ?.jsonObject
                ?.get("url")
                ?.jsonPrimitive
                ?.contentOrNull
        // The length is shown as a badge on the thumbnail; live streams have none and cannot be played as tracks.
        val duration =
            image
                ?.get("overlays")
                ?.jsonArray
                ?.firstNotNullOfOrNull { overlay ->
                    overlay.jsonObject["thumbnailBottomOverlayViewModel"]
                        ?.jsonObject
                        ?.get("badges")
                        ?.jsonArray
                        ?.firstNotNullOfOrNull { badge ->
                            parseDurationSeconds(
                                badge.jsonObject["thumbnailBadgeViewModel"]
                                    ?.jsonObject
                                    ?.get("text")
                                    ?.jsonPrimitive
                                    ?.contentOrNull,
                            )
                        }
                } ?: return null
        return SongItem(id = id, title = title, thumbnail = thumbnail, artists = artists, album = null, duration = duration)
    }

    /** Parses the playlists tab of a regular YouTube channel. */
    fun parseChannelPlaylists(response: JsonObject): List<PlaylistItem> {
        val items = mutableListOf<PlaylistItem>()

        fun walk(element: JsonElement) {
            when (element) {
                is JsonObject -> {
                    element["lockupViewModel"]?.jsonObject?.let { parsePlaylistLockup(it)?.let(items::add) }
                    element["gridPlaylistRenderer"]?.jsonObject?.let { parseGridPlaylist(it)?.let(items::add) }
                    element.values.forEach(::walk)
                }

                is JsonArray -> {
                    element.forEach(::walk)
                }

                else -> {}
            }
        }
        walk(response)
        return items.distinctBy { it.id }
    }

    private fun parsePlaylistLockup(lockup: JsonObject): PlaylistItem? {
        if (lockup["contentType"]?.jsonPrimitive?.contentOrNull != "LOCKUP_CONTENT_TYPE_PLAYLIST") return null
        val id = lockup["contentId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val title =
            lockup["metadata"]
                ?.jsonObject
                ?.get("lockupMetadataViewModel")
                ?.jsonObject
                ?.get("title")
                ?.jsonObject
                ?.get("content")
                ?.jsonPrimitive
                ?.contentOrNull
                ?.takeIf { it.isNotBlank() } ?: return null
        val thumbnail =
            lockup["contentImage"]
                ?.jsonObject
                ?.get("collectionThumbnailViewModel")
                ?.jsonObject
                ?.get("primaryThumbnail")
                ?.jsonObject
                ?.get("thumbnailViewModel")
                ?.jsonObject
                ?.get("image")
                ?.jsonObject
                ?.get("sources")
                ?.jsonArray
                ?.lastOrNull()
                ?.jsonObject
                ?.get("url")
                ?.jsonPrimitive
                ?.contentOrNull
        return PlaylistItem(id = id, title = title, thumbnail = thumbnail)
    }

    private fun parseGridPlaylist(renderer: JsonObject): PlaylistItem? {
        val id = renderer["playlistId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val title = renderer["title"]?.jsonObject?.runsText()?.takeIf { it.isNotBlank() } ?: return null
        val thumbnail =
            renderer["thumbnail"]
                ?.jsonObject
                ?.get("thumbnails")
                ?.jsonArray
                ?.lastOrNull()
                ?.jsonObject
                ?.get("url")
                ?.jsonPrimitive
                ?.contentOrNull
        return PlaylistItem(id = id, title = title, thumbnail = thumbnail)
    }

    /** Parses channel results of a regular YouTube search. */
    fun parseChannels(response: JsonObject): List<ArtistItem> {
        val items = mutableListOf<ArtistItem>()

        fun walk(element: JsonElement) {
            when (element) {
                is JsonObject -> {
                    element["channelRenderer"]?.jsonObject?.let { parseChannel(it)?.let(items::add) }
                    element.values.forEach(::walk)
                }

                is JsonArray -> {
                    element.forEach(::walk)
                }

                else -> {}
            }
        }
        walk(response)
        return items.distinctBy { it.id }
    }

    private fun parseChannel(renderer: JsonObject): ArtistItem? {
        val id = renderer["channelId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val title = renderer["title"]?.jsonObject?.runsText()?.takeIf { it.isNotBlank() } ?: return null
        if (isTopicChannel(title)) return null
        // Channel avatars come back as scheme-less URLs.
        val thumbnail =
            renderer["thumbnail"]
                ?.jsonObject
                ?.get("thumbnails")
                ?.jsonArray
                ?.lastOrNull()
                ?.jsonObject
                ?.get("url")
                ?.jsonPrimitive
                ?.contentOrNull
                ?.let { if (it.startsWith("//")) "https:$it" else it }
        val subscribers =
            renderer["videoCountText"]
                ?.jsonObject
                ?.runsText()
                ?: renderer["subscriberCountText"]?.jsonObject?.runsText()
        return ArtistItem(id = id, title = title, thumbnail = thumbnail, subscribers = subscribers)
    }

    private fun parseVideo(renderer: JsonObject): SongItem? {
        val id = renderer["videoId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val title = renderer["title"]?.jsonObject?.runsText()?.takeIf { it.isNotBlank() } ?: return null
        val owner = renderer["ownerText"]?.jsonObject ?: return null
        val ownerRun = owner["runs"]?.jsonArray?.firstOrNull()?.jsonObject ?: return null
        val channelId =
            ownerRun["navigationEndpoint"]
                ?.jsonObject
                ?.get("browseEndpoint")
                ?.jsonObject
                ?.get("browseId")
                ?.jsonPrimitive
                ?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?: return null
        val ownerName = ownerRun["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (isTopicChannel(ownerName)) return null
        // Live streams and premieres have no length; they cannot be played as a track.
        val duration =
            parseDurationSeconds(
                renderer["lengthText"]
                    ?.jsonObject
                    ?.get("simpleText")
                    ?.jsonPrimitive
                    ?.contentOrNull,
            ) ?: return null
        val thumbnail =
            renderer["thumbnail"]
                ?.jsonObject
                ?.get("thumbnails")
                ?.jsonArray
                ?.lastOrNull()
                ?.jsonObject
                ?.get("url")
                ?.jsonPrimitive
                ?.contentOrNull
        return SongItem(
            id = id,
            title = title,
            thumbnail = thumbnail,
            // The uploader channel id is what the approved list is matched against.
            artists = listOf(ArtistTiny(id = channelId, name = ownerName)),
            album = null,
            duration = duration,
        )
    }

    // Auto-generated YouTube Music "Topic" channels already appear in the music filters, so the YouTube tab skips them.
    private fun isTopicChannel(name: String): Boolean {
        val trimmed = name.trim()
        return trimmed.endsWith("- Topic", ignoreCase = true) || trimmed.endsWith("- נושא")
    }

    private fun JsonObject.runsText(): String? =
        this["runs"]?.jsonArray?.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull.orEmpty() }
            ?: this["simpleText"]?.jsonPrimitive?.contentOrNull
}
