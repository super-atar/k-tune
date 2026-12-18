package com.metrolist.shared.settings

import com.metrolist.shared.state.GlobalYouTube
import com.metrolist.shared.utils.Logger
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlin.time.Clock

/**
 * Loads the approved artists from a text file in a GitHub repository, using a read-only token so the
 * repository can stay private. The file holds one YouTube channel ID per line, optionally followed by a name.
 * It lists the Haredi artists; Dati artists live in a second file that is added only when the user chose both.
 * When a source is configured it is the only source: the list cannot be edited inside the app.
 */
object ApprovedArtistsRemote {
    private const val TAG = "ApprovedArtistsRemote"
    private const val API_ROOT = "https://api.github.com/repos"
    private const val MAX_RESPONSE_CHARACTERS = 1024 * 1024
    private const val BLOCKED_SONGS_FILE = "blocked-songs.txt"
    private const val DATI_ARTISTS_FILE = "approved-artists-dati.txt"
    private const val PODCASTS_FILE = "approved-podcasts.txt"
    private const val SUGGEST_FORM_FILE = "suggest-form-url.txt"
    private const val REFRESH_INTERVAL_MS = 10L * 60L * 1_000L

    private val SUGGEST_FORM_PREFIXES = listOf("https://forms.gle/", "https://docs.google.com/forms/")
    private val repoPattern = Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")
    private val pathPattern = Regex("[A-Za-z0-9_./-]+")
    private val channelIdPattern = Regex("(?<![A-Za-z0-9_-])UC[A-Za-z0-9_-]{22}(?![A-Za-z0-9_-])")
    private val videoIdPattern = Regex("[A-Za-z0-9_-]{11}")
    private val videoLinkPattern = Regex("(?:[?&]v=|youtu\\.be/)([A-Za-z0-9_-]{11})")
    private val json = Json { ignoreUnknownKeys = true }

    /** Public file URL supplied by the build. When set it replaces the in-app source and needs no token. */
    var builtInUrl: String = ""

    val isConfigured: Boolean
        get() =
            builtInUrl.isNotBlank() ||
                Settings.shared.run { approvedArtistsSourceRepo.isNotBlank() && approvedArtistsSourceToken.isNotBlank() }

    fun isValidSource(
        repo: String,
        path: String,
    ): Boolean = repo.matches(repoPattern) && path.matches(pathPattern) && ".." !in path && !path.startsWith("/")

    fun saveSource(
        repo: String,
        path: String,
        token: String,
    ) {
        require(isValidSource(repo, path) && token.isNotBlank())
        Settings.shared.approvedArtistsSourceRepo = repo
        Settings.shared.approvedArtistsSourcePath = path
        Settings.shared.approvedArtistsSourceToken = token
        Settings.shared.approvedArtistsSourceUpdatedAt = 0L
    }

    fun clearSource() {
        Settings.shared.approvedArtistsSourceRepo = ""
        Settings.shared.approvedArtistsSourcePath = ""
        Settings.shared.approvedArtistsSourceToken = ""
        Settings.shared.approvedArtistsSourceUpdatedAt = 0L
    }

    /** Returns the number of artists loaded, or null when nothing was due. On failure the previous list stays in force. */
    suspend fun refresh(force: Boolean = false): Result<Int?> {
        if (!isConfigured) return Result.success(null)
        val now = Clock.System.now().toEpochMilliseconds()
        if (!force && now - Settings.shared.approvedArtistsSourceUpdatedAt < REFRESH_INTERVAL_MS) return Result.success(null)
        return try {
            val response =
                if (builtInUrl.isNotBlank()) {
                    GlobalYouTube.client.get(builtInUrl)
                } else {
                    val repo = Settings.shared.approvedArtistsSourceRepo
                    val path = Settings.shared.approvedArtistsSourcePath
                    check(isValidSource(repo, path)) { "Invalid approved artists source" }
                    GlobalYouTube.client.get("$API_ROOT/$repo/contents/$path") {
                        header(HttpHeaders.Authorization, "Bearer ${Settings.shared.approvedArtistsSourceToken}")
                        header(HttpHeaders.Accept, "application/vnd.github.raw+json")
                        header("X-GitHub-Api-Version", "2022-11-28")
                    }
                }
            check(response.status.isSuccess()) { "Approved artists request failed (${response.status.value})" }
            val body = response.bodyAsText()
            check(body.length <= MAX_RESPONSE_CHARACTERS) { "Approved artists file is too large" }
            val artists = parse(body)
            check(artists.isNotEmpty()) { "Approved artists file contains no channel IDs" }
            Settings.shared.approvedArtistsJson = json.encodeToString(artists)
            Settings.shared.approvedArtistsSourceUpdatedAt = now
            BlockedContent.contentFiltersChanged()
            refreshBlockedSongs()
            refreshDatiArtists()
            refreshApprovedPodcasts()
            // Report the artists actually in force, so the Haredi and Dati choice shows both lists in the count.
            Result.success(BlockedContent.approvedArtists().size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Approved artists refresh failed; keeping the previous list", e)
            Result.failure(e)
        }
    }

    /** The blocked songs file sits next to the approved artists file. Failures keep the previous list. */
    private suspend fun refreshBlockedSongs() {
        if (builtInUrl.isBlank()) return
        try {
            val response = GlobalYouTube.client.get(builtInUrl.substringBeforeLast('/') + "/" + BLOCKED_SONGS_FILE)
            // A missing file means no songs are blocked remotely.
            val ids =
                if (response.status.value == 404) {
                    emptyList()
                } else {
                    check(response.status.isSuccess()) { "Blocked songs request failed (${response.status.value})" }
                    val body = response.bodyAsText()
                    check(body.length <= MAX_RESPONSE_CHARACTERS) { "Blocked songs file is too large" }
                    parseBlockedSongIds(body)
                }
            Settings.shared.remoteBlockedSongIds = ids.joinToString(",")
            BlockedContent.contentFiltersChanged()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Blocked songs refresh failed; keeping the previous list", e)
        }
    }

    /** The Dati artists file sits next to the Haredi file, in the same format and with no artist in both. A missing file means none. */
    private suspend fun refreshDatiArtists() {
        if (builtInUrl.isBlank()) return
        try {
            val response = GlobalYouTube.client.get(builtInUrl.substringBeforeLast('/') + "/" + DATI_ARTISTS_FILE)
            val artists =
                if (response.status.value == 404) {
                    emptyList()
                } else {
                    check(response.status.isSuccess()) { "Dati artists request failed (${response.status.value})" }
                    val body = response.bodyAsText()
                    check(body.length <= MAX_RESPONSE_CHARACTERS) { "Dati artists file is too large" }
                    parse(body)
                }
            Settings.shared.remoteDatiArtistsJson = json.encodeToString(artists)
            BlockedContent.contentFiltersChanged()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Dati artists refresh failed; keeping the previous list", e)
        }
    }

    /** The approved podcasts file sits next to the artists file, in the same format. A missing file means no podcasts. */
    private suspend fun refreshApprovedPodcasts() {
        if (builtInUrl.isBlank()) return
        try {
            val response = GlobalYouTube.client.get(builtInUrl.substringBeforeLast('/') + "/" + PODCASTS_FILE)
            val podcasts =
                if (response.status.value == 404) {
                    emptyList()
                } else {
                    check(response.status.isSuccess()) { "Approved podcasts request failed (${response.status.value})" }
                    val body = response.bodyAsText()
                    check(body.length <= MAX_RESPONSE_CHARACTERS) { "Approved podcasts file is too large" }
                    parse(body)
                }
            Settings.shared.remoteApprovedPodcastsJson = json.encodeToString(podcasts)
            BlockedContent.contentFiltersChanged()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Approved podcasts refresh failed; keeping the previous list", e)
        }
    }

    /**
     * The suggestion form link sits next to the approved artists file, so it can change without an app update.
     * Returns null when no file is published or it holds no Google Forms link.
     */
    suspend fun fetchSuggestFormUrl(): String? {
        if (builtInUrl.isBlank()) return null
        return try {
            val response = GlobalYouTube.client.get(builtInUrl.substringBeforeLast('/') + "/" + SUGGEST_FORM_FILE)
            if (!response.status.isSuccess()) return null
            val body = response.bodyAsText()
            if (body.length > MAX_RESPONSE_CHARACTERS) return null
            body
                .lineSequence()
                .map { it.trim() }
                .firstOrNull { line -> SUGGEST_FORM_PREFIXES.any { line.startsWith(it) } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Suggestion form link could not be loaded", e)
            null
        }
    }

    /** One song per line, as a video ID or a YouTube link, optionally followed by a title. Lines starting with # are ignored. */
    internal fun parseBlockedSongIds(text: String): List<String> =
        text
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                videoLinkPattern.find(line)?.groupValues?.get(1)
                    ?: line.substringBefore(' ').takeIf { videoIdPattern.matches(it) }
            }.distinct()
            .toList()

    internal fun parse(text: String): List<ApprovedArtist> =
        text
            .lineSequence()
            .mapNotNull { line ->
                val match = channelIdPattern.find(line) ?: return@mapNotNull null
                val name = line.substring(match.range.last + 1).trim(' ', '\t', '#', ',', '"', '\'', ':', '-')
                ApprovedArtist(id = match.value, name = name.ifBlank { match.value }, thumbnail = null)
            }.distinctBy { it.id }
            .toList()
}
