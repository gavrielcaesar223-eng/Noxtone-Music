package com.example.data.remote

import com.example.data.model.BrowseCategory
import com.example.data.model.MoodShelfItem
import com.example.data.model.Track
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

class CatalogRepository(
  private val client: ItunesCatalogClient = ItunesCatalogClient(),
) {
  val moodShelves: List<MoodShelfItem> = listOf(
    MoodShelfItem(
      id = "focus",
      title = "Deep Focus",
      subtitle = "Minimal piano & ambient flow",
      query = "ambient focus piano instrumental",
      drawableResName = "focus",
    ),
    MoodShelfItem(
      id = "night",
      title = "Midnight Drift",
      subtitle = "Late-night synth & lo-fi",
      query = "synthwave midnight chill electronic",
      drawableResName = "night",
    ),
    MoodShelfItem(
      id = "energy",
      title = "High Voltage",
      subtitle = "Upbeat dance & alt pop",
      query = "electronic dance hits upbeat",
      drawableResName = "energy",
    ),
  )

  val browseCategories: List<BrowseCategory> = listOf(
    BrowseCategory("pop", "Pop", "pop hits 2026", 0),
    BrowseCategory("indie", "Indie", "indie alternative", 1),
    BrowseCategory("hiphop", "Hip-Hop", "hip hop rap", 2),
    BrowseCategory("electronic", "Electronic", "electronic house synth", 3),
    BrowseCategory("rnb", "R&B Soul", "rnb soul smooth", 4),
    BrowseCategory("lofi", "Lo-Fi", "lofi chill beats", 5),
    BrowseCategory("rock", "Alternative", "alternative rock", 1),
    BrowseCategory("jazz", "Jazz", "modern jazz instrumental", 0),
  )

  suspend fun loadHomeFeed(): HomeFeedData = coroutineScope {
    val topDeferred = async {
      runCatching { client.fetchTopChartSongs(limit = 20) }.getOrDefault(emptyList())
    }
    val videosDeferred = async {
      runCatching { client.search("official music video", entity = "musicVideo", limit = 16) }
        .getOrDefault(emptyList())
    }
    val chillDeferred = async {
      runCatching { client.search("tame impala frank ocean weeknd", entity = "song", limit = 12) }
        .getOrDefault(emptyList())
    }

    val topSongs = topDeferred.await().ifEmpty {
      runCatching { client.search("top hits pop", entity = "song", limit = 20) }.getOrDefault(emptyList())
    }
    val videos = videosDeferred.await()
    val curated = chillDeferred.await()

    HomeFeedData(
      topTracks = topSongs,
      trendingVideos = videos,
      curatedTracks = curated.ifEmpty { topSongs.take(10) },
    )
  }

  suspend fun searchSongs(query: String, limit: Int = 24): List<Track> {
    if (query.isBlank()) return emptyList()
    return runCatching { client.search(query, entity = "song", limit = limit) }
      .getOrDefault(emptyList())
  }

  suspend fun searchVideos(query: String, limit: Int = 20): List<Track> {
    if (query.isBlank()) return emptyList()
    return runCatching { client.search(query, entity = "musicVideo", limit = limit) }
      .getOrDefault(emptyList())
  }

  suspend fun loadVideosFeed(genreQuery: String): List<Track> {
    val term = if (genreQuery.equals("All", ignoreCase = true)) {
      "top music video"
    } else {
      "$genreQuery music video"
    }
    return runCatching { client.search(term, entity = "musicVideo", limit = 24) }
      .getOrDefault(emptyList())
  }

  suspend fun loadArtistCatalog(artistName: String): Pair<List<Track>, List<Track>> = coroutineScope {
    val songsDeferred = async {
      runCatching { client.search(artistName, entity = "song", limit = 18) }.getOrDefault(emptyList())
    }
    val videosDeferred = async {
      runCatching { client.search(artistName, entity = "musicVideo", limit = 12) }.getOrDefault(emptyList())
    }
    songsDeferred.await() to videosDeferred.await()
  }

  suspend fun findMatchingVideo(track: Track): Track? {
    if (track.isVideo) return track
    val candidates = runCatching {
      client.search("${track.title} ${track.artist}", entity = "musicVideo", limit = 5)
    }.getOrDefault(emptyList())
    return candidates.firstOrNull {
      it.title.contains(track.title.substringBefore("(").trim(), ignoreCase = true) ||
        it.artist.contains(track.artist, ignoreCase = true)
    } ?: candidates.firstOrNull()
  }
}

data class HomeFeedData(
  val topTracks: List<Track> = emptyList(),
  val trendingVideos: List<Track> = emptyList(),
  val curatedTracks: List<Track> = emptyList(),
)
