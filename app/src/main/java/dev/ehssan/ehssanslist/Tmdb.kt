package dev.ehssan.ehssanslist

import java.net.URLEncoder

data class MovieMatch(val id: Int, val title: String, val year: String, val posterUrl: String?)

/** The Movie Database (themoviedb.org) — free API key, used for poster + title + year. */
object Tmdb {

    /** Call from a background thread. */
    fun search(apiKey: String, query: String): List<MovieMatch> {
        val q = URLEncoder.encode(query, "UTF-8")
        val url = "https://api.themoviedb.org/3/search/movie?api_key=$apiKey&query=$q&include_adult=false"
        val json = Http.getJson(url)
        val results = json.optJSONArray("results") ?: return emptyList()
        val out = mutableListOf<MovieMatch>()
        for (i in 0 until results.length()) {
            val r = results.getJSONObject(i)
            val posterPath = r.optString("poster_path", "")
            val releaseDate = r.optString("release_date", "")
            out.add(
                MovieMatch(
                    id = r.optInt("id"),
                    title = r.optString("title"),
                    year = if (releaseDate.length >= 4) releaseDate.substring(0, 4) else "",
                    posterUrl = if (posterPath.isNotBlank()) "https://image.tmdb.org/t/p/w500$posterPath" else null
                )
            )
        }
        return out
    }
}
