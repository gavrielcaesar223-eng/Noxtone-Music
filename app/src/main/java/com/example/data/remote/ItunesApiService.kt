package com.example.data.remote

import com.example.data.model.MediaType
import com.example.data.model.Track
import com.example.data.model.sanitizeFirestoreId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ItunesCatalogClient(
  private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(15, TimeUnit.SECONDS)
    .build(),
) {
  suspend fun search(
    term: String,
    entity: String = "song",
    limit: Int = 25,
  ): List<Track> = withContext(Dispatchers.IO) {
    val encodedTerm = URLEncoder.encode(term.trim(), "UTF-8")
    val url = "https://itunes.apple.com/search?term=$encodedTerm&media=music&entity=$entity&limit=$limit&country=US"
    val request = Request.Builder()
      .url(url)
      .header("Accept", "application/json")
      .build()

    okHttpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) return@withContext emptyList()
      val body = response.body?.string().orEmpty()
      if (body.isBlank()) return@withContext emptyList()
      parseSearchResults(body, fallbackEntity = entity)
    }
  }

  suspend fun fetchTopChartSongs(limit: Int = 25): List<Track> = withContext(Dispatchers.IO) {
    val url = "https://itunes.apple.com/us/rss/topsongs/limit=$limit/json"
    val request = Request.Builder()
      .url(url)
      .header("Accept", "application/json")
      .build()

    okHttpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) return@withContext emptyList()
      val body = response.body?.string().orEmpty()
      if (body.isBlank()) return@withContext emptyList()
      parseRssTopSongs(body)
    }
  }

  private fun parseSearchResults(jsonString: String, fallbackEntity: String): List<Track> {
    val root = runCatching { JSONObject(jsonString) }.getOrNull() ?: return emptyList()
    val results = root.optJSONArray("results") ?: return emptyList()
    val tracks = mutableListOf<Track>()

    for (i in 0 until results.length()) {
      val item = results.optJSONObject(i) ?: continue
      val rawTrackId = item.optLong("trackId", 0L)
      if (rawTrackId == 0L) continue
      val title = item.optString("trackName").trim()
      val artist = item.optString("artistName").trim()
      if (title.isBlank() || artist.isBlank()) continue

      val previewUrl = upgradeToHttps(item.optString("previewUrl"))
      if (previewUrl.isBlank()) continue

      val artworkRaw = item.optString("artworkUrl100")
      val artworkUrl = upgradeArtwork(artworkRaw)
      val kind = item.optString("kind")
      val isVideo = kind.equals("music-video", ignoreCase = true) ||
        fallbackEntity.equals("musicVideo", ignoreCase = true)

      val artistId = item.optLong("artistId", 0L).takeIf { it > 0L }?.toString()
        ?: sanitizeFirestoreId(artist.lowercase())

      tracks.add(
        Track(
          trackId = sanitizeFirestoreId(rawTrackId.toString()),
          title = title.take(160),
          artist = artist.take(160),
          album = item.optString("collectionName").trim().take(160),
          artworkUrl = artworkUrl.take(500),
          previewUrl = previewUrl.take(500),
          mediaType = if (isVideo) MediaType.MUSIC_VIDEO else MediaType.SONG,
          genre = item.optString("primaryGenreName").trim().take(80),
          durationMs = item.optInt("trackTimeMillis", 30000).coerceIn(0, 3_600_000),
          artistId = sanitizeFirestoreId(artistId),
        )
      )
    }
    return tracks
  }

  private fun parseRssTopSongs(jsonString: String): List<Track> {
    val root = runCatching { JSONObject(jsonString) }.getOrNull() ?: return emptyList()
    val feed = root.optJSONObject("feed") ?: return emptyList()
    val entries = feed.optJSONArray("entry") ?: return emptyList()
    val tracks = mutableListOf<Track>()

    for (i in 0 until entries.length()) {
      val entry = entries.optJSONObject(i) ?: continue
      val title = entry.optJSONObject("im:name")?.optString("label")?.trim().orEmpty()
      val artist = entry.optJSONObject("im:artist")?.optString("label")?.trim().orEmpty()
      if (title.isBlank() || artist.isBlank()) continue

      val idObj = entry.optJSONObject("id")
      val rawId = idObj?.optJSONObject("attributes")?.optString("im:id").orEmpty()
      if (rawId.isBlank()) continue

      val links = entry.optJSONArray("link")
      var previewUrl = ""
      var durationMs = 30000
      if (links != null) {
        for (j in 0 until links.length()) {
          val link = links.optJSONObject(j) ?: continue
          val attrs = link.optJSONObject("attributes") ?: continue
          if (attrs.optString("rel") == "enclosure") {
            previewUrl = upgradeToHttps(attrs.optString("href"))
            val durObj = link.optJSONObject("im:duration")
            val parsedDur = durObj?.optString("label")?.toIntOrNull()
            if (parsedDur != null && parsedDur > 0) {
              durationMs = parsedDur
            }
          }
        }
      }
      if (previewUrl.isBlank()) continue

      val images = entry.optJSONArray("im:image")
      var bestArtwork = ""
      if (images != null && images.length() > 0) {
        val last = images.optJSONObject(images.length() - 1)
        bestArtwork = upgradeArtwork(last?.optString("label").orEmpty())
      }

      val album = entry.optJSONObject("im:collection")
        ?.optJSONObject("im:name")
        ?.optString("label")
        ?.trim()
        .orEmpty()

      val genre = entry.optJSONObject("category")
        ?.optJSONObject("attributes")
        ?.optString("label")
        ?.trim()
        .orEmpty()

      tracks.add(
        Track(
          trackId = sanitizeFirestoreId(rawId),
          title = title.take(160),
          artist = artist.take(160),
          album = album.take(160),
          artworkUrl = bestArtwork.take(500),
          previewUrl = previewUrl.take(500),
          mediaType = MediaType.SONG,
          genre = genre.take(80),
          durationMs = durationMs.coerceIn(0, 3_600_000),
          artistId = sanitizeFirestoreId(artist.lowercase()),
        )
      )
    }
    return tracks
  }

  private fun upgradeToHttps(raw: String): String {
    val trimmed = raw.trim()
    return if (trimmed.startsWith("http://")) {
      "https://" + trimmed.removePrefix("http://")
    } else {
      trimmed
    }
  }

  private fun upgradeArtwork(raw: String): String {
    val https = upgradeToHttps(raw)
    if (https.isBlank()) return ""
    return https
      .replace("100x100bb", "600x600bb")
      .replace("170x170bb", "600x600bb")
      .replace("60x60bb", "600x600bb")
      .replace("55x55bb", "600x600bb")
  }
}
