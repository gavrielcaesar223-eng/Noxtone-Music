package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.AuthScreen
import com.example.auth.UserProfileInfo
import com.example.auth.authStateFlow
import com.example.auth.getImmediateUserProfile
import com.example.auth.onGoogleSignInClicked
import com.example.auth.profileRevision
import com.example.auth.refreshGoogleProfile
import com.example.auth.resolveUserProfile
import com.example.auth.signOutUser
import kotlinx.coroutines.launch
import com.example.data.firestore.DeviceConnectRepository
import com.example.data.firestore.LibraryRepository
import com.example.data.model.AppTab
import com.example.data.model.UiState
import com.example.data.model.sanitizeFirestoreId
import com.example.data.player.AudioOutputMonitor
import com.example.data.player.SharedPlaybackEngine
import com.example.data.remote.CatalogRepository
import com.example.ui.SonoraViewModel
import com.example.ui.components.DevicesBottomSheet
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.PlaylistPickerSheet
import com.example.ui.components.UserProfileSheet
import com.example.ui.screens.ArtistDetailScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.PlaylistDetailScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.VideosScreen
import com.example.ui.theme.AuroraCyan
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SonoraTheme
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      SonoraTheme {
        AppRoot()
      }
    }
  }
}

private data class NavDestination(
  val tab: AppTab,
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
)

private val SonoraNavDestinations = listOf(
  NavDestination(AppTab.HOME, "Home", Icons.Rounded.Home, Icons.Outlined.Home),
  NavDestination(AppTab.SEARCH, "Search", Icons.Rounded.Search, Icons.Outlined.Search),
  NavDestination(AppTab.VIDEOS, "Videos", Icons.Rounded.PlayCircle, Icons.Outlined.PlayCircle),
  NavDestination(AppTab.LIBRARY, "Library", Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryMusic),
)

@Composable
private fun AppRoot() {
  val context = LocalContext.current
  val auth = remember { Firebase.auth }
  val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
  val revision by profileRevision.collectAsStateWithLifecycle()
  var guestMode by remember { mutableStateOf(false) }

  val user = currentUser
  var resolvedProfile by remember(user?.uid, revision) {
    mutableStateOf(
      if (user != null) getImmediateUserProfile(context, user) else UserProfileInfo()
    )
  }

  LaunchedEffect(user?.uid, revision) {
    if (user != null) {
      resolvedProfile = resolveUserProfile(context, user)
    }
  }

  if (user == null && !guestMode) {
    AuthScreen(
      onAuthSuccess = { guestMode = false },
      onSkip = { guestMode = true },
    )
  } else {
    val isGuest = user == null
    val sessionKey = user?.uid ?: "guest"
    key(sessionKey) {
      SonoraMainShell(
        currentUserId = sessionKey,
        isGuest = isGuest,
        displayName = if (isGuest) "" else resolvedProfile.displayName,
        email = if (isGuest) "" else resolvedProfile.email,
        photoUrl = if (isGuest) "" else resolvedProfile.photoUrl,
        onExitGuestToSignIn = { guestMode = false },
      )
    }
  }
}

@Composable
private fun SonoraMainShell(
  currentUserId: String,
  isGuest: Boolean,
  displayName: String,
  email: String,
  photoUrl: String,
  onExitGuestToSignIn: () -> Unit,
) {
  val viewModel: SonoraViewModel = viewModel(
    key = currentUserId,
    factory = viewModelFactory {
      initializer {
        val app = checkNotNull(this[APPLICATION_KEY]) {
          "APPLICATION_KEY missing from CreationExtras"
        }
        val firestore = if (isGuest) null else FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
        val repo = firestore?.let { LibraryRepository(it) }
        val deviceRepo = firestore?.let { DeviceConnectRepository(it) }
        val audioMonitor = AudioOutputMonitor(app)
        SonoraViewModel(
          catalogRepository = CatalogRepository(),
          libraryRepository = repo,
          audioOutputMonitor = audioMonitor,
          deviceConnectRepository = deviceRepo,
          currentUserId = currentUserId,
          isGuest = isGuest,
        )
      }
    },
  )

  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }
  val snackbarHostState = remember { SnackbarHostState() }

  // Bind shared background playback engine safely to this active session
  DisposableEffect(context, viewModel) {
    SharedPlaybackEngine.attach(context) { track ->
      viewModel.onTrackStartedFromEngine(track)
    }
    onDispose {
      SharedPlaybackEngine.detachListener()
    }
  }

  // Request POST_NOTIFICATIONS cleanly on Android 13+ the first time audio plays
  var askedNotifPermission by remember { mutableStateOf(false) }
  val notifPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission()
  ) { }

  val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
  val homeFilter by viewModel.homeFilter.collectAsStateWithLifecycle()
  val homeState by viewModel.homeState.collectAsStateWithLifecycle()
  val videoGenre by viewModel.videoGenre.collectAsStateWithLifecycle()
  val videosState by viewModel.videosState.collectAsStateWithLifecycle()
  val searchState by viewModel.searchState.collectAsStateWithLifecycle()
  val playerState by viewModel.playerState.collectAsStateWithLifecycle()
  val playlistsState by viewModel.playlistsState.collectAsStateWithLifecycle()
  val likedTracksState by viewModel.likedTracksState.collectAsStateWithLifecycle()
  val historyState by viewModel.historyState.collectAsStateWithLifecycle()
  val subscriptionsState by viewModel.subscriptionsState.collectAsStateWithLifecycle()
  val likedIds by viewModel.likedIds.collectAsStateWithLifecycle()
  val subscribedIds by viewModel.subscribedArtistIds.collectAsStateWithLifecycle()
  val selectedPlaylistId by viewModel.selectedPlaylistId.collectAsStateWithLifecycle()
  val selectedPlaylistTracks by viewModel.selectedPlaylistTracksState.collectAsStateWithLifecycle()
  val playlistsPagination by viewModel.playlistsPagination.collectAsStateWithLifecycle()
  val playlistTracksPagination by viewModel.playlistTracksPagination.collectAsStateWithLifecycle()
  val likedPagination by viewModel.likedTracksPagination.collectAsStateWithLifecycle()
  val historyPagination by viewModel.historyPagination.collectAsStateWithLifecycle()
  val subscriptionsPagination by viewModel.subscriptionsPagination.collectAsStateWithLifecycle()
  val artistDetail by viewModel.artistDetail.collectAsStateWithLifecycle()
  val trackForSheet by viewModel.trackForPlaylistSheet.collectAsStateWithLifecycle()
  val deviceConnectState by viewModel.deviceConnectState.collectAsStateWithLifecycle()

  var showAccountDialog by remember { mutableStateOf(false) }
  var showDevicesSheet by remember { mutableStateOf(false) }
  var photoRefreshKey by remember { mutableStateOf(0) }

  LaunchedEffect(playerState.currentTrack) {
    if (
      playerState.currentTrack != null &&
      !askedNotifPermission &&
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    ) {
      askedNotifPermission = true
      val granted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS,
      ) == PackageManager.PERMISSION_GRANTED
      if (!granted) {
        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
  }

  LaunchedEffect(viewModel) {
    viewModel.messages.collect { message ->
      snackbarHostState.showSnackbar(message)
    }
  }

  val playlists = (playlistsState as? UiState.Success)?.data.orEmpty()
  val activePlaylist = selectedPlaylistId?.let { id -> playlists.firstOrNull { it.id == id } }
  val currentTrackLiked = playerState.currentTrack?.let {
    likedIds.contains(sanitizeFirestoreId(it.trackId))
  } ?: false

  Box(modifier = Modifier.fillMaxSize().background(ObsidianVoid)) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val useNavRail = maxWidth >= 600.dp

      Row(modifier = Modifier.fillMaxSize()) {
        if (useNavRail) {
          NavigationRail(
            containerColor = ObsidianSurface,
            modifier = Modifier
              .fillMaxHeight()
              .windowInsetsPadding(WindowInsets.safeDrawing),
          ) {
            SonoraNavDestinations.forEach { dest ->
              val selected = currentTab == dest.tab && activePlaylist == null && artistDetail == null
              NavigationRailItem(
                selected = selected,
                onClick = { viewModel.selectTab(dest.tab) },
                icon = {
                  Icon(
                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = dest.label,
                  )
                },
                label = { Text(dest.label, style = MaterialTheme.typography.labelSmall) },
                colors = NavigationRailItemDefaults.colors(
                  selectedIconColor = ObsidianVoid,
                  selectedTextColor = AuroraCyan,
                  indicatorColor = AuroraCyan,
                  unselectedIconColor = TextSecondary,
                  unselectedTextColor = TextSecondary,
                ),
                modifier = Modifier.testTag("nav_${dest.tab.name.lowercase()}"),
              )
            }
          }
        }

        Scaffold(
          containerColor = ObsidianVoid,
          contentWindowInsets = WindowInsets.safeDrawing,
          snackbarHost = {
            SnackbarHost(
              hostState = snackbarHostState,
              modifier = Modifier.padding(bottom = if (playerState.currentTrack != null) 76.dp else 8.dp),
            )
          },
          bottomBar = {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .then(
                  if (useNavRail) Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                  else Modifier
                ),
            ) {
              if (playerState.currentTrack != null) {
                MiniPlayerBar(
                  playerState = playerState,
                  isLiked = currentTrackLiked,
                  activeDeviceLabel = deviceConnectState.activeLabel,
                  isControllingRemote = deviceConnectState.isControllingRemote,
                  onExpandClick = { viewModel.setPlayerExpanded(true) },
                  onPlayPauseClick = { viewModel.togglePlayPause() },
                  onNextClick = { viewModel.skipNext() },
                  onLikeClick = {
                    playerState.currentTrack?.let { viewModel.toggleLike(it) }
                  },
                  onDevicesClick = { showDevicesSheet = true },
                  modifier = Modifier.padding(bottom = 8.dp),
                )
              }

              if (!useNavRail) {
                NavigationBar(
                  containerColor = ObsidianSurface,
                  windowInsets = WindowInsets.navigationBars,
                ) {
                  SonoraNavDestinations.forEach { dest ->
                    val selected = currentTab == dest.tab && activePlaylist == null && artistDetail == null
                    NavigationBarItem(
                      selected = selected,
                      onClick = { viewModel.selectTab(dest.tab) },
                      icon = {
                        Icon(
                          imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                          contentDescription = dest.label,
                          modifier = Modifier.size(24.dp),
                        )
                      },
                      label = { Text(dest.label, style = MaterialTheme.typography.labelSmall) },
                      colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = ObsidianVoid,
                        selectedTextColor = AuroraCyan,
                        indicatorColor = AuroraCyan,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary,
                      ),
                      modifier = Modifier.testTag("nav_${dest.tab.name.lowercase()}"),
                    )
                  }
                }
              }
            }
          },
        ) { innerPadding ->
          val contentPadding = PaddingValues(
            top = innerPadding.calculateTopPadding(),
            bottom = innerPadding.calculateBottomPadding() + 12.dp,
          )

          when {
            artistDetail != null -> {
              val detail = artistDetail!!
              ArtistDetailScreen(
                artistState = detail,
                isFollowing = subscribedIds.contains(sanitizeFirestoreId(detail.artistId)),
                playerState = playerState,
                likedIds = likedIds,
                onBack = { viewModel.closeArtist() },
                onToggleFollow = {
                  viewModel.toggleSubscription(
                    artistId = detail.artistId,
                    artistName = detail.artistName,
                    genre = detail.genre,
                    artworkUrl = detail.artworkUrl,
                  )
                },
                onPlayTrack = { track, queue, isVideo ->
                  viewModel.playTrack(track, queue, preferVideo = isVideo, expand = isVideo)
                },
                onLikeTrack = { viewModel.toggleLike(it) },
                onAddToPlaylist = { viewModel.openPlaylistPicker(it) },
                contentPadding = contentPadding,
              )
            }

            activePlaylist != null -> {
              PlaylistDetailScreen(
                playlist = activePlaylist,
                tracksState = selectedPlaylistTracks,
                tracksPagination = playlistTracksPagination,
                playerState = playerState,
                likedIds = likedIds,
                onBack = { viewModel.closePlaylist() },
                onPlayTrack = { track, queue ->
                  viewModel.playTrack(track, queue, preferVideo = track.isVideo, expand = false)
                },
                onShufflePlay = { tracks ->
                  val shuffled = tracks.shuffled()
                  shuffled.firstOrNull()?.let {
                    viewModel.playTrack(it, shuffled, preferVideo = it.isVideo, expand = false)
                  }
                },
                onLikeTrack = { viewModel.toggleLike(it) },
                onRemoveTrack = { trackId ->
                  viewModel.removeTrackFromPlaylist(activePlaylist, trackId)
                },
                onEditPlaylist = { title, desc ->
                  viewModel.updatePlaylist(activePlaylist.id, title, desc)
                },
                onDeletePlaylist = { viewModel.deletePlaylist(activePlaylist.id) },
                onLoadMoreTracks = { viewModel.loadMorePlaylistTracks() },
                contentPadding = contentPadding,
              )
            }

            currentTab == AppTab.HOME -> {
              HomeScreen(
                userDisplayName = if (isGuest) "" else displayName,
                userPhotoUrl = if (isGuest) "" else photoUrl,
                isGuest = isGuest,
                homeState = homeState,
                activeFilter = homeFilter,
                moodShelves = viewModel.moodShelves,
                playerState = playerState,
                likedIds = likedIds,
                onFilterSelected = { viewModel.setHomeFilter(it) },
                onRetry = { viewModel.refreshHomeFeed() },
                onPlayTrack = { track, queue, isVideo ->
                  viewModel.playTrack(track, queue, preferVideo = isVideo, expand = isVideo)
                },
                onLikeTrack = { viewModel.toggleLike(it) },
                onAddToPlaylist = { viewModel.openPlaylistPicker(it) },
                onMoodClick = { mood -> viewModel.runImmediateSearch(mood.query) },
                onArtistClick = { track ->
                  viewModel.openArtist(track.artist, track.safeArtistId, track.genre, track.artworkUrl)
                },
                onSeeAllVideos = { viewModel.selectTab(AppTab.VIDEOS) },
                onAccountClick = { showAccountDialog = true },
                contentPadding = contentPadding,
              )
            }

            currentTab == AppTab.SEARCH -> {
              SearchScreen(
                searchState = searchState,
                categories = viewModel.browseCategories,
                playerState = playerState,
                likedIds = likedIds,
                onQueryChange = { viewModel.onSearchQueryChanged(it) },
                onFilterChange = { viewModel.setSearchFilter(it) },
                onCategoryClick = { cat -> viewModel.runImmediateSearch(cat.query) },
                onPlayTrack = { track, queue, isVideo ->
                  viewModel.playTrack(track, queue, preferVideo = isVideo, expand = isVideo)
                },
                onLikeTrack = { viewModel.toggleLike(it) },
                onAddToPlaylist = { viewModel.openPlaylistPicker(it) },
                onArtistClick = { track ->
                  viewModel.openArtist(track.artist, track.safeArtistId, track.genre, track.artworkUrl)
                },
                contentPadding = contentPadding,
              )
            }

            currentTab == AppTab.VIDEOS -> {
              VideosScreen(
                selectedGenre = videoGenre,
                videosState = videosState,
                subscriptionsState = subscriptionsState,
                likedIds = likedIds,
                onGenreSelected = { viewModel.loadVideos(it) },
                onPlayVideo = { track, queue ->
                  viewModel.playTrack(track, queue, preferVideo = true, expand = true)
                },
                onArtistClick = { name, id, genre, art ->
                  viewModel.openArtist(name, id, genre, art)
                },
                onLikeTrack = { viewModel.toggleLike(it) },
                onAddToPlaylist = { viewModel.openPlaylistPicker(it) },
                contentPadding = contentPadding,
              )
            }

            currentTab == AppTab.LIBRARY -> {
              LibraryScreen(
                isGuest = isGuest,
                userDisplayName = if (isGuest) "" else displayName,
                userPhotoUrl = if (isGuest) "" else photoUrl,
                playlistsState = playlistsState,
                likedState = likedTracksState,
                historyState = historyState,
                subscriptionsState = subscriptionsState,
                playlistsPagination = playlistsPagination,
                likedPagination = likedPagination,
                historyPagination = historyPagination,
                subscriptionsPagination = subscriptionsPagination,
                playerState = playerState,
                likedIds = likedIds,
                onCreatePlaylist = { t, d, a -> viewModel.createPlaylist(t, d, a) },
                onOpenPlaylist = { viewModel.openPlaylist(it.id) },
                onPlayTrack = { track, queue, isVideo ->
                  viewModel.playTrack(track, queue, preferVideo = isVideo, expand = isVideo)
                },
                onLikeTrack = { viewModel.toggleLike(it) },
                onAddToPlaylist = { viewModel.openPlaylistPicker(it) },
                onClearHistory = { viewModel.clearHistory() },
                onOpenArtist = { sub ->
                  viewModel.openArtist(sub.artistName, sub.artistId, sub.genre, sub.artworkUrl)
                },
                onUnfollowArtist = { sub ->
                  viewModel.toggleSubscription(sub.artistId, sub.artistName, sub.genre, sub.artworkUrl)
                },
                onLoadMorePlaylists = { viewModel.loadMorePlaylists() },
                onLoadMoreLiked = { viewModel.loadMoreLikedTracks() },
                onLoadMoreHistory = { viewModel.loadMoreHistory() },
                onLoadMoreSubscriptions = { viewModel.loadMoreSubscriptions() },
                onSignOutClick = { showAccountDialog = true },
                contentPadding = contentPadding,
              )
            }
          }
        }
      }
    }

    // Animated full-screen hybrid audio & video player
    AnimatedVisibility(
      visible = playerState.isExpanded && playerState.currentTrack != null,
      enter = slideInVertically(initialOffsetY = { it }),
      exit = slideOutVertically(targetOffsetY = { it }),
    ) {
      NowPlayingScreen(
        playerState = playerState,
        isLiked = currentTrackLiked,
        activeDeviceLabel = deviceConnectState.activeLabel,
        isControllingRemote = deviceConnectState.isControllingRemote,
        onCollapse = { viewModel.setPlayerExpanded(false) },
        onTogglePlayPause = { viewModel.togglePlayPause() },
        onSeekTo = { viewModel.seekTo(it) },
        onSkipNext = { viewModel.skipNext() },
        onSkipPrevious = { viewModel.skipPrevious() },
        onToggleShuffle = { viewModel.toggleShuffle() },
        onCycleRepeat = { viewModel.cycleRepeatMode() },
        onToggleVideoMode = { viewModel.setVideoMode(it) },
        onVideoProgress = { pos, dur, playing -> viewModel.updateVideoProgress(pos, dur, playing) },
        onVideoCompleted = { viewModel.onVideoCompleted() },
        onLikeClick = { playerState.currentTrack?.let { viewModel.toggleLike(it) } },
        onAddToPlaylistClick = { playerState.currentTrack?.let { viewModel.openPlaylistPicker(it) } },
        onDevicesClick = { showDevicesSheet = true },
        onArtistClick = { track ->
          viewModel.setPlayerExpanded(false)
          viewModel.openArtist(track.artist, track.safeArtistId, track.genre, track.artworkUrl)
        },
        onSelectQueueTrack = { qTrack ->
          viewModel.playTrack(qTrack, playerState.queue, preferVideo = qTrack.isVideo, expand = true)
        },
      )
    }

    trackForSheet?.let { track ->
      PlaylistPickerSheet(
        track = track,
        playlists = playlists,
        onDismiss = { viewModel.closePlaylistPicker() },
        onSelectPlaylist = { pl -> viewModel.addTrackToPlaylist(pl, track) },
        onCreateNewAndAdd = { title, desc, accent ->
          viewModel.createPlaylist(title, desc, accent, addTrackAfter = track)
        },
      )
    }

    if (showAccountDialog) {
      UserProfileSheet(
        isGuest = isGuest,
        displayName = displayName,
        email = email,
        photoUrl = photoUrl,
        refreshKey = photoRefreshKey,
        activeDeviceLabel = deviceConnectState.activeLabel,
        onDismiss = { showAccountDialog = false },
        onDevicesClick = { showDevicesSheet = true },
        onRefreshPhoto = {
          refreshGoogleProfile(
            context = context,
            credentialManager = credentialManager,
            scope = scope,
          ) { err ->
            photoRefreshKey += 1
            if (err != null) {
              scope.launch { snackbarHostState.showSnackbar(err) }
            }
          }
        },
        onSignInClick = {
          onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = { photoRefreshKey += 1 },
            onAuthError = { onExitGuestToSignIn() },
            scope = scope,
            onAuthCancelled = {},
          )
        },
        onSignOutClick = {
          viewModel.prepareSignOut()
          signOutUser(credentialManager, scope, context = context)
        },
      )
    }

    if (showDevicesSheet) {
      DevicesBottomSheet(
        state = deviceConnectState,
        isGuest = isGuest,
        onDismiss = { showDevicesSheet = false },
        onRefreshOutputs = { viewModel.refreshAudioDevices() },
        onOpenSystemOutputSwitcher = { viewModel.openSystemOutputSwitcher(context) },
        onVolumeChange = { viewModel.setDeviceVolume(it) },
        onTransferToDevice = { device -> viewModel.transferPlaybackTo(device) },
        onRenameLocalDevice = { name -> viewModel.renameLocalDevice(name) },
        onRemoveDevice = { device -> viewModel.removePairedDevice(device) },
        onSignInClick = {
          onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = { photoRefreshKey += 1 },
            onAuthError = { onExitGuestToSignIn() },
            scope = scope,
            onAuthCancelled = {},
          )
        },
      )
    }
  }
}
