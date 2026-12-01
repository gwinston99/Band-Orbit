package com.example.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query

interface AudioDbApiService {
  @GET("api/v1/json/123/search.php")
  suspend fun searchArtist(@Query("s") artistName: String): AudioDbSearchResponse
}

interface MusicBrainzApiService {
  @GET("ws/2/artist/")
  suspend fun searchArtist(
    @Query("query") query: String,
    @Query("limit") limit: Int = 3,
    @Query("fmt") fmt: String = "json",
    @Header("User-Agent") userAgent: String = USER_AGENT,
  ): MusicBrainzSearchResponse

  @GET("ws/2/artist/{mbid}")
  suspend fun getArtistDetail(
    @Path("mbid") mbid: String,
    @Query("inc") inc: String = "genres+tags",
    @Query("fmt") fmt: String = "json",
    @Header("User-Agent") userAgent: String = USER_AGENT,
  ): MusicBrainzArtistDetailDto

  companion object {
    const val USER_AGENT = "BandOrbitAndroid/1.0 (https://bandorbit.app)"
  }
}

interface WikipediaApiService {
  @GET("api/rest_v1/page/summary/{title}")
  suspend fun getSummary(
    @Path("title", encoded = true) encodedTitle: String,
    @Header("User-Agent") userAgent: String = MusicBrainzApiService.USER_AGENT,
  ): WikipediaSummaryDto
}

class ArtistProfileRepository(
  private val deezerApi: DeezerApiService = ArtistRepository.createDefaultApi(),
  private val audioDbApi: AudioDbApiService = createAudioDbApi(),
  private val musicBrainzApi: MusicBrainzApiService = createMusicBrainzApi(),
  private val wikipediaApi: WikipediaApiService = createWikipediaApi(),
) {
  private val profileCache = LinkedHashMap<Long, ArtistProfile>()

  suspend fun loadArtistProfile(
    artist: Artist,
    knownTracks: List<Track> = emptyList(),
  ): RepoResult<ArtistProfile> = withContext(Dispatchers.IO) {
    profileCache[artist.id]?.let { cached ->
      return@withContext RepoResult.Success(cached)
    }

    try {
      val profile = coroutineScope {
        val audioDbDeferred = async { fetchAudioDb(artist.name) }
        val mbDeferred = async { fetchMusicBrainz(artist.name) }
        val tracksDeferred = async {
          if (knownTracks.isNotEmpty()) {
            knownTracks
          } else if (artist.externalOnly || artist.id <= 0L) {
            emptyList()
          } else {
            runCatching {
              deezerApi.getTopTracks(artist.id, limit = 5).data.map { it.toDomain(artist.name) }
            }.getOrDefault(emptyList())
          }
        }

        val audioDb = audioDbDeferred.await()
        val mb = mbDeferred.await()
        val tracks = tracksDeferred.await()

        val rawAudioDbBio = audioDb?.strBiographyEN?.trim()?.takeIf { it.length > 30 }
        val wikiBio = if (rawAudioDbBio == null) fetchWikipediaMusicBio(artist.name) else null
        val fullBio = rawAudioDbBio ?: wikiBio
        val briefBio = fullBio?.let { extractBriefBio(it) }

        val genres = linkedSetOf<String>()
        val moods = linkedSetOf<String>()
        val styles = linkedSetOf<String>()

        // 1. Ingest TheAudioDB explicit genre / mood / style fields
        audioDb?.strGenre?.let { splitTags(it).forEach { tag -> genres.add(tag) } }
        audioDb?.strMood?.let { splitTags(it).forEach { tag -> moods.add(tag) } }
        audioDb?.strStyle?.let { splitTags(it).forEach { tag -> styles.add(tag) } }

        // 2. Ingest MusicBrainz official genres and community tags
        val mbGenres = mb?.genres.orEmpty().sortedByDescending { it.count }
        mbGenres.take(6).forEach { g ->
          val clean = normalizeTag(g.name)
          if (clean.isNotBlank()) genres.add(clean)
        }

        val mbTags = mb?.tags.orEmpty()
          .filter { it.count >= 0 }
          .sortedByDescending { it.count }

        val lowerGenres = genres.map { it.lowercase(Locale.US) }.toSet()

        mbTags.forEach { tag ->
          val lower = tag.name.trim().lowercase(Locale.US)
          if (lower.isBlank() || isNoiseTag(lower)) return@forEach
          val formatted = normalizeTag(lower)
          when {
            isMoodTag(lower) -> moods.add(formatted)
            lower in lowerGenres -> Unit
            styles.size < 8 -> styles.add(formatted)
          }
        }

        // Remove duplicates across buckets (keep genres primary, styles secondary)
        val genreLowerFinal = genres.map { it.lowercase(Locale.US) }.toSet()
        val moodLowerFinal = moods.map { it.lowercase(Locale.US) }.toSet()
        val dedupedStyles = styles.filterNot {
          val l = it.lowercase(Locale.US)
          l in genreLowerFinal || l in moodLowerFinal
        }

        val origin = listOfNotNull(
          mb?.beginArea?.name?.takeIf { it.isNotBlank() },
          audioDb?.strCountry?.takeIf { it.isNotBlank() }
            ?: mb?.area?.name?.takeIf { it.isNotBlank() },
        ).distinct().joinToString(", ").takeIf { it.isNotBlank() }

        val formedYear = audioDb?.intFormedYear
          ?.trim()
          ?.takeIf { it.length == 4 && it.all(Char::isDigit) && it != "0000" }
          ?: mb?.lifeSpan?.begin?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }

        val sources = buildList {
          if (audioDb != null) add("TheAudioDB")
          if (mb != null) add("MusicBrainz")
          if (wikiBio != null) add("Wikipedia")
        }

        ArtistProfile(
          artist = artist,
          origin = origin,
          formedYear = formedYear,
          briefBio = briefBio,
          fullBio = fullBio,
          genres = genres.take(6),
          moods = moods.take(6),
          styles = dedupedStyles.take(7),
          bannerImageUrl = (audioDb?.strArtistFanart ?: audioDb?.strArtistBanner)
            ?.takeIf { it.isNotBlank() }
            ?: artist.heroImageUrl,
          topTracks = tracks,
          sources = sources,
        )
      }

      profileCache[artist.id] = profile
      RepoResult.Success(profile)
    } catch (e: Exception) {
      RepoResult.Error(e.localizedMessage ?: "Unable to load artist profile.")
    }
  }

  private suspend fun fetchAudioDb(artistName: String): AudioDbArtistDto? = runCatching {
    val list = audioDbApi.searchArtist(artistName).artists.orEmpty()
    list.firstOrNull { it.strArtist.equals(artistName, ignoreCase = true) } ?: list.firstOrNull()
  }.getOrNull()

  private suspend fun fetchMusicBrainz(artistName: String): MusicBrainzArtistDetailDto? = runCatching {
    val escaped = artistName.replace("\"", "")
    val search = musicBrainzApi.searchArtist(query = "artist:\"$escaped\"", limit = 4)
    val best = search.artists.firstOrNull { it.name.equals(artistName, ignoreCase = true) }
      ?: search.artists.firstOrNull()
      ?: return@runCatching null

    musicBrainzApi.getArtistDetail(mbid = best.id)
  }.getOrNull()

  private suspend fun fetchWikipediaMusicBio(artistName: String): String? {
    val candidates = listOf(
      "${artistName}_(band)",
      "${artistName}_(musician)",
      artistName,
    )
    for (candidate in candidates) {
      val summary = runCatching {
        val encoded = URLEncoder.encode(candidate.replace(' ', '_'), "UTF-8")
          .replace("+", "%20")
        wikipediaApi.getSummary(encoded)
      }.getOrNull() ?: continue

      if (summary.type == "disambiguation") continue
      val extract = summary.extract?.trim().orEmpty()
      if (extract.length < 40) continue

      val descLower = (summary.description.orEmpty() + " " + extract.take(220)).lowercase(Locale.US)
      val looksMusical = MUSIC_BIO_HINTS.any { descLower.contains(it) }
      if (looksMusical || candidate.contains("(")) {
        return extract
      }
    }
    return null
  }

  private fun extractBriefBio(fullText: String): String {
    val clean = fullText
      .replace(Regex("\\s+"), " ")
      .trim()
    if (clean.length <= 320) return clean

    val sentenceRegex = Regex("[^.!?]+[.!?]")
    val sentences = sentenceRegex.findAll(clean).map { it.value.trim() }.toList()
    if (sentences.isEmpty()) return clean.take(300).trimEnd() + "…"

    val builder = StringBuilder()
    for (sentence in sentences.take(3)) {
      if (builder.isNotEmpty() && builder.length + sentence.length > 340) break
      if (builder.isNotEmpty()) builder.append(' ')
      builder.append(sentence)
    }
    return builder.toString().ifBlank { clean.take(300).trimEnd() + "…" }
  }

  private fun splitTags(raw: String): List<String> {
    return raw.split("/", ",", ";", "|", "·")
      .map { normalizeTag(it) }
      .filter { it.isNotBlank() && !it.equals("None", ignoreCase = true) && !it.equals("N/A", ignoreCase = true) }
  }

  private fun normalizeTag(raw: String): String {
    return raw.trim()
      .split(" ")
      .filter { it.isNotBlank() }
      .joinToString(" ") { word ->
        if (word.length <= 3 && word.all(Char::isUpperCase)) {
          word
        } else {
          word.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
          }
        }
      }
  }

  private fun isMoodTag(lower: String): Boolean {
    return MOOD_KEYWORDS.any { keyword ->
      lower == keyword || lower.contains(keyword)
    }
  }

  private fun isNoiseTag(lower: String): Boolean {
    return lower.length < 3 ||
      lower.all { it.isDigit() || it == 's' } ||
      NOISE_TAGS.contains(lower) ||
      lower.startsWith("seen live") ||
      lower.startsWith("english") ||
      lower.startsWith("american") ||
      lower.startsWith("british") ||
      lower.startsWith("french") && lower == "french" ||
      lower.startsWith("australian") ||
      lower.startsWith("canadian") ||
      lower.startsWith("uk ")
  }

  companion object {
    private val MUSIC_BIO_HINTS = listOf(
      "band", "musician", "singer", "songwriter", "rapper", "producer",
      "duo", "trio", "quartet", "rock", "pop", "jazz", "hip hop", "electronic",
      "album", "music", "composer", "dj", "vocalist", "guitarist",
    )

    private val MOOD_KEYWORDS = setOf(
      "melancholic", "melancholy", "atmospheric", "dreamy", "energetic", "upbeat",
      "dark", "gloomy", "introspective", "psychedelic", "chill", "relaxed",
      "aggressive", "angry", "intense", "romantic", "sensual", "hypnotic",
      "nostalgic", "bittersweet", "somber", "sad", "happy", "joyful",
      "uplifting", "ethereal", "lush", "moody", "brooding", "haunting",
      "playful", "quirky", "whimsical", "groovy", "funky", "warm",
      "raw", "gritty", "rebellious", "anxious", "eerie", "cinematic",
      "peaceful", "mellow", "soothing", "passionate", "emotional", "trippy",
      "epic", "anthemic", "ironic", "cynical", "laid-back", "euphoric",
      "nocturnal", "spacey", "meditative", "confident", "driving",
    )

    private val NOISE_TAGS = setOf(
      "british", "american", "english", "uk", "usa", "england", "london",
      "california", "new york", "band", "rock band", "male vocalists",
      "female vocalists", "favorite", "favorites", "awesome", "love",
      "spotify", "grammy", "rock and roll hall of fame",
    )

    private fun sharedClient(): OkHttpClient = OkHttpClient.Builder()
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(12, TimeUnit.SECONDS)
      .build()

    private fun sharedMoshi(): Moshi = Moshi.Builder()
      .addLast(KotlinJsonAdapterFactory())
      .build()

    fun createAudioDbApi(): AudioDbApiService = Retrofit.Builder()
      .baseUrl("https://www.theaudiodb.com/")
      .client(sharedClient())
      .addConverterFactory(MoshiConverterFactory.create(sharedMoshi()))
      .build()
      .create(AudioDbApiService::class.java)

    fun createMusicBrainzApi(): MusicBrainzApiService = Retrofit.Builder()
      .baseUrl("https://musicbrainz.org/")
      .client(sharedClient())
      .addConverterFactory(MoshiConverterFactory.create(sharedMoshi()))
      .build()
      .create(MusicBrainzApiService::class.java)

    fun createWikipediaApi(): WikipediaApiService = Retrofit.Builder()
      .baseUrl("https://en.wikipedia.org/")
      .client(sharedClient())
      .addConverterFactory(MoshiConverterFactory.create(sharedMoshi()))
      .build()
      .create(WikipediaApiService::class.java)
  }
}
