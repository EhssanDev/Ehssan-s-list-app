package dev.ehssan.ehssanslist

import java.net.URLEncoder

data class VideoMatch(val videoId: String, val title: String, val thumbUrl: String?)

/** YouTube Data API v3 — used only to find the trailer's video ID. */
object YouTube {

    /** Call from a background thread. */
    fun searchTrailer(apiKey: String, query: String): List<VideoMatch> {
        val q = URLEncoder.encode("$query trailer", "UTF-8")
        val url = "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&maxResults=6&q=$q&key=$apiKey"
        val json = Http.getJson(url)
        val items = json.optJSONArray("items") ?: return emptyList()
        val out = mutableListOf<VideoMatch>()
        for (i in 0 until items.length()) {
            val item = items.getJSONObject(i)
            val id = item.optJSONObject("id")?.optString("videoId") ?: continue
            val snippet = item.optJSONObject("snippet")
            val title = snippet?.optString("title") ?: ""
            val thumb = snippet?.optJSONObject("thumbnails")?.optJSONObject("default")?.optString("url")
            out.add(VideoMatch(id, title, thumb))
        }
        return out
    }
}
