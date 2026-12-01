package com.example.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit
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

sealed interface RepoResult<out T> {
  data class Success<T>(val value: T) : RepoResult<T>
  data class Error(val message: String) : RepoResult<Nothing>
}

data class BandSearchPayload(
  val primaryOrbit: ArtistOrbitData,
  val alternateMatches: List<Artist>,
)

class ArtistRepository(
  private val api: DeezerApiService = createDefaultApi(),
) {
  private val orbitCache = LinkedHashMap<Long, ArtistOrbitData>()
  private val secondOrderCache = LinkedHashMap<Long, SecondOrderOrbitData>()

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

        // Prefer exact case-insensitive name match; otherwise pick the highest-fan top result.
        val exactMatch = candidates.firstOrNull { it.name.equals(cleanQuery, ignoreCase = true) }
        val primary = exactMatch ?: candidates.first()
        val alternates = candidates.filter { it.id != primary.id }.take(5)

        val orbit = fetchOrbitInternal(primary)
        RepoResult.Success(
          BandSearchPayload(
            primaryOrbit = orbit,
            alternateMatches = alternates,
          )
        )
      } catch (e: IOException) {
        RepoResult.Error("Unable to reach the music catalog. Check your internet connection.")
      } catch (e: HttpException) {
        RepoResult.Error("Music catalog returned an error (HTTP ${e.code()}). Please try again.")
      } catch (e: Exception) {
        RepoResult.Error(e.localizedMessage ?: "Something went wrong while searching.")
      }
    }

  suspend fun loadArtistOrbit(artist: Artist): RepoResult<ArtistOrbitData> =
    withContext(Dispatchers.IO) {
      orbitCache[artist.id]?.let { cached ->
        return@withContext RepoResult.Success(cached)
      }
      try {
        val orbit = fetchOrbitInternal(artist)
        RepoResult.Success(orbit)
      } catch (e: IOException) {
        RepoResult.Error("Unable to load related artists for ${artist.name}. Check your connection.")
      } catch (e: HttpException) {
        RepoResult.Error("Could not load ${artist.name} (HTTP ${e.code()}).")
      } catch (e: Exception) {
        RepoResult.Error(e.localizedMessage ?: "Failed to load ${artist.name}.")
      }
    }

  /**
   * Builds a 2nd-order extended related-artists graph by fetching related artists for the top 6
   * direct (1st-order) neighbors and tracking which 1st-order parent(s) connect to each discovery.
   */
  suspend fun loadSecondOrderOrbit(orbit: ArtistOrbitData): RepoResult<SecondOrderOrbitData> =
    withContext(Dispatchers.IO) {
      secondOrderCache[orbit.artist.id]?.let { cached ->
        return@withContext RepoResult.Success(cached)
      }

      val innerParents = orbit.relatedArtists.take(6)
      if (innerParents.isEmpty()) {
        val empty = SecondOrderOrbitData(
          centerArtistId = orbit.artist.id,
          innerParents = emptyList(),
          secondOrderArtists = emptyList(),
        )
        return@withContext RepoResult.Success(empty)
      }

      try {
        val excludedIds = buildSet {
          add(orbit.artist.id)
          orbit.relatedArtists.forEach { add(it.id) }
        }

        val semaphore = Semaphore(4)
        val parentRelations: List<Pair<Artist, List<Artist>>> = coroutineScope {
          innerParents.map { parent ->
            async {
              semaphore.withPermit {
                val children = runCatching {
                  api.getRelatedArtists(parent.id, limit = 12).data
                    .map { it.toDomain() }
                    .distinctBy { it.id }
                    .filter { it.id !in excludedIds }
                }.getOrDefault(emptyList())
                parent to children
              }
            }
          }.awaitAll()
        }

        // Aggregate 2nd-order discoveries and preserve every 1st-order parent linking to them
        val artistById = LinkedHashMap<Long, Artist>()
        val parentsByChildId = LinkedHashMap<Long, MutableList<Artist>>()

        parentRelations.forEach { (parent, children) ->
          children.forEach { child ->
            artistById.putIfAbsent(child.id, child)
            val list = parentsByChildId.getOrPut(child.id) { mutableListOf() }
            if (list.none { it.id == parent.id }) {
              list.add(parent)
            }
          }
        }

        // Sort so multi-parent bridge artists appear first, then by fan count
        val secondOrderList = artistById.values
          .map { child ->
            SecondOrderArtist(
              artist = child,
              connectedVia = parentsByChildId[child.id].orEmpty(),
            )
          }
          .sortedWith(
            compareByDescending<SecondOrderArtist> { it.connectedVia.size }
              .thenByDescending { it.artist.fanCount }
          )
          .take(24)

        val result = SecondOrderOrbitData(
          centerArtistId = orbit.artist.id,
          innerParents = innerParents,
          secondOrderArtists = secondOrderList,
        )
        secondOrderCache[orbit.artist.id] = result
        RepoResult.Success(result)
      } catch (e: IOException) {
        RepoResult.Error("Unable to expand 2nd-order network. Check your connection.")
      } catch (e: Exception) {
        RepoResult.Error(e.localizedMessage ?: "Failed to load extended network.")
      }
    }

  private suspend fun fetchOrbitInternal(seedArtist: Artist): ArtistOrbitData = coroutineScope {
    val detailDeferred = async {
      runCatching { api.getArtist(seedArtist.id).toDomain() }.getOrDefault(seedArtist)
    }
    val relatedDeferred = async {
      api.getRelatedArtists(seedArtist.id, limit = 24).data
        .map { it.toDomain() }
        .distinctBy { it.id }
        .filter { it.id != seedArtist.id }
    }
    val tracksDeferred = async {
      runCatching {
        api.getTopTracks(seedArtist.id, limit = 6).data.map { it.toDomain(seedArtist.name) }
      }.getOrDefault(emptyList())
    }

    val resolvedArtist = detailDeferred.await()
    val relatedArtists = relatedDeferred.await()
    val topTracks = tracksDeferred.await()

    val orbit = ArtistOrbitData(
      artist = resolvedArtist,
      relatedArtists = relatedArtists,
      topTracks = topTracks,
    )
    orbitCache[resolvedArtist.id] = orbit
    orbit
  }

  companion object {
    private const val BASE_URL = "https://api.deezer.com/"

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
