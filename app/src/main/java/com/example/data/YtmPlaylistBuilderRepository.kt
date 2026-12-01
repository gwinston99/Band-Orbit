package com.example.data

import android.util.Log
import com.example.ai.BandOrbitAiService
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

private const val TAG = "YtmPlaylistBuilderRepo"

data class YtmPlaylistEntry(
  val track: Track,
  val artistId: Long,
  val orbitOrder: Int = 1, // 0 = center artist, 1 = 1st-order related, 2 = 2nd-order related
  val isDeepCut: Boolean = true,
  val styleId: String = PlaylistStyle.DEEP_CUTS.id,
  val styleBadge: String = PlaylistStyle.DEEP_CUTS.badge,
  val cutReason: String = "",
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
  private val aiService: BandOrbitAiService = BandOrbitAiService(),
  private val httpClient: OkHttpClient = createHttpClient(),
) {
  private val videoIdCache = ArtistRepository.createBoundedCache<String, String>(500)
  private val playlistUrlCache = ArtistRepository.createBoundedCache<String, String>(200)
  private val deezerDeepCutsCache = ArtistRepository.createBoundedCache<Long, List<Track>>(200)

  private val noRedirectClient: OkHttpClient = httpClient.newBuilder()
    .followRedirects(false)
    .followSslRedirects(false)
    .build()

  /**
   * Call 3: Curates a 25-track playlist in the requested [style] using Gemini AI, enriches each
   * track via Deezer (album art + 30s MP3 preview), and tops up to 25 tracks using Deezer deep-cut
   * album mining if Gemini returns fewer than 25 unique songs.
   */
  suspend fun buildCuratedTracklist(
    orbit: ArtistOrbitData,
    secondOrderArtists: List<Artist> = emptyList(),
    style: PlaylistStyle = PlaylistStyle.DEEP_CUTS,
    relatedOffset: Int = 0,
    excludeTracks: List<String> = emptyList(),
    targetCount: Int = TARGET_TRACK_COUNT,
  ): List<YtmPlaylistEntry> = withContext(Dispatchers.IO) {
    fun rotate(list: List<Artist>, offset: Int): List<Artist> {
      if (list.isEmpty() || offset == 0) return list
      val shift = ((offset % list.size) + list.size) % list.size
      return list.drop(shift) + list.take(shift)
    }

    val includeSecondOrder = secondOrderArtists.isNotEmpty()
    val chosenFirst = rotate(orbit.relatedArtists, relatedOffset).take(if (includeSecondOrder) 11 else 18)
    val chosenSecond = if (includeSecondOrder) {
      rotate(secondOrderArtists, relatedOffset).take(10)
    } else {
      emptyList()
    }

    val artistByKey = LinkedHashMap<String, Pair<Artist, Int>>().apply {
      put(normalizeArtistKey(orbit.artist.name), orbit.artist to 0)
      orbit.relatedArtists.forEach { putIfAbsent(normalizeArtistKey(it.name), it to 1) }
      secondOrderArtists.forEach { putIfAbsent(normalizeArtistKey(it.name), it to 2) }
    }

    val excludedTrackKeys = excludeTracks
      .map { it.lowercase(Locale.US).trim() }
      .toHashSet()

    // 1. Call Gemini AI for 25 curated tracks matching the chosen vibe
    val aiIdeas = aiService.curatePlaylist(
      seedArtistName = orbit.artist.name,
      style = style,
      firstOrderNames = chosenFirst.map { it.name },
      secondOrderNames = chosenSecond.map { it.name },
      shuffleOffset = relatedOffset,
      excludeTracks = excludeTracks,
    )

    // 2. Concurrently enrich AI track ideas via Deezer track search for covers & 30s MP3 previews
    val semaphore = Semaphore(6)
    val enrichedAiEntries = coroutineScope {
      aiIdeas.map { idea ->
        async {
          semaphore.withPermit {
            val matchedArtistPair = artistByKey[normalizeArtistKey(idea.artistName)]
            val artistId = matchedArtistPair?.first?.id
              ?: -(abs(normalizeArtistKey(idea.artistName).hashCode().toLong()) + 1L)
            val resolvedOrder = matchedArtistPair?.second ?: idea.orbitOrder.coerceIn(0, 2)

            val deezerTrack = lookupDeezerTrack(
              artistName = idea.artistName,
              trackTitle = idea.trackTitle,
            )

            val track = if (deezerTrack != null) {
              deezerTrack.copy(
                albumTitle = idea.albumTitle.ifBlank { deezerTrack.albumTitle },
              )
            } else {
              val syntheticId = -(abs("${idea.artistName}::${idea.trackTitle}".lowercase(Locale.US).hashCode().toLong()) + 10_000L)
              Track(
                id = syntheticId,
                title = idea.trackTitle,
                artistName = idea.artistName,
                albumTitle = idea.albumTitle,
                coverUrl = matchedArtistPair?.first?.imageUrl,
                durationSeconds = 0,
                previewUrl = null,
              )
            }

            YtmPlaylistEntry(
              track = track,
              artistId = artistId,
              orbitOrder = resolvedOrder,
              isDeepCut = style == PlaylistStyle.DEEP_CUTS,
              styleId = style.id,
              styleBadge = style.badge,
              cutReason = idea.cutReason.ifBlank { defaultReasonFor(style) },
              isSelected = true,
              isResolving = true,
            )
          }
        }
      }.awaitAll()
    }

    val finalEntries = mutableListOf<YtmPlaylistEntry>()
    val seenTrackKeys = HashSet<String>()
    val seenTrackIds = HashSet<Long>()

    fun tryAddEntry(entry: YtmPlaylistEntry): Boolean {
      if (finalEntries.size >= targetCount) return false
      val key = "${normalizeArtistKey(entry.track.artistName)}::${normalizeArtistKey(entry.track.title)}"
      if (key in seenTrackKeys || entry.track.id in seenTrackIds) return false
      val excludeFmt = "${entry.track.artistName} - ${entry.track.title}".lowercase(Locale.US)
      if (excludeFmt in excludedTrackKeys && finalEntries.size + 1 < targetCount) return false
      seenTrackKeys.add(key)
      seenTrackIds.add(entry.track.id)
      finalEntries.add(entry)
      return true
    }

    enrichedAiEntries.forEach { tryAddEntry(it) }

    // 3. Deezer deep-cut fallback top-up if Gemini returned fewer than targetCount (25) unique tracks
    if (finalEntries.size < targetCount) {
      val topUpCandidates = buildList {
        add(orbit.artist to 0)
        val maxLen = maxOf(chosenFirst.size, chosenSecond.size)
        for (i in 0 until maxLen) {
          if (i < chosenFirst.size) add(chosenFirst[i] to 1)
          if (i < chosenSecond.size) add(chosenSecond[i] to 2)
        }
      }.filter { !it.first.externalOnly && it.first.id > 0L }

      val topUpPools = coroutineScope {
        topUpCandidates.take(16).map { (artist, order) ->
          async {
            semaphore.withPermit {
              val cuts = fetchDeezerDeepCuts(artist)
              Triple(artist, order, cuts)
            }
          }
        }.awaitAll()
      }

      for (pass in 0 until 4) {
        if (finalEntries.size >= targetCount) break
        for ((artist, order, tracks) in topUpPools) {
          if (finalEntries.size >= targetCount) break
          tracks.getOrNull(pass)?.let { track ->
            tryAddEntry(
              YtmPlaylistEntry(
                track = track,
                artistId = artist.id,
                orbitOrder = order,
                isDeepCut = style == PlaylistStyle.DEEP_CUTS,
                styleId = style.id,
                styleBadge = style.badge,
                cutReason = "Catalog album deep cut",
                isSelected = true,
                isResolving = true,
              )
            )
          }
        }
      }
    }

    finalEntries
  }

  private suspend fun lookupDeezerTrack(artistName: String, trackTitle: String): Track? {
    val cleanArtist = artistName.replace("\"", "").trim()
    val cleanTitle = trackTitle.replace("\"", "").trim()
    if (cleanArtist.isBlank() || cleanTitle.isBlank()) return null

    // Primary structured query
    val exactQuery = "artist:\"$cleanArtist\" track:\"$cleanTitle\""
    val primaryHits = runCatching {
      deezerApi.searchTracks(query = exactQuery, limit = 6).data
    }.getOrDefault(emptyList())

    val hits = if (primaryHits.isNotEmpty()) {
      primaryHits
    } else {
      runCatching {
        deezerApi.searchTracks(query = "$cleanArtist $cleanTitle", limit = 6).data
      }.getOrDefault(emptyList())
    }

    val targetArtistKey = normalizeArtistKey(cleanArtist)
    val targetTitleKey = normalizeArtistKey(cleanTitle)
    val best = hits.firstOrNull { dto ->
      val aKey = normalizeArtistKey(dto.artist?.name.orEmpty())
      val tKey = normalizeArtistKey(dto.titleShort ?: dto.title)
      (aKey.contains(targetArtistKey) || targetArtistKey.contains(aKey)) &&
        (tKey.contains(targetTitleKey) || targetTitleKey.contains(tKey))
    } ?: hits.firstOrNull { dto ->
      val aKey = normalizeArtistKey(dto.artist?.name.orEmpty())
      aKey.contains(targetArtistKey) || targetArtistKey.contains(aKey)
    }

    return best?.toDomain(fallbackArtistName = artistName)
  }

  /**
   * Deezer deep-cut mining: fetches up to 4 studio albums/EPs, skips top 5 hits, and reorders
   * mid/late album tracks (`tracks.drop(2) + tracks.take(2)`) ahead of opening singles.
   */
  private suspend fun fetchDeezerDeepCuts(artist: Artist): List<Track> {
    synchronized(deezerDeepCutsCache) { deezerDeepCutsCache[artist.id] }?.let { return it }

    val result = runCatching {
      val topHitKeys = runCatching {
        deezerApi.getTopTracks(artist.id, limit = 5).data
          .map { normalizeArtistKey(it.titleShort ?: it.title) }
          .toSet()
      }.getOrDefault(emptySet())

      val albums = deezerApi.getArtistAlbums(artist.id, limit = 12).data
        .filter { album ->
          val type = album.recordType?.lowercase(Locale.US)
          type == null || type == "album" || type == "ep"
        }
        .take(4)

      val collected = mutableListOf<Track>()
      for (album in albums) {
        val rawTracks = runCatching {
          deezerApi.getAlbumTracks(album.id, limit = 20).data
        }.getOrDefault(emptyList())

        val reordered = if (rawTracks.size > 2) {
          rawTracks.drop(2) + rawTracks.take(2)
        } else {
          rawTracks
        }
        val cover = album.coverMedium ?: album.coverBig
        reordered.forEach { dto ->
          val titleKey = normalizeArtistKey(dto.titleShort ?: dto.title)
          if (titleKey !in topHitKeys) {
            collected.add(
              dto.toDomain(
                fallbackArtistName = artist.name,
                fallbackAlbumTitle = album.title,
                fallbackCoverUrl = cover,
              )
            )
          }
        }
        if (collected.size >= 10) break
      }

      if (collected.isEmpty()) {
        deezerApi.getTopTracks(artist.id, limit = 6).data.map { it.toDomain(artist.name) }
      } else {
        collected.distinctBy { it.id }.take(10)
      }
    }.getOrDefault(emptyList())

    synchronized(deezerDeepCutsCache) { deezerDeepCutsCache[artist.id] = result }
    return result
  }

  /**
   * Resolves a real YouTube video ID for a song using the vibe-specific [style] search hint
   * (`"official audio"`, or `"live {albumTitle}"` / `"live performance"` for Live mode).
   */
  suspend fun resolveYouTubeVideoId(
    track: Track,
    style: PlaylistStyle = PlaylistStyle.DEEP_CUTS,
  ): String? = withContext(Dispatchers.IO) {
    val cacheKey = "${style.id}::${track.artistName.lowercase(Locale.US)}::${track.title.lowercase(Locale.US)}"
    synchronized(videoIdCache) { videoIdCache[cacheKey] }?.let { return@withContext it }

    val hint = when (style) {
      PlaylistStyle.LIVE -> {
        val album = track.albumTitle.trim()
        if (album.isNotBlank()) {
          if (album.contains("live", ignoreCase = true) || album.contains("unplugged", ignoreCase = true)) {
            album
          } else {
            "live $album"
          }
        } else {
          style.youtubeHint
        }
      }
      else -> style.youtubeHint
    }

    val query = "${track.artistName} ${track.title} $hint"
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

    val videoId = try {
      httpClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return@use null
        val body = response.body?.string().orEmpty()
        val rendererMatch = VIDEO_RENDERER_REGEX.find(body)?.groupValues?.getOrNull(1)
        val fallbackMatch = VIDEO_ID_REGEX.find(body)?.groupValues?.getOrNull(1)
        val candidate = rendererMatch ?: fallbackMatch
        candidate?.takeIf { VALID_VIDEO_ID_REGEX.matches(it) }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "YouTube video lookup failed for ${track.title}", e)
      null
    }

    if (videoId != null) {
      synchronized(videoIdCache) { videoIdCache[cacheKey] = videoId }
    }
    videoId
  }

  /**
   * Resolves a batch of YouTube video IDs into a native YouTube Music playlist URL
   * (`https://music.youtube.com/watch?v={firstId}&list={TLGG...}`) by following up to 4 manual
   * redirect hops restricted to youtube.com / music.youtube.com HTTPS hosts.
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
      .take(30)

    if (ids.isEmpty()) {
      return@withContext buildYouTubeMusicMixSearchUrl(fallbackArtistName)
    }

    val cacheKey = ids.joinToString(",")
    synchronized(playlistUrlCache) { playlistUrlCache[cacheKey] }?.let { return@withContext it }

    val seedUrl = "https://www.youtube.com/watch_videos?video_ids=$cacheKey"
    val resolved = runCatching {
      var currentUrl = seedUrl
      var foundListId: String? = null
      var foundVideoId: String? = ids.first()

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
            val nextUrl = if (location.startsWith("http")) {
              location
            } else {
              "https://www.youtube.com$location"
            }
            if (!isAllowedYouTubeHost(nextUrl)) {
              return@runCatching null
            }
            currentUrl = nextUrl
          } else {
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
    synchronized(playlistUrlCache) { playlistUrlCache[cacheKey] = finalUrl }
    finalUrl
  }

  private fun isAllowedYouTubeHost(url: String): Boolean {
    return url.startsWith("https://www.youtube.com/") ||
      url.startsWith("https://youtube.com/") ||
      url.startsWith("https://music.youtube.com/")
  }

  private fun defaultReasonFor(style: PlaylistStyle): String = when (style) {
    PlaylistStyle.DEEP_CUTS -> "Underrated album deep cut"
    PlaylistStyle.HIGH_ENERGY -> "High-momentum standout track"
    PlaylistStyle.FOCUS -> "Steady groove for deep focus"
    PlaylistStyle.LIVE -> "Celebrated live performance"
    PlaylistStyle.CHILL -> "Atmospheric late-night cut"
  }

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
        .take(30)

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
      style: PlaylistStyle,
      entries: List<YtmPlaylistEntry>,
      queueUrl: String,
    ): String {
      val selected = entries.filter { it.isSelected }
      return buildString {
        appendLine(sanitizeNoEmDash(playlistTitle))
        appendLine("${style.label} Edition")
        appendLine()
        selected.forEachIndexed { idx, entry ->
          val albumSuffix = entry.track.albumTitle
            .takeIf { it.isNotBlank() }
            ?.let { " [${sanitizeNoEmDash(it)}]" }
            .orEmpty()
          appendLine(
            sanitizeNoEmDash("${idx + 1}. ${entry.track.artistName} - ${entry.track.title}$albumSuffix")
          )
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
