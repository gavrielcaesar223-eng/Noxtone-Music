package com.example.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firestore.DeviceConnectRepository
import com.example.data.firestore.LibraryRepository
import com.example.data.firestore.PagedResult
import com.example.data.model.AppTab
import com.example.data.model.BrowseCategory
import com.example.data.model.DeviceConnectUiState
import com.example.data.model.MoodShelfItem
import com.example.data.model.PairedDeviceDoc
import com.example.data.model.PlayerState
import com.example.data.model.PlaylistDoc
import com.example.data.model.SubscriptionDoc
import com.example.data.model.Track
import com.example.data.model.UiState
import com.example.data.model.sanitizeFirestoreId
import com.example.data.player.AudioOutputMonitor
import com.example.data.player.SharedPlaybackEngine
import com.example.data.remote.CatalogRepository
import com.example.data.remote.HomeFeedData
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class ArtistDetailState(
  val artistId: String,
  val artistName: String,
  val genre: String = "",
  val artworkUrl: String = "",
  val songs: List<Track> = emptyList(),
  val videos: List<Track> = emptyList(),
  val isLoading: Boolean = true,
)

data class SearchUiState(
  val query: String = "",
  val filter: String = "All", // All, Songs, Videos
  val songs: List<Track> = emptyList(),
  val videos: List<Track> = emptyList(),
  val isSearching: Boolean = false,
  val hasSearched: Boolean = false,
  val error: String? = null,
)

data class PaginationState(
  val hasMore: Boolean = false,
  val isLoadingMore: Boolean = false,
)

private class CursorTracker<T> {
  val extraItems = MutableStateFlow<List<T>>(emptyList())
  val pagination = MutableStateFlow(PaginationState())
  var lastSnapshot: DocumentSnapshot? = null
  private var hasLoadedExtra = false

  fun onFirstPage(page: PagedResult<T>) {
    if (!hasLoadedExtra) {
      lastSnapshot = page.lastSnapshot
      pagination.update { it.copy(hasMore = page.hasMore) }
    }
  }

  fun onExtraPage(page: PagedResult<T>, keyOf: (T) -> String) {
    hasLoadedExtra = true
    lastSnapshot = page.lastSnapshot
    extraItems.update { current ->
      val seen = current.mapTo(mutableSetOf(), keyOf)
      current + page.items.filter { seen.add(keyOf(it)) }
    }
    pagination.value = PaginationState(hasMore = page.hasMore, isLoadingMore = false)
  }

  fun removeByKey(key: String, keyOf: (T) -> String) {
    extraItems.update { list -> list.filterNot { keyOf(it) == key } }
  }

  fun reset() {
    extraItems.value = emptyList()
    pagination.value = PaginationState()
    lastSnapshot = null
    hasLoadedExtra = false
  }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SonoraViewModel(
  private val catalogRepository: CatalogRepository,
  private val libraryRepository: LibraryRepository?,
  private val audioOutputMonitor: AudioOutputMonitor,
  private val deviceConnectRepository: DeviceConnectRepository?,
  val currentUserId: String,
  val isGuest: Boolean,
) : ViewModel() {

  val playerState: StateFlow<PlayerState> = SharedPlaybackEngine.state

  private val deviceCoordinator = DeviceConnectCoordinator(
    audioMonitor = audioOutputMonitor,
    repository = deviceConnectRepository,
    currentUserId = currentUserId,
    isGuest = isGuest,
    scope = viewModelScope,
    onMessage = ::emitMessage,
  )
  val deviceConnectState: StateFlow<DeviceConnectUiState> = deviceCoordinator.state

  private val _currentTab = MutableStateFlow(AppTab.HOME)
  val currentTab: StateFlow<AppTab> = _currentTab.asStateFlow()

  private val _homeFilter = MutableStateFlow("All")
  val homeFilter: StateFlow<String> = _homeFilter.asStateFlow()

  private val _homeState = MutableStateFlow<UiState<HomeFeedData>>(UiState.Loading)
  val homeState: StateFlow<UiState<HomeFeedData>> = _homeState.asStateFlow()

  private val _videoGenre = MutableStateFlow("All")
  val videoGenre: StateFlow<String> = _videoGenre.asStateFlow()

  private val _videosState = MutableStateFlow<UiState<List<Track>>>(UiState.Loading)
  val videosState: StateFlow<UiState<List<Track>>> = _videosState.asStateFlow()

  private val _searchState = MutableStateFlow(SearchUiState())
  val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

  private val _selectedPlaylistId = MutableStateFlow<String?>(null)
  val selectedPlaylistId: StateFlow<String?> = _selectedPlaylistId.asStateFlow()

  private val _artistDetail = MutableStateFlow<ArtistDetailState?>(null)
  val artistDetail: StateFlow<ArtistDetailState?> = _artistDetail.asStateFlow()

  private val _trackForPlaylistSheet = MutableStateFlow<Track?>(null)
  val trackForPlaylistSheet: StateFlow<Track?> = _trackForPlaylistSheet.asStateFlow()

  private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
  val messages: SharedFlow<String> = _messages.asSharedFlow()

  // In-memory guest library stores (never touch Firestore when isGuest == true)
  private val guestPlaylists = MutableStateFlow<List<PlaylistDoc>>(emptyList())
  private val guestPlaylistTracks = MutableStateFlow<Map<String, List<Track>>>(emptyMap())
  private val guestLikedTracks = MutableStateFlow<List<Track>>(emptyList())
  private val guestHistory = MutableStateFlow<List<Track>>(emptyList())
  private val guestSubscriptions = MutableStateFlow<List<SubscriptionDoc>>(emptyList())

  // Cursor-based pagination state (real-time first page + on-demand older pages)
  private val playlistsCursor = CursorTracker<PlaylistDoc>()
  private val playlistTracksCursor = CursorTracker<Track>()
  private val likedTracksCursor = CursorTracker<Track>()
  private val historyCursor = CursorTracker<Track>()
  private val subscriptionsCursor = CursorTracker<SubscriptionDoc>()

  val playlistsPagination: StateFlow<PaginationState> = playlistsCursor.pagination.asStateFlow()
  val playlistTracksPagination: StateFlow<PaginationState> = playlistTracksCursor.pagination.asStateFlow()
  val likedTracksPagination: StateFlow<PaginationState> = likedTracksCursor.pagination.asStateFlow()
  val historyPagination: StateFlow<PaginationState> = historyCursor.pagination.asStateFlow()
  val subscriptionsPagination: StateFlow<PaginationState> = subscriptionsCursor.pagination.asStateFlow()

  val moodShelves: List<MoodShelfItem> = catalogRepository.moodShelves
  val browseCategories: List<BrowseCategory> = catalogRepository.browseCategories

  private fun <T> mergePages(
    firstPage: List<T>,
    extraPages: List<T>,
    keyOf: (T) -> String,
  ): List<T> {
    if (extraPages.isEmpty()) return firstPage
    val seen = firstPage.mapTo(mutableSetOf(), keyOf)
    return firstPage + extraPages.filter { seen.add(keyOf(it)) }
  }

  val playlistsState: StateFlow<UiState<List<PlaylistDoc>>> =
    if (isGuest || libraryRepository == null) {
      guestPlaylists
        .map<List<PlaylistDoc>, UiState<List<PlaylistDoc>>> { UiState.Success(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Success(emptyList()))
    } else {
      combine(
        libraryRepository.observePlaylists(currentUserId)
          .onEach { playlistsCursor.onFirstPage(it) }
          .map<PagedResult<PlaylistDoc>, UiState<List<PlaylistDoc>>> { UiState.Success(it.items) }
          .catch { error -> emitUnwrappedError("playlists", error) },
        playlistsCursor.extraItems,
      ) { first, extra ->
        if (first is UiState.Success) UiState.Success(mergePages(first.data, extra) { it.id })
        else first
      }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    }

  val likedTracksState: StateFlow<UiState<List<Track>>> =
    if (isGuest || libraryRepository == null) {
      guestLikedTracks
        .map<List<Track>, UiState<List<Track>>> { UiState.Success(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Success(emptyList()))
    } else {
      combine(
        libraryRepository.observeLikedTracks(currentUserId)
          .onEach { likedTracksCursor.onFirstPage(it) }
          .map<PagedResult<Track>, UiState<List<Track>>> { UiState.Success(it.items) }
          .catch { error -> emitUnwrappedError("liked_tracks", error) },
        likedTracksCursor.extraItems,
      ) { first, extra ->
        if (first is UiState.Success) UiState.Success(mergePages(first.data, extra) { sanitizeFirestoreId(it.trackId) })
        else first
      }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    }

  val historyState: StateFlow<UiState<List<Track>>> =
    if (isGuest || libraryRepository == null) {
      guestHistory
        .map<List<Track>, UiState<List<Track>>> { UiState.Success(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Success(emptyList()))
    } else {
      combine(
        libraryRepository.observeHistory(currentUserId)
          .onEach { historyCursor.onFirstPage(it) }
          .map<PagedResult<Track>, UiState<List<Track>>> { UiState.Success(it.items) }
          .catch { error -> emitUnwrappedError("history", error) },
        historyCursor.extraItems,
      ) { first, extra ->
        if (first is UiState.Success) UiState.Success(mergePages(first.data, extra) { sanitizeFirestoreId(it.trackId) })
        else first
      }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    }

  val subscriptionsState: StateFlow<UiState<List<SubscriptionDoc>>> =
    if (isGuest || libraryRepository == null) {
      guestSubscriptions
        .map<List<SubscriptionDoc>, UiState<List<SubscriptionDoc>>> { UiState.Success(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Success(emptyList()))
    } else {
      combine(
        libraryRepository.observeSubscriptions(currentUserId)
          .onEach { subscriptionsCursor.onFirstPage(it) }
          .map<PagedResult<SubscriptionDoc>, UiState<List<SubscriptionDoc>>> { UiState.Success(it.items) }
          .catch { error -> emitUnwrappedError("subscriptions", error) },
        subscriptionsCursor.extraItems,
      ) { first, extra ->
        if (first is UiState.Success) UiState.Success(mergePages(first.data, extra) { sanitizeFirestoreId(it.artistId) })
        else first
      }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    }

  val selectedPlaylistTracksState: StateFlow<UiState<List<Track>>> =
    _selectedPlaylistId
      .flatMapLatest { playlistId ->
        playlistTracksCursor.reset()
        if (playlistId.isNullOrBlank()) {
          flowOf<UiState<List<Track>>>(UiState.Success(emptyList()))
        } else if (isGuest || libraryRepository == null) {
          guestPlaylistTracks.map { map -> UiState.Success(map[playlistId].orEmpty()) }
        } else {
          combine(
            libraryRepository.observePlaylistTracks(currentUserId, playlistId)
              .onEach { playlistTracksCursor.onFirstPage(it) }
              .map<PagedResult<Track>, UiState<List<Track>>> { UiState.Success(it.items) }
              .catch { error -> emitUnwrappedError("playlist_tracks", error) },
            playlistTracksCursor.extraItems,
          ) { first, extra ->
            if (first is UiState.Success) UiState.Success(mergePages(first.data, extra) { sanitizeFirestoreId(it.trackId) })
            else first
          }
        }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val likedIds: StateFlow<Set<String>> = likedTracksState
    .map { state ->
      if (state is UiState.Success) state.data.map { sanitizeFirestoreId(it.trackId) }.toSet()
      else emptySet()
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

  val subscribedArtistIds: StateFlow<Set<String>> = subscriptionsState
    .map { state ->
      if (state is UiState.Success) state.data.map { sanitizeFirestoreId(it.artistId) }.toSet()
      else emptySet()
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

  private var searchJob: Job? = null
  private var pairedVideoJob: Job? = null

  init {
    refreshHomeFeed()
    loadVideos("All")
    deviceCoordinator.start()
  }

  private fun <T> loadMore(
    tracker: CursorTracker<T>,
    label: String,
    keyOf: (T) -> String,
    fetch: suspend (LibraryRepository, DocumentSnapshot) -> Result<PagedResult<T>>,
  ) {
    val repo = libraryRepository ?: return
    if (isGuest) return
    val cursor = tracker.lastSnapshot ?: return
    val state = tracker.pagination.value
    if (!state.hasMore || state.isLoadingMore) return

    tracker.pagination.value = state.copy(isLoadingMore = true)
    viewModelScope.launch {
      fetch(repo, cursor)
        .onSuccess { page -> tracker.onExtraPage(page, keyOf) }
        .onFailure { err ->
          tracker.pagination.update { it.copy(isLoadingMore = false) }
          emitMessage(err.localizedMessage ?: "Couldn't load more $label")
        }
    }
  }

  fun loadMorePlaylists() = loadMore(
    tracker = playlistsCursor,
    label = "playlists",
    keyOf = { it.id },
    fetch = { repo, cursor -> repo.fetchNextPlaylistsPage(currentUserId, cursor) },
  )

  fun loadMorePlaylistTracks() {
    val playlistId = _selectedPlaylistId.value ?: return
    loadMore(
      tracker = playlistTracksCursor,
      label = "tracks",
      keyOf = { sanitizeFirestoreId(it.trackId) },
      fetch = { repo, cursor -> repo.fetchNextPlaylistTracksPage(currentUserId, playlistId, cursor) },
    )
  }

  fun loadMoreLikedTracks() = loadMore(
    tracker = likedTracksCursor,
    label = "liked tracks",
    keyOf = { sanitizeFirestoreId(it.trackId) },
    fetch = { repo, cursor -> repo.fetchNextLikedTracksPage(currentUserId, cursor) },
  )

  fun loadMoreHistory() = loadMore(
    tracker = historyCursor,
    label = "history",
    keyOf = { sanitizeFirestoreId(it.trackId) },
    fetch = { repo, cursor -> repo.fetchNextHistoryPage(currentUserId, cursor) },
  )

  fun loadMoreSubscriptions() = loadMore(
    tracker = subscriptionsCursor,
    label = "artists",
    keyOf = { sanitizeFirestoreId(it.artistId) },
    fetch = { repo, cursor -> repo.fetchNextSubscriptionsPage(currentUserId, cursor) },
  )

  fun onTrackStartedFromEngine(track: Track) {
    if (isGuest || libraryRepository == null) {
      guestHistory.update { existing ->
        listOf(track) + existing.filterNot { it.trackId == track.trackId }.take(39)
      }
    } else {
      viewModelScope.launch {
        libraryRepository.recordPlayHistory(currentUserId, track)
      }
    }
    lookupPairedVideo(track)
  }

  private suspend fun <T> kotlinx.coroutines.flow.FlowCollector<UiState<T>>.emitUnwrappedError(
    label: String,
    error: Throwable,
  ) {
    val firestoreError = generateSequence(error) { it.cause }
      .filterIsInstance<FirebaseFirestoreException>()
      .firstOrNull()
    if (firestoreError == null && error is CancellationException) throw error
    val root = firestoreError ?: error
    Log.w(TAG, "Error observing $label", root)
    emit(UiState.Error(root.localizedMessage ?: "Unable to sync $label"))
  }

  fun selectTab(tab: AppTab) {
    _currentTab.value = tab
    _selectedPlaylistId.value = null
    _artistDetail.value = null
  }

  fun setHomeFilter(filter: String) {
    _homeFilter.value = filter
  }

  fun refreshHomeFeed() {
    viewModelScope.launch {
      _homeState.value = UiState.Loading
      try {
        val feed = catalogRepository.loadHomeFeed()
        if (feed.topTracks.isEmpty() && feed.trendingVideos.isEmpty()) {
          _homeState.value = UiState.Error("Couldn't reach the music catalog. Tap retry to refresh.")
        } else {
          _homeState.value = UiState.Success(feed)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _homeState.value = UiState.Error(e.localizedMessage ?: "Failed to load catalog")
      }
    }
  }

  fun loadVideos(genre: String) {
    _videoGenre.value = genre
    viewModelScope.launch {
      _videosState.value = UiState.Loading
      try {
        val list = catalogRepository.loadVideosFeed(genre)
        _videosState.value = UiState.Success(list)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _videosState.value = UiState.Error(e.localizedMessage ?: "Failed to load videos")
      }
    }
  }

  fun onSearchQueryChanged(query: String) {
    _searchState.update { it.copy(query = query, error = null) }
    searchJob?.cancel()
    if (query.trim().isEmpty()) {
      _searchState.update {
        it.copy(songs = emptyList(), videos = emptyList(), isSearching = false, hasSearched = false)
      }
      return
    }
    searchJob = viewModelScope.launch {
      delay(350L)
      executeSearch(query.trim())
    }
  }

  fun runImmediateSearch(query: String) {
    _currentTab.value = AppTab.SEARCH
    _selectedPlaylistId.value = null
    _artistDetail.value = null
    _searchState.update { it.copy(query = query, error = null) }
    searchJob?.cancel()
    searchJob = viewModelScope.launch {
      executeSearch(query.trim())
    }
  }

  fun setSearchFilter(filter: String) {
    _searchState.update { it.copy(filter = filter) }
  }

  private suspend fun executeSearch(query: String) {
    if (query.isBlank()) return
    _searchState.update { it.copy(isSearching = true, error = null) }
    try {
      val songs = catalogRepository.searchSongs(query, limit = 24)
      val videos = catalogRepository.searchVideos(query, limit = 16)
      _searchState.update {
        it.copy(
          songs = songs,
          videos = videos,
          isSearching = false,
          hasSearched = true,
          error = null,
        )
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      _searchState.update {
        it.copy(
          isSearching = false,
          hasSearched = true,
          error = e.localizedMessage ?: "Search failed",
        )
      }
    }
  }

  // Player actions routed through shared background engine
  fun playTrack(
    track: Track,
    queue: List<Track> = listOf(track),
    preferVideo: Boolean = track.isVideo,
    expand: Boolean = preferVideo,
  ) {
    SharedPlaybackEngine.playTrack(track, queue, preferVideo = preferVideo, expand = expand)
  }

  fun togglePlayPause() {
    if (!deviceCoordinator.sendControlIfRemote("toggle")) {
      SharedPlaybackEngine.togglePlayPause()
    }
  }

  fun seekTo(ms: Long) {
    if (!deviceCoordinator.sendControlIfRemote("seek", seekMs = ms)) {
      SharedPlaybackEngine.seekTo(ms)
    }
  }

  fun skipNext() {
    if (!deviceCoordinator.sendControlIfRemote("next")) {
      SharedPlaybackEngine.skipNext()
    }
  }

  fun skipPrevious() {
    if (!deviceCoordinator.sendControlIfRemote("previous")) {
      SharedPlaybackEngine.skipPrevious()
    }
  }

  fun refreshAudioDevices() = deviceCoordinator.refreshOutputs()
  fun openSystemOutputSwitcher(context: Context) = deviceCoordinator.openSystemOutputSwitcher(context)
  fun setDeviceVolume(percent: Int) = deviceCoordinator.setVolume(percent)
  fun transferPlaybackTo(device: PairedDeviceDoc) = deviceCoordinator.transferPlaybackTo(device)
  fun renameLocalDevice(newName: String) = deviceCoordinator.renameLocalDevice(newName)
  fun removePairedDevice(device: PairedDeviceDoc) = deviceCoordinator.removePairedDevice(device)

  fun toggleShuffle() = SharedPlaybackEngine.toggleShuffle()
  fun cycleRepeatMode() = SharedPlaybackEngine.cycleRepeatMode()
  fun setPlayerExpanded(expanded: Boolean) = SharedPlaybackEngine.setExpanded(expanded)
  fun setVideoMode(enabled: Boolean) = SharedPlaybackEngine.setVideoMode(enabled)
  fun updateVideoProgress(positionMs: Long, durationMs: Long, isPlaying: Boolean) =
    SharedPlaybackEngine.updateVideoProgress(positionMs, durationMs, isPlaying)
  fun onVideoCompleted() = SharedPlaybackEngine.onVideoCompleted()
  fun clearPlaybackError() = SharedPlaybackEngine.clearError()

  fun addToQueue(track: Track) {
    SharedPlaybackEngine.addToQueue(track)
    emitMessage("Added \"${track.title}\" to queue")
  }

  private fun lookupPairedVideo(track: Track) {
    pairedVideoJob?.cancel()
    if (track.isVideo) {
      SharedPlaybackEngine.setPairedVideoTrack(track)
      return
    }
    pairedVideoJob = viewModelScope.launch {
      val video = catalogRepository.findMatchingVideo(track)
      if (SharedPlaybackEngine.state.value.currentTrack?.trackId == track.trackId) {
        SharedPlaybackEngine.setPairedVideoTrack(video)
      }
    }
  }

  // Detail screen navigation
  fun openPlaylist(playlistId: String) {
    _artistDetail.value = null
    _selectedPlaylistId.value = playlistId
  }

  fun closePlaylist() {
    _selectedPlaylistId.value = null
  }

  fun openArtist(artistName: String, artistId: String = "", genre: String = "", artworkUrl: String = "") {
    val safeId = sanitizeFirestoreId(artistId.ifBlank { artistName.lowercase() })
    _selectedPlaylistId.value = null
    _artistDetail.value = ArtistDetailState(
      artistId = safeId,
      artistName = artistName,
      genre = genre,
      artworkUrl = artworkUrl,
      isLoading = true,
    )
    viewModelScope.launch {
      val (songs, videos) = catalogRepository.loadArtistCatalog(artistName)
      _artistDetail.update { current ->
        if (current?.artistName == artistName) {
          current.copy(
            songs = songs,
            videos = videos,
            artworkUrl = current.artworkUrl.ifBlank { songs.firstOrNull()?.artworkUrl.orEmpty() },
            genre = current.genre.ifBlank { songs.firstOrNull()?.genre.orEmpty() },
            isLoading = false,
          )
        } else current
      }
    }
  }

  fun closeArtist() {
    _artistDetail.value = null
  }

  // Library mutations (cloud Firestore when signed in, local in-memory when guest)
  fun toggleLike(track: Track) {
    val safeId = sanitizeFirestoreId(track.trackId)
    val currentlyLiked = likedIds.value.contains(safeId)
    if (isGuest || libraryRepository == null) {
      guestLikedTracks.update { current ->
        if (currentlyLiked) current.filterNot { sanitizeFirestoreId(it.trackId) == safeId }
        else listOf(track) + current
      }
      emitMessage(if (currentlyLiked) "Removed from Liked" else "Saved to Liked (guest)")
      return
    }
    viewModelScope.launch {
      val res = libraryRepository.toggleLike(currentUserId, track, currentlyLiked)
      res.onSuccess { nowLiked ->
        if (!nowLiked) likedTracksCursor.removeByKey(safeId) { sanitizeFirestoreId(it.trackId) }
        emitMessage(if (nowLiked) "Saved to Liked" else "Removed from Liked")
      }.onFailure { err ->
        emitMessage(err.localizedMessage ?: "Couldn't update liked status")
      }
    }
  }

  fun toggleSubscription(
    artistId: String,
    artistName: String,
    genre: String = "",
    artworkUrl: String = "",
  ) {
    val safeId = sanitizeFirestoreId(artistId.ifBlank { artistName.lowercase() })
    val currentlyFollowing = subscribedArtistIds.value.contains(safeId)
    if (isGuest || libraryRepository == null) {
      guestSubscriptions.update { current ->
        if (currentlyFollowing) current.filterNot { sanitizeFirestoreId(it.artistId) == safeId }
        else listOf(SubscriptionDoc(id = safeId, artistId = safeId, artistName = artistName, genre = genre, artworkUrl = artworkUrl)) + current
      }
      emitMessage(if (currentlyFollowing) "Unfollowed $artistName" else "Following $artistName (guest)")
      return
    }
    viewModelScope.launch {
      val res = libraryRepository.toggleSubscription(
        currentUserId,
        safeId,
        artistName,
        genre,
        artworkUrl,
        currentlyFollowing,
      )
      res.onSuccess { nowFollowing ->
        if (!nowFollowing) subscriptionsCursor.removeByKey(safeId) { sanitizeFirestoreId(it.artistId) }
        emitMessage(if (nowFollowing) "Following $artistName" else "Unfollowed $artistName")
      }.onFailure { err ->
        emitMessage(err.localizedMessage ?: "Couldn't update follow status")
      }
    }
  }

  fun createPlaylist(title: String, description: String = "", accentIndex: Int = 0, addTrackAfter: Track? = null) {
    if (title.isBlank()) {
      emitMessage("Please enter a playlist name")
      return
    }
    if (isGuest || libraryRepository == null) {
      val newId = "local_${UUID.randomUUID().toString().take(8)}"
      val doc = PlaylistDoc(
        id = newId,
        title = title.trim(),
        description = description.trim(),
        trackCount = if (addTrackAfter != null) 1L else 0L,
        coverUrl = addTrackAfter?.artworkUrl.orEmpty(),
        accentIndex = accentIndex.toLong(),
      )
      guestPlaylists.update { listOf(doc) + it }
      if (addTrackAfter != null) {
        guestPlaylistTracks.update { it + (newId to listOf(addTrackAfter)) }
      }
      emitMessage("Created \"$title\" (guest)")
      return
    }
    viewModelScope.launch {
      val res = libraryRepository.createPlaylist(
        userId = currentUserId,
        title = title,
        description = description,
        accentIndex = accentIndex,
        initialTrack = addTrackAfter,
      )
      res.onSuccess {
        _trackForPlaylistSheet.value = null
        emitMessage("Created \"$title\"")
      }.onFailure { err ->
        emitMessage(err.localizedMessage ?: "Couldn't create playlist")
      }
    }
  }

  fun updatePlaylist(playlistId: String, title: String, description: String) {
    if (isGuest || libraryRepository == null) {
      guestPlaylists.update { list ->
        list.map { if (it.id == playlistId) it.copy(title = title.trim(), description = description.trim()) else it }
      }
      emitMessage("Playlist updated")
      return
    }
    viewModelScope.launch {
      val res = libraryRepository.updatePlaylistMeta(currentUserId, playlistId, title, description)
      res.onSuccess { emitMessage("Playlist updated") }
        .onFailure { emitMessage(it.localizedMessage ?: "Couldn't update playlist") }
    }
  }

  fun deletePlaylist(playlistId: String) {
    if (isGuest || libraryRepository == null) {
      guestPlaylists.update { it.filterNot { p -> p.id == playlistId } }
      guestPlaylistTracks.update { it - playlistId }
      _selectedPlaylistId.value = null
      emitMessage("Playlist deleted")
      return
    }
    viewModelScope.launch {
      val res = libraryRepository.deletePlaylist(currentUserId, playlistId)
      res.onSuccess {
        playlistsCursor.removeByKey(playlistId) { it.id }
        _selectedPlaylistId.value = null
        emitMessage("Playlist deleted")
      }.onFailure {
        emitMessage(it.localizedMessage ?: "Couldn't delete playlist")
      }
    }
  }

  fun openPlaylistPicker(track: Track) {
    _trackForPlaylistSheet.value = track
  }

  fun closePlaylistPicker() {
    _trackForPlaylistSheet.value = null
  }

  fun addTrackToPlaylist(playlist: PlaylistDoc, track: Track) {
    if (isGuest || libraryRepository == null) {
      val existing = guestPlaylistTracks.value[playlist.id].orEmpty()
      val updated = listOf(track) + existing.filterNot { it.trackId == track.trackId }
      guestPlaylistTracks.update { it + (playlist.id to updated) }
      guestPlaylists.update { list ->
        list.map {
          if (it.id == playlist.id) it.copy(
            trackCount = updated.size.toLong(),
            coverUrl = it.coverUrl.ifBlank { track.artworkUrl },
          ) else it
        }
      }
      _trackForPlaylistSheet.value = null
      emitMessage("Added to ${playlist.title}")
      return
    }
    viewModelScope.launch {
      val res = libraryRepository.addTrackToPlaylist(currentUserId, playlist, track)
      res.onSuccess {
        _trackForPlaylistSheet.value = null
        emitMessage("Added to ${playlist.title}")
      }.onFailure {
        emitMessage(it.localizedMessage ?: "Couldn't add track to playlist")
      }
    }
  }

  fun removeTrackFromPlaylist(playlist: PlaylistDoc, trackId: String) {
    val safeId = sanitizeFirestoreId(trackId)
    if (isGuest || libraryRepository == null) {
      val updated = guestPlaylistTracks.value[playlist.id].orEmpty().filterNot { it.trackId == trackId }
      guestPlaylistTracks.update { it + (playlist.id to updated) }
      guestPlaylists.update { list ->
        list.map { if (it.id == playlist.id) it.copy(trackCount = updated.size.toLong()) else it }
      }
      emitMessage("Removed from playlist")
      return
    }
    viewModelScope.launch {
      val res = libraryRepository.removeTrackFromPlaylist(currentUserId, playlist, trackId)
      res.onSuccess {
        playlistTracksCursor.removeByKey(safeId) { sanitizeFirestoreId(it.trackId) }
        emitMessage("Removed from playlist")
      }.onFailure { emitMessage(it.localizedMessage ?: "Couldn't remove track") }
    }
  }

  fun clearHistory() {
    if (isGuest || libraryRepository == null) {
      guestHistory.value = emptyList()
      emitMessage("Listening history cleared")
      return
    }
    viewModelScope.launch {
      val res = libraryRepository.clearHistory(currentUserId)
      res.onSuccess {
        historyCursor.reset()
        emitMessage("Listening history cleared")
      }.onFailure { emitMessage(it.localizedMessage ?: "Couldn't clear history") }
    }
  }

  private fun emitMessage(msg: String) {
    _messages.tryEmit(msg)
  }

  fun prepareSignOut() {
    viewModelScope.launch { deviceCoordinator.markOfflineBeforeSignOut() }
    SharedPlaybackEngine.dismissPlayer()
  }

  override fun onCleared() {
    super.onCleared()
    deviceCoordinator.dispose()
    SharedPlaybackEngine.detachListener()
  }

  private companion object {
    const val TAG = "NoxtoneVM"
    const val STOP_TIMEOUT_MS = 5000L
  }
}
