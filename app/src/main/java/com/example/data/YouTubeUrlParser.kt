package com.example.data

object YouTubeUrlParser {

    private val URL_IN_TEXT_REGEX = Regex(
        """https?://[^\s<>"{}|\\^`\[\]]+""",
        RegexOption.IGNORE_CASE
    )

    private val YOUTUBE_ID_PATTERNS = listOf(
        // youtu.be/VIDEO_ID
        Regex("""(?:https?://)?(?:www\.)?youtu\.be/([A-Za-z0-9_-]{11})(?:[?&#/]|$)"""),
        // youtube.com/watch?v=VIDEO_ID or m.youtube.com/watch?v=VIDEO_ID
        Regex("""(?:https?://)?(?:www\.|m\.|music\.)?youtube\.com/watch\?(?:[^#]*&)?v=([A-Za-z0-9_-]{11})(?:[&#]|$)"""),
        // youtube.com/shorts/VIDEO_ID, /live/VIDEO_ID, /embed/VIDEO_ID, /v/VIDEO_ID
        Regex("""(?:https?://)?(?:www\.|m\.)?youtube\.com/(?:shorts|live|embed|v)/([A-Za-z0-9_-]{11})(?:[?&#/]|$)""")
    )

    data class ParsedYouTubeUrl(
        val videoId: String,
        val canonicalUrl: String,
        val originalUrl: String,
        val thumbnailUrl: String
    )

    fun extractFirstUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val trimmed = text.trim()
        val match = URL_IN_TEXT_REGEX.find(trimmed)
        val candidate = match?.value ?: trimmed
        return if (extractVideoId(candidate) != null) candidate else null
    }

    fun extractVideoId(input: String?): String? {
        if (input.isNullOrBlank()) return null
        val trimmed = input.trim()
        for (pattern in YOUTUBE_ID_PATTERNS) {
            val match = pattern.find(trimmed)
            if (match != null) {
                return match.groupValues[1]
            }
        }
        return null
    }

    fun parse(input: String?): ParsedYouTubeUrl? {
        val raw = input?.trim().orEmpty()
        val candidate = URL_IN_TEXT_REGEX.find(raw)?.value ?: raw
        val videoId = extractVideoId(candidate) ?: return null
        return ParsedYouTubeUrl(
            videoId = videoId,
            canonicalUrl = "https://www.youtube.com/watch?v=$videoId",
            originalUrl = candidate,
            thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        )
    }
}
