package com.metrolist.shared.settings

/**
 * Pictures that belong to approved podcast channels are never loaded. Content filters mark the picture of every
 * podcast item they see, and the image loader refuses marked pictures, so no screen has to know about it.
 */
object PodcastImages {
    private val videoThumbnail = Regex("/vi(?:_webp)?/([^/]+)/")

    @Volatile private var marked: Set<String> = emptySet()

    fun mark(url: String?) {
        val key = key(url) ?: return
        if (key !in marked) marked = marked + key
    }

    fun isMarked(url: String?): Boolean = key(url)?.let { it in marked } == true

    // The same picture is requested in several sizes, so a video thumbnail is matched by its video id and a channel
    // picture by its address without the size suffix.
    private fun key(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val withoutQuery = url.substringBefore('?')
        return videoThumbnail.find(withoutQuery)?.groupValues?.get(1)?.let { "vi:$it" } ?: withoutQuery.substringBefore('=')
    }
}
