package com.example.data

import android.util.Log
import com.example.ai.BandOrbitAiService
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

private const val TAG = "ArtistRepository"

sealed interface RepoResult<out T> {
  data class Success<T>(val value: T) : RepoResult<T>
  data class Error(val message: String) : RepoResult<Nothing>
}

data class BandSearchPayload(
  val primaryOrbit: ArtistOrbitData,
  val alternateMatches: List<Artist>,
)

private data class MusicBrainzCatalogContext(
  val memberOf: List<String> = emptyList(),
  val associated: List<String> = emptyList(),
  val tags: List<String> = emptyList(),
  val mbid: String? = null,
)

class ArtistRepository(
  private val api: DeezerApiService = createDefaultApi(),
  private val musicBrainzApi: MusicBrainzApiService = ArtistProfileRepository.createMusicBrainzApi(),
  private val aiService: BandOrbitAiService = BandOrbitAiService(),
) {
  private val orbitCache = createBoundedCache<Long, ArtistOrbitData>(200)
  private val secondOrderCache = createBoundedCache<Long, SecondOrderOrbitData>(200)
  private val deezerArtistLookupCache = createBoundedCache<String, Artist?>(600)

  suspend fun searchAndLoadRelated(rawQuery: String): RepoResult<BandSearchPayload?> =
    withContext(Dispatchers.IO) {
      val cleanQuery = rawQuery.trim()
      if (cleanQuery.isEmpty()) {
        return@withContext RepoResult.Success(null)
      }
      try {
        val searchResponse = api.searchArtists(query = cleanQuery, limit = 10)
        val candidates = searchResponse.data.map { it.toDomain() }
        if (candidates.isEmpty()) {
          return@withContext RepoResult.Success(null)
        }

        // Prefer exact normalized name match; otherwise pick the top result.
        val normalizedQuery = normalizeArtistKey(cleanQuery)
        val exactMatch = candidates.firstOrNull { normalizeArtistKey(it.name) == normalizedQuery }
        val primary = exactMatch ?: candidates.first()
        val alternates = candidates.filter { it.id != primary.id }.take(5)

        val orbit = fetchOrbitInternal(primary)
        RepoResult.Success(
          BandSearchPayload(
            primaryOrbit = orbit,
            alternateMatches = alternates,
          )
        )
      } catch (e: CancellationException) {
        throw e
      } catch (e: IOException) {
        Log.e(TAG, "Network error during search", e)
        RepoResult.Error("Unable to reach the music catalog. Check your internet connection.")
      } catch (e: HttpException) {
        Log.e(TAG, "HTTP error during search: ${e.code()}", e)
        RepoResult.Error("Music catalog returned an error (HTTP ${e.code()}). Please try again.")
      } catch (e: Exception) {
        Log.e(TAG, "Search failed for $cleanQuery", e)
        RepoResult.Error(e.localizedMessage ?: "Something went wrong while researching $cleanQuery.")
      }
    }

  suspend fun loadArtistOrbit(artist: Artist): RepoResult<ArtistOrbitData> =
    withContext(Dispatchers.IO) {
      synchronized(orbitCache) { orbitCache[artist.id] }?.let { cached ->
        return@withContext RepoResult.Success(cached)
      }
      try {
        val orbit = fetchOrbitInternal(artist)
        RepoResult.Success(orbit)
      } catch (e: CancellationException) {
        throw e
      } catch (e: IOException) {
        Log.e(TAG, "Network error loading orbit for ${artist.name}", e)
        RepoResult.Error("Unable to load related artists for ${artist.name}. Check your connection.")
      } catch (e: HttpException) {
        Log.e(TAG, "HTTP error loading orbit for ${artist.name}: ${e.code()}", e)
        RepoResult.Error("Could not load ${artist.name} (HTTP ${e.code()}).")
      } catch (e: Exception) {
        Log.e(TAG, "Failed to load orbit for ${artist.name}", e)
        RepoResult.Error(e.localizedMessage ?: "Failed to load ${artist.name}.")
      }
    }

  /**
   * Call 2: Second-Order Extended Research using Gemini Search Grounding + Deezer Catalog Fallback.
   * Expands up to 6 prioritized 1st-order parents, excludes seed & all 1st-order artists,
   * enriches discoveries on Deezer, and highlights recurring 2+ connection bridge artists first.
   */
  suspend fun loadSecondOrderOrbit(orbit: ArtistOrbitData): RepoResult<SecondOrderOrbitData> =
    withContext(Dispatchers.IO) {
      synchronized(secondOrderCache) { secondOrderCache[orbit.artist.id] }?.let { cached ->
        return@withContext RepoResult.Success(cached)
      }

      val innerParents = selectPrioritizedInnerParents(orbit.relatedArtists, maxCount = 6)
      if (innerParents.isEmpty()) {
        val empty = SecondOrderOrbitData(
          centerArtistId = orbit.artist.id,
          innerParents = emptyList(),
          secondOrderArtists = emptyList(),
          expandedCount = 0,
          totalFirstOrderCount = orbit.relatedArtists.size,
        )
        return@withContext RepoResult.Success(empty)
      }

      try {
        // Pre-fetch live Deezer related lists per parent for catalog-grounded fallback prompt
        val semaphore = Semaphore(4)
        val parentDeezerRelated: Map<Long, List<String>> = coroutineScope {
          innerParents.map { parent ->
            async {
              semaphore.withPermit {
                if (parent.externalOnly || parent.id <= 0L) {
                  parent.id to emptyList()
                } else {
                  val names = runCatching {
                    api.getRelatedArtists(parent.id, limit = 16).data.map { it.name }
                  }.getOrDefault(emptyList())
                  parent.id to names
                }
              }
            }
          }.awaitAll().toMap()
        }

        val aiResearch = aiService.researchSecondOrder(
          centerArtistName = orbit.artist.name,
          totalFirstOrderCount = orbit.relatedArtists.size,
          innerParents = innerParents,
          parentDeezerRelated = parentDeezerRelated,
        )

        val excludedNames = buildSet {
          add(normalizeArtistKey(orbit.artist.name))
          orbit.relatedArtists.forEach { add(normalizeArtistKey(it.name)) }
        }
        val excludedIds = buildSet {
          add(orbit.artist.id)
          orbit.relatedArtists.forEach { add(it.id) }
        }

        val parentByKey = innerParents.associateBy { normalizeArtistKey(it.name) }

        fun findMatchingParent(viaName: String): Artist? {
          val key = normalizeArtistKey(viaName)
          parentByKey[key]?.let { return it }
          return innerParents.firstOrNull { parent ->
            val pKey = normalizeArtistKey(parent.name)
            pKey.contains(key) || key.contains(pKey)
          }
        }

        // Deduplicate & merge connections for valid 2nd-order discoveries
        data class MergedDiscovery(
          val displayName: String,
          val connections: MutableList<SecondOrderConnection> = mutableListOf(),
          val parents: LinkedHashMap<Long, Artist> = LinkedHashMap(),
        )

        val mergedByKey = LinkedHashMap<String, MergedDiscovery>()
        for (discovery in aiResearch.discoveries) {
          val key = normalizeArtistKey(discovery.name)
          if (key.isBlank() || key in excludedNames) continue

          val entry = mergedByKey.getOrPut(key) { MergedDiscovery(displayName = discovery.name) }
          for (conn in discovery.connections) {
            val matchedParent = findMatchingParent(conn.viaArtist) ?: continue
            entry.parents.putIfAbsent(matchedParent.id, matchedParent)
            val alreadyHasParent = entry.connections.any { it.viaArtistId == matchedParent.id }
            if (!alreadyHasParent) {
              entry.connections.add(
                SecondOrderConnection(
                  viaArtist = matchedParent.name,
                  viaArtistId = matchedParent.id,
                  relationship = conn.relationship,
                  source = conn.source,
                )
              )
            }
          }
          if (entry.connections.isEmpty()) {
            mergedByKey.remove(key)
          }
        }

        // Enrich up to 28 candidate names on Deezer with concurrency 8
        val candidateEntries = mergedByKey.values
          .sortedByDescending { it.connections.size }
          .take(28)

        val enrichedArtists = enrichArtistNamesOnDeezer(
          names = candidateEntries.map { it.displayName },
          maxLookup = 28,
        )

        val secondOrderList = candidateEntries.mapNotNull { item ->
          val key = normalizeArtistKey(item.displayName)
          val primaryConn = item.connections.firstOrNull()
          val baseArtist = enrichedArtists[key] ?: createExternalArtist(
            name = item.displayName,
            category = primaryConn?.relationship,
            source = primaryConn?.source,
          )
          if (baseArtist.id in excludedIds) return@mapNotNull null

          val decorated = baseArtist.copy(
            category = primaryConn?.relationship ?: baseArtist.category,
            source = primaryConn?.source ?: baseArtist.source,
          )
          val parentsList = item.parents.values.toList()
          SecondOrderArtist(
            artist = decorated,
            connectedVia = parentsList,
            connections = item.connections.toList(),
            isRecurring = item.connections.size >= 2,
          )
        }
          .distinctBy { it.artist.id }
          .sortedWith(
            compareByDescending<SecondOrderArtist> { it.connections.size }
              .thenByDescending { it.artist.fanCount }
          )
          .take(24)

        val recurring = secondOrderList.filter { it.isRecurring }
        val nonRecurring = secondOrderList.filterNot { it.isRecurring }
        val lineageGroups = innerParents.mapNotNull { parent ->
          val kids = nonRecurring.filter { d -> d.connectedVia.any { it.id == parent.id } }
          if (kids.isEmpty()) null else LineageGroup(parent = parent, discoveries = kids)
        }

        val result = SecondOrderOrbitData(
          centerArtistId = orbit.artist.id,
          innerParents = innerParents,
          secondOrderArtists = secondOrderList,
          recurringSecondOrder = recurring,
          lineageGroups = lineageGroups,
          expandedCount = innerParents.size,
          totalFirstOrderCount = orbit.relatedArtists.size,
          transparencyNote = aiResearch.transparencyNote,
          sources = aiResearch.sources,
        )
        synchronized(secondOrderCache) { secondOrderCache[orbit.artist.id] = result }
        RepoResult.Success(result)
      } catch (e: CancellationException) {
        throw e
      } catch (e: IOException) {
        Log.e(TAG, "Network error loading 2nd-order orbit", e)
        RepoResult.Error("Unable to expand 2nd-order network. Check your connection.")
      } catch (e: Exception) {
        Log.e(TAG, "Failed to load 2nd-order orbit for ${orbit.artist.name}", e)
        RepoResult.Error(e.localizedMessage ?: "Failed to load extended 2nd-order network.")
      }
    }

  /**
   * Call 1: First-Order Related Artists Research powered by Gemini AI + Search Grounding,
   * MusicBrainz relations/tags, and Deezer catalog enrichment.
   */
  private suspend fun fetchOrbitInternal(seedArtist: Artist): ArtistOrbitData = coroutineScope {
    // If pivoting to an external-only artist, try looking them up on Deezer first
    val resolvedSeed = if (seedArtist.externalOnly || seedArtist.id <= 0L) {
      lookupDeezerArtistByName(seedArtist.name) ?: seedArtist
    } else {
      seedArtist
    }

    val hasNumericDeezerId = !resolvedSeed.externalOnly && resolvedSeed.id > 0L

    val detailDeferred = async {
      if (hasNumericDeezerId) {
        runCatching { api.getArtist(resolvedSeed.id).toDomain() }.getOrDefault(resolvedSeed)
      } else {
        resolvedSeed
      }
    }
    val tracksDeferred = async {
      if (hasNumericDeezerId) {
        runCatching {
          api.getTopTracks(resolvedSeed.id, limit = 6).data.map { it.toDomain(resolvedSeed.name) }
        }.getOrDefault(emptyList())
      } else {
        emptyList()
      }
    }
    val deezerRelatedDeferred = async {
      if (hasNumericDeezerId) {
        runCatching {
          api.getRelatedArtists(resolvedSeed.id, limit = 20).data
            .map { it.toDomain(category = "Similar To", source = "Catalog") }
            .distinctBy { it.id }
            .filter { it.id != resolvedSeed.id }
        }.getOrDefault(emptyList())
      } else {
        emptyList()
      }
    }
    val musicBrainzDeferred = async {
      fetchMusicBrainzContext(resolvedSeed.name)
    }

    val resolvedArtist = detailDeferred.await()
    val topTracks = tracksDeferred.await()
    val deezerRelated = deezerRelatedDeferred.await()
    val mbContext = musicBrainzDeferred.await()

    // Execute Gemini Call 1 (Search Grounding -> Catalog-Grounded Fallback)
    val aiResearch = aiService.researchFirstOrder(
      artistName = resolvedArtist.name,
      deezerRelated = deezerRelated.map { it.name },
      mbMemberOf = mbContext.memberOf,
      mbAssociated = mbContext.associated,
      mbTags = mbContext.tags,
    )

    val seedKey = normalizeArtistKey(resolvedArtist.name)
    val deezerRelatedByKey = deezerRelated.associateBy { normalizeArtistKey(it.name) }

    // Ordered buckets per spec
    val rawAllMusicBuckets = listOf(
      Triple("similarTo", "Similar To", aiResearch.similarTo),
      Triple("influencedBy", "Influenced By", aiResearch.influencedBy),
      Triple("followers", "Followers", aiResearch.followers),
      Triple("associatedWith", "Associated With", aiResearch.associatedWith),
      Triple("memberOf", "Member Of", aiResearch.memberOf),
    )

    // Collect up to 32 unique names to resolve on Deezer (skip names already resolved from deezerRelated)
    val uniqueNamesToLookup = LinkedHashSet<String>()
    fun collectName(rawName: String) {
      val key = normalizeArtistKey(rawName)
      if (key.isBlank() || key == seedKey) return
      if (key !in deezerRelatedByKey && uniqueNamesToLookup.size < 32) {
        uniqueNamesToLookup.add(rawName)
      }
    }
    rawAllMusicBuckets.forEach { (_, _, names) -> names.forEach(::collectName) }
    aiResearch.lastFmSimilar.forEach(::collectName)

    val lookedUpByKey = enrichArtistNamesOnDeezer(
      names = uniqueNamesToLookup.toList(),
      maxLookup = 32,
    )

    fun resolveArtistCard(name: String, category: String, source: String): Artist? {
      val key = normalizeArtistKey(name)
      if (key.isBlank() || key == seedKey) return null
      val found = deezerRelatedByKey[key] ?: lookedUpByKey[key]
      if (found != null && found.id == resolvedArtist.id) return null
      return (found ?: createExternalArtist(name = name, category = category, source = source))
        .copy(category = category, source = source)
    }

    val allMusicCategoryGroups = rawAllMusicBuckets.mapNotNull { (key, heading, names) ->
      val groupArtists = names
        .mapNotNull { resolveArtistCard(it, category = heading, source = "AllMusic") }
        .distinctBy { normalizeArtistKey(it.name) }
      if (groupArtists.isEmpty()) null else AllMusicCategoryGroup(key, heading, groupArtists)
    }

    val lastFmSimilarArtists = aiResearch.lastFmSimilar
      .mapNotNull { resolveArtistCard(it, category = "Similar Artists", source = "Last.fm") }
      .distinctBy { normalizeArtistKey(it.name) }

    // Deduplicated prioritized relatedArtists: AllMusic categories in exact order, then Last.fm
    val seenKeys = HashSet<String>()
    val seenIds = HashSet<Long>()
    seenKeys.add(seedKey)
    seenIds.add(resolvedArtist.id)

    val prioritizedRelated = mutableListOf<Artist>()
    fun addUnique(artist: Artist) {
      val key = normalizeArtistKey(artist.name)
      if (key in seenKeys || artist.id in seenIds) return
      seenKeys.add(key)
      seenIds.add(artist.id)
      prioritizedRelated.add(artist)
    }

    allMusicCategoryGroups.forEach { group -> group.artists.forEach(::addUnique) }
    lastFmSimilarArtists.forEach(::addUnique)

    // Add catalog links alongside verified grounding sources if no web grounding sources came back
    val combinedSources = buildList {
      addAll(aiResearch.sources)
      if (isEmpty()) {
        resolvedArtist.link?.takeIf { it.startsWith("https://") }?.let { link ->
          add(ResearchSource(uri = link, title = "${resolvedArtist.name} on Deezer", domainLabel = "Deezer"))
        }
        mbContext.mbid?.let { mbid ->
          add(
            ResearchSource(
              uri = "https://musicbrainz.org/artist/$mbid",
              title = "${resolvedArtist.name} on MusicBrainz",
              domainLabel = "MusicBrainz",
            )
          )
        }
      }
    }

    val researchSummary = OrbitResearchSummary(
      primarySource = aiResearch.primarySource,
      allMusicCategories = allMusicCategoryGroups,
      lastFmSimilar = lastFmSimilarArtists,
      lastFmTags = aiResearch.lastFmTags,
      sideProjectNotes = aiResearch.sideProjectNotes,
      transparencyNote = aiResearch.transparencyNote,
      sources = combinedSources,
    )

    val orbit = ArtistOrbitData(
      artist = resolvedArtist,
      relatedArtists = prioritizedRelated,
      topTracks = topTracks,
      research = researchSummary,
    )
    synchronized(orbitCache) {
      orbitCache[resolvedArtist.id] = orbit
      if (seedArtist.id != resolvedArtist.id) {
        orbitCache[seedArtist.id] = orbit
      }
    }
    orbit
  }

  private fun selectPrioritizedInnerParents(
    relatedArtists: List<Artist>,
    maxCount: Int,
  ): List<Artist> {
    fun priorityRank(category: String?): Int = when (category?.lowercase(Locale.US)) {
      "similar to" -> 0
      "influenced by" -> 1
      "followers" -> 2
      "similar artists", "similar artists (via last.fm)" -> 3
      "associated with" -> 4
      "member of" -> 5
      else -> 3
    }
    return relatedArtists
      .withIndex()
      .sortedWith(compareBy<IndexedValue<Artist>> { priorityRank(it.value.category) }.thenBy { it.index })
      .map { it.value }
      .take(maxCount)
  }

  private suspend fun enrichArtistNamesOnDeezer(
    names: List<String>,
    maxLookup: Int,
  ): Map<String, Artist> = coroutineScope {
    val semaphore = Semaphore(8)
    names.take(maxLookup).map { name ->
      async {
        semaphore.withPermit {
          val key = normalizeArtistKey(name)
          val artist = lookupDeezerArtistByName(name)
          key to artist
        }
      }
    }.awaitAll()
      .mapNotNull { (key, artist) -> if (artist != null) key to artist else null }
      .toMap()
  }

  private suspend fun lookupDeezerArtistByName(name: String): Artist? {
    val key = normalizeArtistKey(name)
    if (key.isBlank()) return null
    synchronized(deezerArtistLookupCache) {
      if (deezerArtistLookupCache.containsKey(key)) {
        return deezerArtistLookupCache[key]
      }
    }
    val found = runCatching {
      val results = api.searchArtists(query = name, limit = 5).data.map { it.toDomain() }
      results.firstOrNull { normalizeArtistKey(it.name) == key }
        ?: results.firstOrNull {
          val rKey = normalizeArtistKey(it.name)
          rKey.startsWith(key) || key.startsWith(rKey)
        }
    }.getOrNull()

    synchronized(deezerArtistLookupCache) {
      deezerArtistLookupCache[key] = found
    }
    return found
  }

  private suspend fun fetchMusicBrainzContext(artistName: String): MusicBrainzCatalogContext {
    return runCatching {
      val escaped = artistName.replace("\"", "")
      val search = musicBrainzApi.searchArtist(query = "artist:\"$escaped\"", limit = 4)
      val best = search.artists.firstOrNull { it.name.equals(artistName, ignoreCase = true) }
        ?: search.artists.firstOrNull()
        ?: return@runCatching MusicBrainzCatalogContext()

      val detail = musicBrainzApi.getArtistDetail(
        mbid = best.id,
        inc = "artist-rels+genres+tags",
      )

      val memberOf = LinkedHashSet<String>()
      val associated = LinkedHashSet<String>()

      detail.relations.orEmpty().forEach { rel ->
        val relArtistName = rel.artist?.name?.trim().orEmpty()
        if (relArtistName.isBlank() || relArtistName.equals(artistName, ignoreCase = true)) return@forEach
        val relType = rel.type?.lowercase(Locale.US).orEmpty()
        when {
          relType.contains("member of band") -> memberOf.add(relArtistName)
          relType.contains("collaboration") ||
            relType.contains("supporting") ||
            relType.contains("founder") ||
            relType.contains("subgroup") ||
            relType.contains("is person") -> associated.add(relArtistName)
        }
      }

      val tags = buildList {
        detail.genres.orEmpty().sortedByDescending { it.count }.take(6).forEach { add(it.name) }
        detail.tags.orEmpty().sortedByDescending { it.count }.take(8).forEach { tag ->
          if (none { it.equals(tag.name, ignoreCase = true) }) add(tag.name)
        }
      }.take(10)

      MusicBrainzCatalogContext(
        memberOf = memberOf.take(12),
        associated = associated.take(12),
        tags = tags,
        mbid = best.id,
      )
    }.getOrDefault(MusicBrainzCatalogContext())
  }

  companion object {
    private const val BASE_URL = "https://api.deezer.com/"

    fun <K, V> createBoundedCache(maxSize: Int): LinkedHashMap<K, V> {
      return object : LinkedHashMap<K, V>(maxSize + 1, 0.75f, false) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
          return size > maxSize
        }
      }
    }

    fun createDefaultApi(): DeezerApiService {
      val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

      val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

      return Retrofit.Builder()
        .baseUrl(BASE_URL)
        .client(client)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(DeezerApiService::class.java)
    }
  }
}
