package com.example.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioPlaybackState
import com.example.audio.TrackPreviewPlayer
import com.example.data.Artist
import com.example.data.ArtistOrbitData
import com.example.data.ArtistProfile
import com.example.data.ArtistProfileRepository
import com.example.data.ArtistRepository
import com.example.data.RepoResult
import com.example.data.SecondOrderOrbitData
import com.example.data.Track
import com.example.data.YtmPlaylistBuilderRepository
import com.example.data.YtmPlaylistEntry
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

enum class ExploreViewMode {
  CARDS,
  ORBIT_MAP,
}

enum class OrbitDepthMode {
  SIMPLE_FIRST_ORDER,
  EXTENDED_SECOND_ORDER,
}

sealed interface OrbitScreenState {
  data object Home : OrbitScreenState
  data class Loading(val targetName: String, val isSearch: Boolean) : OrbitScreenState
  data class Loaded(
    val orbit: ArtistOrbitData,
    val alternateMatches: List<Artist> = emptyList(),
  ) : OrbitScreenState
  data class EmptySearch(val query: String) : OrbitScreenState
  data class Error(val message: String) : OrbitScreenState
}

sealed interface ArtistProfileSheetState {
  data object Closed : ArtistProfileSheetState
  data class Loading(val artist: Artist) : ArtistProfileSheetState
  data class Loaded(val profile: ArtistProfile) : ArtistProfileSheetState
  data class Error(val artist: Artist, val message: String) : ArtistProfileSheetState
}

data class RecentExploration(
  val id: Long? = null,
  val name: String,
  val imageUrl: String? = null,
  val fanCount: Int = 0,
)

data class YtmPlaylistSheetState(
  val isOpen: Boolean = false,
  val playlistTitle: String = "",
  val seedArtistName: String = "",
  val includesSecondOrder: Boolean = false,
  val isBuildingTracks: Boolean = false,
  val isPreparingLaunch: Boolean = false,
  val resolvedPlaylistUrl: String? = null,
  val entries: List<YtmPlaylistEntry> = emptyList(),
  val resolvedCount: Int = 0,
  val totalCount: Int = 0,
  val errorMessage: String? = null,
  val shuffleOffset: Int = 0,
) {
  val selectedEntries: List<YtmPlaylistEntry>
    get() = entries.filter { it.isSelected }

  val matchedSelectedCount: Int
    get() = entries.count { it.isSelected && it.videoId != null }

  val isStillResolving: Boolean
    get() = isBuildingTracks || entries.any { it.isResolving }
}

data class BandOrbitUiState(
  val query: String = "",
  val viewMode: ExploreViewMode = ExploreViewMode.CARDS,
  val depthMode: OrbitDepthMode = OrbitDepthMode.SIMPLE_FIRST_ORDER,
  val secondOrderData: SecondOrderOrbitData? = null,
  val isLoadingSecondOrder: Boolean = false,
  val secondOrderError: String? = null,
  val relatedFilter: String = "",
  val screenState: OrbitScreenState = OrbitScreenState.Home,
  val trail: List<Artist> = emptyList(),
  val selectedOrbitNode: Artist? = null,
  val recentExplorations: List<RecentExploration> = emptyList(),
  val profileSheet: ArtistProfileSheetState = ArtistProfileSheetState.Closed,
  val ytmPlaylistSheet: YtmPlaylistSheetState = YtmPlaylistSheetState(),
)

private const val PREFS_NAME = "bandorbit_prefs"
private const val KEY_RECENT_EXPLORATIONS = "recent_explorations_v1"
private const val MAX_RECENT_EXPLORATIONS = 24

class BandOrbitViewModel(application: Application) : AndroidViewModel(application) {
  private val repository: ArtistRepository = ArtistRepository()
  private val profileRepository: ArtistProfileRepository = ArtistProfileRepository()
  private val playlistRepository: YtmPlaylistBuilderRepository = YtmPlaylistBuilderRepository()
  private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private val _uiState = MutableStateFlow(
    BandOrbitUiState(recentExplorations = loadSavedRecentExplorations())
  )
  val uiState: StateFlow<BandOrbitUiState> = _uiState.asStateFlow()

  private val previewPlayer = TrackPreviewPlayer(viewModelScope)
  val audioState: StateFlow<AudioPlaybackState> = previewPlayer.state

  private var activeJob: Job? = null
  private var secondOrderJob: Job? = null
  private var profileJob: Job? = null
  private var playlistJob: Job? = null
  private var lastRetryBlock: (() -> Unit)? = null

  private fun loadSavedRecentExplorations(): List<RecentExploration> {
    val raw = prefs.getString(KEY_RECENT_EXPLORATIONS, null) ?: return emptyList()
    return runCatching {
      val arr = JSONArray(raw)
      buildList {
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val name = obj.optString("name").trim()
          if (name.isEmpty()) continue
          val idVal = if (obj.has("id") && !obj.isNull("id")) obj.optLong("id") else null
          val imageUrl = obj.optString("imageUrl").takeIf { it.startsWith("https://") }
          val fanCount = obj.optInt("fanCount", 0)
          add(RecentExploration(id = idVal, name = name, imageUrl = imageUrl, fanCount = fanCount))
        }
      }.take(MAX_RECENT_EXPLORATIONS)
    }.getOrDefault(emptyList())
  }

  private fun persistRecentExplorations(items: List<RecentExploration>) {
    val arr = JSONArray()
    items.take(MAX_RECENT_EXPLORATIONS).forEach { item ->
      val obj = JSONObject()
      if (item.id != null) obj.put("id", item.id)
      obj.put("name", item.name)
      if (item.imageUrl != null) obj.put("imageUrl", item.imageUrl)
      obj.put("fanCount", item.fanCount)
      arr.put(obj)
    }
    prefs.edit().putString(KEY_RECENT_EXPLORATIONS, arr.toString()).apply()
  }

  private fun recordRecentExploration(entry: RecentExploration) {
    val trimmedName = entry.name.trim()
    if (trimmedName.isEmpty()) return
    val normalized = entry.copy(name = trimmedName)
    val updated = (listOf(normalized) + _uiState.value.recentExplorations.filterNot { existing ->
      (normalized.id != null && existing.id == normalized.id) ||
        existing.name.equals(trimmedName, ignoreCase = true)
    }).take(MAX_RECENT_EXPLORATIONS)
    _uiState.update { it.copy(recentExplorations = updated) }
    persistRecentExplorations(updated)
  }

  fun removeRecentExploration(entry: RecentExploration) {
    val updated = _uiState.value.recentExplorations.filterNot { existing ->
      (entry.id != null && existing.id == entry.id) ||
        existing.name.equals(entry.name, ignoreCase = true)
    }
    _uiState.update { it.copy(recentExplorations = updated) }
    persistRecentExplorations(updated)
  }

  fun clearRecentExplorations() {
    _uiState.update { it.copy(recentExplorations = emptyList()) }
    prefs.edit().remove(KEY_RECENT_EXPLORATIONS).apply()
  }

  fun openRecentExploration(entry: RecentExploration) {
    if (entry.id != null) {
      exploreArtist(
        Artist(
          id = entry.id,
          name = entry.name,
          imageUrl = entry.imageUrl,
          heroImageUrl = entry.imageUrl,
          fanCount = entry.fanCount,
          albumCount = 0,
          link = null,
        )
      )
    } else {
      searchBand(entry.name)
    }
  }

  fun onQueryChange(newQuery: String) {
    _uiState.update { it.copy(query = newQuery) }
  }

  fun onClearQuery() {
    _uiState.update { it.copy(query = "") }
  }

  fun onRelatedFilterChange(filter: String) {
    _uiState.update { it.copy(relatedFilter = filter) }
  }

  fun onViewModeChange(mode: ExploreViewMode) {
    _uiState.update { it.copy(viewMode = mode, selectedOrbitNode = null) }
  }

  fun onDepthModeChange(mode: OrbitDepthMode) {
    _uiState.update {
      it.copy(
        depthMode = mode,
        selectedOrbitNode = null,
        secondOrderError = null,
      )
    }
    if (mode == OrbitDepthMode.EXTENDED_SECOND_ORDER) {
      val loaded = _uiState.value.screenState as? OrbitScreenState.Loaded
      if (loaded != null) {
        ensureSecondOrderLoaded(loaded.orbit)
      }
    }
  }

  private fun ensureSecondOrderLoaded(orbit: ArtistOrbitData) {
    val existing = _uiState.value.secondOrderData
    if (existing != null && existing.centerArtistId == orbit.artist.id) {
      return
    }
    secondOrderJob?.cancel()
    _uiState.update {
      it.copy(
        isLoadingSecondOrder = true,
        secondOrderError = null,
        secondOrderData = null,
      )
    }
    secondOrderJob = viewModelScope.launch {
      when (val result = repository.loadSecondOrderOrbit(orbit)) {
        is RepoResult.Success -> {
          _uiState.update { state ->
            val currentLoadedId = (state.screenState as? OrbitScreenState.Loaded)?.orbit?.artist?.id
            if (currentLoadedId == orbit.artist.id) {
              state.copy(
                secondOrderData = result.value,
                isLoadingSecondOrder = false,
                secondOrderError = null,
              )
            } else {
              state.copy(isLoadingSecondOrder = false)
            }
          }
        }
        is RepoResult.Error -> {
          _uiState.update {
            it.copy(
              isLoadingSecondOrder = false,
              secondOrderError = result.message,
            )
          }
        }
      }
    }
  }

  fun onSelectOrbitNode(artist: Artist?) {
    _uiState.update { it.copy(selectedOrbitNode = artist) }
  }

  fun searchBand(bandName: String = _uiState.value.query) {
    val trimmed = bandName.trim()
    if (trimmed.isEmpty()) return

    activeJob?.cancel()
    secondOrderJob?.cancel()
    lastRetryBlock = { searchBand(trimmed) }

    _uiState.update { state ->
      state.copy(
        query = trimmed,
        relatedFilter = "",
        selectedOrbitNode = null,
        secondOrderData = null,
        isLoadingSecondOrder = false,
        secondOrderError = null,
        profileSheet = ArtistProfileSheetState.Closed,
        ytmPlaylistSheet = YtmPlaylistSheetState(),
        screenState = OrbitScreenState.Loading(targetName = trimmed, isSearch = true),
      )
    }

    activeJob = viewModelScope.launch {
      when (val result = repository.searchAndLoadRelated(trimmed)) {
        is RepoResult.Success -> {
          val payload = result.value
          if (payload == null) {
            _uiState.update {
              it.copy(
                screenState = OrbitScreenState.EmptySearch(trimmed),
                trail = emptyList(),
              )
            }
          } else {
            val loadedArtist = payload.primaryOrbit.artist
            recordRecentExploration(
              RecentExploration(
                id = loadedArtist.id,
                name = loadedArtist.name,
                imageUrl = loadedArtist.imageUrl,
                fanCount = loadedArtist.fanCount,
              )
            )
            _uiState.update {
              it.copy(
                query = loadedArtist.name,
                trail = listOf(loadedArtist),
                selectedOrbitNode = null,
                screenState = OrbitScreenState.Loaded(
                  orbit = payload.primaryOrbit,
                  alternateMatches = payload.alternateMatches,
                ),
              )
            }
            if (_uiState.value.depthMode == OrbitDepthMode.EXTENDED_SECOND_ORDER) {
              ensureSecondOrderLoaded(payload.primaryOrbit)
            }
          }
        }
        is RepoResult.Error -> {
          _uiState.update {
            it.copy(screenState = OrbitScreenState.Error(result.message))
          }
        }
      }
    }
  }

  fun exploreArtist(artist: Artist, replaceCurrentInTrail: Boolean = false) {
    activeJob?.cancel()
    secondOrderJob?.cancel()
    lastRetryBlock = { exploreArtist(artist, replaceCurrentInTrail) }

    val previousAlternates = if (replaceCurrentInTrail) {
      (_uiState.value.screenState as? OrbitScreenState.Loaded)?.alternateMatches.orEmpty()
    } else {
      emptyList()
    }

    _uiState.update {
      it.copy(
        query = artist.name,
        relatedFilter = "",
        selectedOrbitNode = null,
        secondOrderData = null,
        isLoadingSecondOrder = false,
        secondOrderError = null,
        profileSheet = ArtistProfileSheetState.Closed,
        ytmPlaylistSheet = YtmPlaylistSheetState(),
        screenState = OrbitScreenState.Loading(targetName = artist.name, isSearch = false),
      )
    }

    activeJob = viewModelScope.launch {
      when (val result = repository.loadArtistOrbit(artist)) {
        is RepoResult.Success -> {
          val orbit = result.value
          recordRecentExploration(
            RecentExploration(
              id = orbit.artist.id,
              name = orbit.artist.name,
              imageUrl = orbit.artist.imageUrl,
              fanCount = orbit.artist.fanCount,
            )
          )
          _uiState.update { state ->
            val updatedTrail = when {
              replaceCurrentInTrail && state.trail.isNotEmpty() -> {
                state.trail.dropLast(1) + orbit.artist
              }
              else -> {
                val existingIdx = state.trail.indexOfFirst { it.id == orbit.artist.id }
                if (existingIdx >= 0) {
                  state.trail.take(existingIdx + 1)
                } else {
                  state.trail + orbit.artist
                }
              }
            }
            val updatedAlternates = if (replaceCurrentInTrail) {
              val prevLoaded = state.trail.lastOrNull()
              (previousAlternates.filter { it.id != orbit.artist.id } +
                listOfNotNull(prevLoaded?.takeIf { it.id != orbit.artist.id })).distinctBy { it.id }
            } else {
              emptyList()
            }
            state.copy(
              query = orbit.artist.name,
              trail = updatedTrail,
              selectedOrbitNode = null,
              screenState = OrbitScreenState.Loaded(
                orbit = orbit,
                alternateMatches = updatedAlternates,
              ),
            )
          }
          if (_uiState.value.depthMode == OrbitDepthMode.EXTENDED_SECOND_ORDER) {
            ensureSecondOrderLoaded(orbit)
          }
        }
        is RepoResult.Error -> {
          _uiState.update {
            it.copy(screenState = OrbitScreenState.Error(result.message))
          }
        }
      }
    }
  }

  // --- Artist Brief Profile (Genres, Moods, Styles) ---

  fun openArtistProfile(artist: Artist) {
    profileJob?.cancel()
    _uiState.update { it.copy(profileSheet = ArtistProfileSheetState.Loading(artist)) }

    val knownTracks = (_uiState.value.screenState as? OrbitScreenState.Loaded)
      ?.orbit
      ?.takeIf { it.artist.id == artist.id }
      ?.topTracks
      .orEmpty()

    profileJob = viewModelScope.launch {
      when (val result = profileRepository.loadArtistProfile(artist, knownTracks)) {
        is RepoResult.Success -> {
          _uiState.update { it.copy(profileSheet = ArtistProfileSheetState.Loaded(result.value)) }
        }
        is RepoResult.Error -> {
          _uiState.update {
            it.copy(profileSheet = ArtistProfileSheetState.Error(artist, result.message))
          }
        }
      }
    }
  }

  fun closeArtistProfile() {
    profileJob?.cancel()
    _uiState.update { it.copy(profileSheet = ArtistProfileSheetState.Closed) }
  }

  // --- YouTube Music Playlist Builder ---

  fun openYtmPlaylistBuilder(shuffleOffset: Int = 0) {
    val currentState = _uiState.value
    val loaded = currentState.screenState as? OrbitScreenState.Loaded ?: return
    val orbit = loaded.orbit
    val isExtendedMode = currentState.depthMode == OrbitDepthMode.EXTENDED_SECOND_ORDER

    playlistJob?.cancel()
    val defaultTitle = if (isExtendedMode) {
      "${orbit.artist.name} · Extended Orbit Mix"
    } else {
      "${orbit.artist.name} & Related Artists"
    }

    _uiState.update {
      val keepTitle = it.ytmPlaylistSheet.playlistTitle.isNotBlank() &&
        it.ytmPlaylistSheet.seedArtistName == orbit.artist.name &&
        it.ytmPlaylistSheet.includesSecondOrder == isExtendedMode
      it.copy(
        ytmPlaylistSheet = YtmPlaylistSheetState(
          isOpen = true,
          playlistTitle = if (keepTitle) it.ytmPlaylistSheet.playlistTitle else defaultTitle,
          seedArtistName = orbit.artist.name,
          includesSecondOrder = isExtendedMode,
          isBuildingTracks = true,
          entries = emptyList(),
          resolvedCount = 0,
          totalCount = 0,
          errorMessage = null,
          shuffleOffset = shuffleOffset,
        )
      )
    }

    playlistJob = viewModelScope.launch {
      try {
        // When in Extended mode, include 2nd-order artists (fetching them on-demand if not ready yet)
        val secondOrderArtists: List<Artist> = if (isExtendedMode) {
          val cached = _uiState.value.secondOrderData?.takeIf { it.centerArtistId == orbit.artist.id }
          val resolvedSecond = if (cached != null) {
            cached
          } else {
            when (val res = repository.loadSecondOrderOrbit(orbit)) {
              is RepoResult.Success -> {
                _uiState.update { state ->
                  val activeId = (state.screenState as? OrbitScreenState.Loaded)?.orbit?.artist?.id
                  if (activeId == orbit.artist.id) {
                    state.copy(
                      secondOrderData = res.value,
                      isLoadingSecondOrder = false,
                      secondOrderError = null,
                    )
                  } else state
                }
                res.value
              }
              is RepoResult.Error -> null
            }
          }
          resolvedSecond?.secondOrderArtists?.map { it.artist }.orEmpty()
        } else {
          emptyList()
        }

        val seedEntries = playlistRepository.buildSeedTracklist(
          orbit = orbit,
          secondOrderArtists = secondOrderArtists,
          relatedOffset = shuffleOffset,
          targetCount = YtmPlaylistBuilderRepository.TARGET_TRACK_COUNT,
        )
        if (seedEntries.isEmpty()) {
          _uiState.update {
            it.copy(
              ytmPlaylistSheet = it.ytmPlaylistSheet.copy(
                isBuildingTracks = false,
                errorMessage = "No tracks were found for ${orbit.artist.name} and related artists.",
              )
            )
          }
          return@launch
        }

        _uiState.update {
          it.copy(
            ytmPlaylistSheet = it.ytmPlaylistSheet.copy(
              isBuildingTracks = false,
              entries = seedEntries,
              resolvedCount = 0,
              totalCount = seedEntries.size,
            )
          )
        }

        // Concurrently match tracks to real YouTube Music video IDs
        val semaphore = Semaphore(6)
        coroutineScope {
          seedEntries.map { entry ->
            async {
              semaphore.withPermit {
                val videoId = playlistRepository.resolveYouTubeVideoId(entry.track)
                _uiState.update { state ->
                  val updatedList = state.ytmPlaylistSheet.entries.map { existing ->
                    if (existing.track.id == entry.track.id) {
                      existing.copy(videoId = videoId, isResolving = false)
                    } else {
                      existing
                    }
                  }
                  val doneCount = updatedList.count { !it.isResolving }
                  state.copy(
                    ytmPlaylistSheet = state.ytmPlaylistSheet.copy(
                      entries = updatedList,
                      resolvedCount = doneCount,
                    )
                  )
                }
              }
            }
          }.awaitAll()
        }

        // Pre-resolve native music.youtube.com playlist URL (with TLGG list ID)
        val currentSheet = _uiState.value.ytmPlaylistSheet
        val resolvedUrl = playlistRepository.resolveYouTubeMusicPlaylistUrl(
          entries = currentSheet.entries,
          fallbackArtistName = currentSheet.seedArtistName,
        )
        _uiState.update { state ->
          state.copy(
            ytmPlaylistSheet = state.ytmPlaylistSheet.copy(resolvedPlaylistUrl = resolvedUrl)
          )
        }
      } catch (e: Exception) {
        _uiState.update {
          it.copy(
            ytmPlaylistSheet = it.ytmPlaylistSheet.copy(
              isBuildingTracks = false,
              errorMessage = e.localizedMessage ?: "Failed to build playlist.",
            )
          )
        }
      }
    }
  }

  fun onPlaylistTitleChange(title: String) {
    _uiState.update {
      it.copy(ytmPlaylistSheet = it.ytmPlaylistSheet.copy(playlistTitle = title))
    }
  }

  fun togglePlaylistEntry(trackId: Long) {
    _uiState.update { state ->
      val updated = state.ytmPlaylistSheet.entries.map { entry ->
        if (entry.track.id == trackId) entry.copy(isSelected = !entry.isSelected) else entry
      }
      state.copy(
        ytmPlaylistSheet = state.ytmPlaylistSheet.copy(
          entries = updated,
          resolvedPlaylistUrl = null, // Invalidate cached TLGG list when selection changes
        )
      )
    }
  }

  fun prepareAndLaunchYtmPlaylist(onUrlReady: (String) -> Unit) {
    val sheet = _uiState.value.ytmPlaylistSheet
    val cachedUrl = sheet.resolvedPlaylistUrl
    if (cachedUrl != null && !sheet.isStillResolving) {
      onUrlReady(cachedUrl)
      return
    }

    viewModelScope.launch {
      _uiState.update {
        it.copy(ytmPlaylistSheet = it.ytmPlaylistSheet.copy(isPreparingLaunch = true))
      }
      val latest = _uiState.value.ytmPlaylistSheet
      val url = playlistRepository.resolveYouTubeMusicPlaylistUrl(
        entries = latest.entries,
        fallbackArtistName = latest.seedArtistName,
      )
      _uiState.update {
        it.copy(
          ytmPlaylistSheet = it.ytmPlaylistSheet.copy(
            isPreparingLaunch = false,
            resolvedPlaylistUrl = url,
          )
        )
      }
      onUrlReady(url)
    }
  }

  fun shuffleYtmPlaylist() {
    val nextOffset = _uiState.value.ytmPlaylistSheet.shuffleOffset + 7
    openYtmPlaylistBuilder(shuffleOffset = nextOffset)
  }

  fun closeYtmPlaylistBuilder() {
    playlistJob?.cancel()
    _uiState.update {
      it.copy(ytmPlaylistSheet = it.ytmPlaylistSheet.copy(isOpen = false))
    }
  }

  // --- Navigation & Audio ---

  fun jumpToTrailIndex(index: Int) {
    val currentTrail = _uiState.value.trail
    if (index !in currentTrail.indices) return
    val targetArtist = currentTrail[index]
    if (index == currentTrail.lastIndex && _uiState.value.screenState is OrbitScreenState.Loaded) {
      return
    }
    exploreArtist(targetArtist)
  }

  fun stepBack(): Boolean {
    val state = _uiState.value
    if (state.ytmPlaylistSheet.isOpen) {
      closeYtmPlaylistBuilder()
      return true
    }
    if (state.profileSheet !is ArtistProfileSheetState.Closed) {
      closeArtistProfile()
      return true
    }
    if (state.trail.size > 1) {
      jumpToTrailIndex(state.trail.lastIndex - 1)
      return true
    }
    if (state.screenState !is OrbitScreenState.Home) {
      returnHome()
      return true
    }
    return false
  }

  fun returnHome() {
    activeJob?.cancel()
    secondOrderJob?.cancel()
    profileJob?.cancel()
    playlistJob?.cancel()
    _uiState.update {
      it.copy(
        query = "",
        relatedFilter = "",
        trail = emptyList(),
        selectedOrbitNode = null,
        secondOrderData = null,
        isLoadingSecondOrder = false,
        secondOrderError = null,
        profileSheet = ArtistProfileSheetState.Closed,
        ytmPlaylistSheet = YtmPlaylistSheetState(),
        screenState = OrbitScreenState.Home,
      )
    }
  }

  fun retryLastAction() {
    lastRetryBlock?.invoke()
  }

  fun toggleTrackPreview(track: Track) {
    previewPlayer.togglePlay(track)
  }

  fun stopTrackPreview() {
    previewPlayer.stop()
  }

  override fun onCleared() {
    super.onCleared()
    previewPlayer.release()
  }
}
