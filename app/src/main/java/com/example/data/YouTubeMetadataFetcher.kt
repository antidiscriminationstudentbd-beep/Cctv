package com.example.data

import android.util.Log
import com.example.model.VideoMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private const val TAG = "YouTubeMetadataFetcher"

class YouTubeMetadataFetcher(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()
) {
    suspend fun fetchMetadata(parsed: YouTubeUrlParser.ParsedYouTubeUrl): VideoMetadata =
        withContext(Dispatchers.IO) {
            var title = "YouTube Video (${parsed.videoId})"
            var channelName = "YouTube Channel"
            var thumbnailUrl = parsed.thumbnailUrl
            var descriptionSnippet = ""
            var transcriptSnippet = ""

            // 1. Official YouTube oEmbed API (fast, reliable public metadata)
            try {
                val encodedUrl = URLEncoder.encode(parsed.canonicalUrl, "UTF-8")
                val oembedUrl = "https://www.youtube.com/oembed?url=$encodedUrl&format=json"
                val request = Request.Builder()
                    .url(oembedUrl)
                    .header("User-Agent", "Mozilla/5.0 (Android) ClipAudit/1.0")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val body = response.body?.string().orEmpty()
                        if (body.isNotBlank()) {
                            val json = JSONObject(body)
                            title = json.optString("title", title).ifBlank { title }
                            channelName = json.optString("author_name", channelName).ifBlank { channelName }
                            thumbnailUrl = json.optString("thumbnail_url", thumbnailUrl).ifBlank { thumbnailUrl }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "oEmbed lookup failed for ${parsed.videoId}", e)
            }

            // 2. Best-effort public watch page inspection for description & captions
            try {
                val watchRequest = Request.Builder()
                    .url(parsed.canonicalUrl)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Accept-Language", "en-US,en;q=0.9,bn;q=0.8")
                    .build()
                client.newCall(watchRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val html = response.body?.string().orEmpty()
                        val playerJson = extractPlayerResponseJson(html)
                        if (playerJson != null) {
                            val videoDetails = playerJson.optJSONObject("videoDetails")
                            if (videoDetails != null) {
                                val detailedTitle = videoDetails.optString("title", "")
                                if (detailedTitle.isNotBlank()) title = detailedTitle
                                val author = videoDetails.optString("author", "")
                                if (author.isNotBlank()) channelName = author
                                descriptionSnippet = videoDetails.optString("shortDescription", "")
                                    .take(2500)
                            }
                            val captionUrl = extractBestCaptionUrl(playerJson)
                            if (captionUrl != null) {
                                transcriptSnippet = fetchCaptionText(captionUrl)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Watch page metadata lookup failed for ${parsed.videoId}", e)
            }

            VideoMetadata(
                videoId = parsed.videoId,
                canonicalUrl = parsed.canonicalUrl,
                originalUrl = parsed.originalUrl,
                title = title,
                channelName = channelName,
                thumbnailUrl = thumbnailUrl,
                descriptionSnippet = descriptionSnippet,
                transcriptSnippet = transcriptSnippet
            )
        }

    private fun extractPlayerResponseJson(html: String): JSONObject? {
        val marker = "var ytInitialPlayerResponse = "
        val startIdx = html.indexOf(marker)
        if (startIdx == -1) return null
        val jsonStart = startIdx + marker.length
        var depth = 0
        var inString = false
        var escaped = false
        for (i in jsonStart until html.length) {
            val c = html[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (c == '\\' && inString) {
                escaped = true
                continue
            }
            if (c == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (c == '{') depth++
                else if (c == '}') {
                    depth--
                    if (depth == 0) {
                        return try {
                            JSONObject(html.substring(jsonStart, i + 1))
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
            }
        }
        return null
    }

    private fun extractBestCaptionUrl(playerJson: JSONObject): String? {
        val tracks = playerJson
            .optJSONObject("captions")
            ?.optJSONObject("playerCaptionsTracklistRenderer")
            ?.optJSONArray("captionTracks") ?: return null
        if (tracks.length() == 0) return null

        var fallbackUrl: String? = null
        for (i in 0 until tracks.length()) {
            val track = tracks.optJSONObject(i) ?: continue
            val baseUrl = track.optString("baseUrl", "")
            if (baseUrl.isBlank()) continue
            val lang = track.optString("languageCode", "")
            if (lang.startsWith("bn") || lang.startsWith("en")) {
                return "$baseUrl&fmt=json3"
            }
            if (fallbackUrl == null) {
                fallbackUrl = "$baseUrl&fmt=json3"
            }
        }
        return fallbackUrl
    }

    private fun fetchCaptionText(url: String): String {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return ""
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return ""
                val json = JSONObject(body)
                val events = json.optJSONArray("events") ?: JSONArray()
                val sb = StringBuilder()
                for (i in 0 until events.length()) {
                    val event = events.optJSONObject(i) ?: continue
                    val segs = event.optJSONArray("segs") ?: continue
                    val startMs = event.optLong("tStartMs", -1L)
                    val line = buildString {
                        for (j in 0 until segs.length()) {
                            append(segs.optJSONObject(j)?.optString("utf8", "").orEmpty())
                        }
                    }.replace("\n", " ").trim()
                    if (line.isNotBlank()) {
                        if (startMs >= 0) {
                            val totalSec = startMs / 1000
                            val min = totalSec / 60
                            val sec = totalSec % 60
                            sb.append("[%02d:%02d] ".format(min, sec))
                        }
                        sb.append(line).append('\n')
                    }
                    if (sb.length >= 6000) break
                }
                sb.toString().take(6000)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Caption fetch failed", e)
            ""
        }
    }
}
