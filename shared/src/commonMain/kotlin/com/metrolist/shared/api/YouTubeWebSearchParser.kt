package com.metrolist.shared.api

import com.metrolist.shared.model.ArtistTiny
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
        return SearchResultPage(items.distinctBy { it.id }, continuation)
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

    private fun JsonObject.runsText(): String? =
        this["runs"]?.jsonArray?.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull.orEmpty() }
            ?: this["simpleText"]?.jsonPrimitive?.contentOrNull
}
