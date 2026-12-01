package com.example.data

import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class YtmPlaylistEntry(
  val track: Track,
  val artistId: Long,
  val orbitOrder: Int = 1, // 0 = center artist, 1 = 1st-order related, 2 = 2nd-order related
  val isSelected: Boolean = true,
  val videoId: String? = null,
  val isResolving: Boolean = false,
) {
  val youtubeMusicTrackUrl: String
    get() = if (videoId != null) {
      "https://music.youtube.com/watch?v=$videoId"
    } else {
      val q = URLEncoder.encode("${track.artistName} ${track.title}", "UTF-8")
      "https://music.youtube.com/search?q=$q"
    }
}

class YtmPlaylistBuilderRepository(
  private val deezerApi: DeezerApiService = ArtistRepository.createDefaultApi(),
  private val httpClient: OkHttpClient = createHttpClient(),
) {
  private val videoIdCache = LinkedHashMap<String, String>()

  /**
   * Collects up to [targetCount] (default 25) unique tracks across the center band,
   * 1st-order related artists, and (when [secondOrderArtists] is provided in Extended mode)
   * 2nd-order related artists interleaved for balanced discovery.
   */
  suspend fun buildSeedTracklist(
    orbit: ArtistOrbitData,
    secondOrderArtists: List<Artist> = emptyList(),
    relatedOffset: Int = 0,
    targetCount: Int = TARGET_TRACK_COUNT,
  ): List<YtmPlaylistEntry> = withContext(Dispatchers.IO) {
    val entries = mutableListOf<YtmPlaylistEntry>()
    val seenTrackIds = HashSet<Long>()

    fun addTrack(track: Track, artistId: Long, order: Int): Boolean {
      if (entries.size >= targetCount) return false
      if (!seenTrackIds.add(track.id)) return false
      entries.add(
        YtmPlaylistEntry(
          track = track,
          artistId = artistId,
          orbitOrder = order,
          isSelected = true,
          isResolving = true,
        )
      )
      return true
    }

    // 1. Seed with up to 3 top tracks from the center artist
    val centerTracks = orbit.topTracks
    centerTracks.take(3).forEach { track ->
      addTrack(track, orbit.artist.id, 0)
    }

    // 2. Rotate & select candidate related artists (1st-order only, or 1st + 2nd-order in Extended mode)
    fun rotate(list: List<Artist>, offset: Int): List<Artist> {
      if (list.isEmpty() || offset == 0) return list
      val shift = offset % list.size
      return list.drop(shift) + list.take(shift)
    }

    val includeSecondOrder = secondOrderArtists.isNotEmpty()
    val chosenFirst = rotate(orbit.relatedArtists, relatedOffset).take(if (includeSecondOrder) 12 else 22)
    val chosenSecond = if (includeSecondOrder) {
      rotate(secondOrderArtists, relatedOffset).take(12)
    } else {
      emptyList()
    }

    // Interleave 1st-order and 2nd-order artists so playlists have a balanced blend
    val candidates = mutableListOf<Pair<Artist, Int>>()
    val maxLen = maxOf(chosenFirst.size, chosenSecond.size)
    for (i in 0 until maxLen) {
      if (i < chosenFirst.size) candidates.add(chosenFirst[i] to 1)
      if (i < chosenSecond.size) candidates.add(chosenSecond[i] to 2)
    }

    // 3. Fetch top tracks (up to 4 each) concurrently for all candidate artists
    val semaphore = Semaphore(6)
    val artistPools = coroutineScope {
      candidates.map { (artist, order) ->
        async {
          semaphore.withPermit {
            val tracks = runCatching {
              deezerApi.getTopTracks(artist.id, limit = 4).data
                .map { it.toDomain(artist.name) }
            }.getOrDefault(emptyList())
            Triple(artist, order, tracks)
          }
        }
      }.awaitAll()
    }

    // 4. Round-robin across candidate pools (pass 0 = top track from each artist, pass 1..3 = fill to 25)
    for (pass in 0 until 4) {
      if (entries.size >= targetCount) break
      for ((artist, order, tracks) in artistPools) {
        if (entries.size >= targetCount) break
        tracks.getOrNull(pass)?.let { track ->
          addTrack(track, artist.id, order)
        }
      }
      // If still short after pass 0, mix in remaining center artist top tracks too
      if (pass == 0 && entries.size < targetCount) {
        centerTracks.drop(3).forEach { track ->
          addTrack(track, orbit.artist.id, 0)
        }
      }
    }

    entries
  }

  /**
   * Resolves a real YouTube video ID for a song by querying YouTube's public search results
   * for "{artist} {title} official audio".
   */
  suspend fun resolveYouTubeVideoId(track: Track): String? = withContext(Dispatchers.IO) {
    val cacheKey = "${track.artistName.lowercase()}::${track.title.lowercase()}"
    videoIdCache[cacheKey]?.let { return@withContext it }

    val query = "${track.artistName} ${track.title} official audio"
    val encoded = URLEncoder.encode(query, "UTF-8")
    val url = "https://www.youtube.com/results?search_query=$encoded"

    val request = Request.Builder()
      .url(url)
      .header(
        "User-Agent",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
      )
      .header("Accept-Language", "en-US,en;q=0.9")
      .build()

    val videoId = runCatching {
      httpClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return@use null
        val body = response.body?.string().orEmpty()
        // Prioritize videoRenderer entries (actual playable videos, not playlists/channels)
        val rendererMatch = VIDEO_RENDERER_REGEX.find(body)?.groupValues?.getOrNull(1)
        val fallbackMatch = VIDEO_ID_REGEX.find(body)?.groupValues?.getOrNull(1)
        val candidate = rendererMatch ?: fallbackMatch
        candidate?.takeIf { VALID_VIDEO_ID_REGEX.matches(it) }
      }
    }.getOrNull()

    if (videoId != null) {
      videoIdCache[cacheKey] = videoId
    }
    videoId
  }

  /**
   * Resolves a batch of YouTube video IDs into a native YouTube Music playlist URL
   * (`https://music.youtube.com/watch?v={firstId}&list={TLGG...}`) by following YouTube's
   * server-side `watch_videos` redirect and rewriting the host to `music.youtube.com`.
   */
  suspend fun resolveYouTubeMusicPlaylistUrl(
    entries: List<YtmPlaylistEntry>,
    fallbackArtistName: String,
  ): String = withContext(Dispatchers.IO) {
    val ids = entries
      .filter { it.isSelected }
      .mapNotNull { it.videoId }
      .filter { VALID_VIDEO_ID_REGEX.matches(it) }
      .distinct()

    if (ids.isEmpty()) {
      return@withContext buildYouTubeMusicMixSearchUrl(fallbackArtistName)
    }

    val cacheKey = ids.joinToString(",")
    playlistUrlCache[cacheKey]?.let { return@withContext it }

    val seedUrl = "https://www.youtube.com/watch_videos?video_ids=$cacheKey"
    val resolved = runCatching {
      var currentUrl = seedUrl
      var foundListId: String? = null
      var foundVideoId: String? = ids.first()

      // Follow up to 4 redirect hops manually to extract the server-generated TLGG list ID
      for (hop in 0 until 4) {
        val req = Request.Builder()
          .url(currentUrl)
          .header(
            "User-Agent",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
          )
          .header("Accept-Language", "en-US,en;q=0.9")
          .build()

        noRedirectClient.newCall(req).execute().use { response ->
          val location = response.header("Location")
          val candidateUrl = location ?: response.request.url.toString()

          val listMatch = LIST_PARAM_REGEX.find(candidateUrl)?.groupValues?.getOrNull(1)
          val videoMatch = VIDEO_PARAM_REGEX.find(candidateUrl)?.groupValues?.getOrNull(1)
          if (videoMatch != null && VALID_VIDEO_ID_REGEX.matches(videoMatch)) {
            foundVideoId = videoMatch
          }
          if (listMatch != null) {
            foundListId = listMatch
            return@runCatching "https://music.youtube.com/watch?v=${foundVideoId ?: ids.first()}&list=$listMatch"
          }

          if (response.isRedirect && !location.isNullOrBlank()) {
            currentUrl = if (location.startsWith("http")) {
              location
            } else {
              "https://www.youtube.com$location"
            }
          } else {
            // Check response body canonical URL if no Location header contained list=
            val body = response.body?.string().orEmpty()
            val bodyList = LIST_PARAM_REGEX.find(body)?.groupValues?.getOrNull(1)
            if (bodyList != null) {
              foundListId = bodyList
              return@runCatching "https://music.youtube.com/watch?v=${foundVideoId ?: ids.first()}&list=$bodyList"
            }
            return@runCatching null
          }
        }
      }

      foundListId?.let { listId ->
        "https://music.youtube.com/watch?v=${foundVideoId ?: ids.first()}&list=$listId"
      }
    }.getOrNull()

    val finalUrl = resolved ?: buildPlaylistQueueUrl(entries, fallbackArtistName)
    playlistUrlCache[cacheKey] = finalUrl
    finalUrl
  }

  private val playlistUrlCache = LinkedHashMap<String, String>()
  private val noRedirectClient: OkHttpClient = httpClient.newBuilder()
    .followRedirects(false)
    .followSslRedirects(false)
    .build()

  companion object {
    const val TARGET_TRACK_COUNT = 25

    private val VIDEO_RENDERER_REGEX =
      Regex("\"videoRenderer\":\\{\"videoId\":\"([a-zA-Z0-9_-]{11})\"")
    private val VIDEO_ID_REGEX = Regex("\"videoId\":\"([a-zA-Z0-9_-]{11})\"")
    private val VALID_VIDEO_ID_REGEX = Regex("^[a-zA-Z0-9_-]{11}$")
    private val LIST_PARAM_REGEX = Regex("[?&]list=([a-zA-Z0-9_-]+)")
    private val VIDEO_PARAM_REGEX = Regex("[?&]v=([a-zA-Z0-9_-]{11})")

    fun buildPlaylistQueueUrl(
      entries: List<YtmPlaylistEntry>,
      fallbackArtistName: String,
    ): String {
      val ids = entries
        .filter { it.isSelected }
        .mapNotNull { it.videoId }
        .filter { VALID_VIDEO_ID_REGEX.matches(it) }
        .distinct()

      return if (ids.isNotEmpty()) {
        "https://music.youtube.com/watch_videos?video_ids=${ids.joinToString(",")}"
      } else {
        buildYouTubeMusicMixSearchUrl(fallbackArtistName)
      }
    }

    fun buildYouTubeMusicMixSearchUrl(artistName: String): String {
      val q = URLEncoder.encode(artistName, "UTF-8")
      return "https://music.youtube.com/search?q=$q"
    }

    fun formatShareableTracklist(
      playlistTitle: String,
      entries: List<YtmPlaylistEntry>,
      queueUrl: String,
    ): String {
      val selected = entries.filter { it.isSelected }
      return buildString {
        appendLine(playlistTitle)
        appendLine()
        selected.forEachIndexed { idx, entry ->
          appendLine("${idx + 1}. ${entry.track.artistName} — ${entry.track.title}")
          appendLine("   ${entry.youtubeMusicTrackUrl}")
        }
        appendLine()
        append("Play all in YouTube Music: $queueUrl")
      }
    }

    private fun createHttpClient(): OkHttpClient = OkHttpClient.Builder()
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(12, TimeUnit.SECONDS)
      .followRedirects(true)
      .build()
  }
}
