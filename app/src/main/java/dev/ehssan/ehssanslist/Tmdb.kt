package dev.ehssan.ehssanslist

import java.net.URLEncoder

data class MovieMatch(
    val id: Int,
    val title: String,
    val year: String,
    val posterUrl: String?,
    val genreIds: List<Int> = emptyList()
)

/** The Movie Database (themoviedb.org) — free API key, used for poster + title + year. */
object Tmdb {

    // TMDb's movie genre list is a small, stable, global set that essentially never changes —
    // hardcoded here to avoid an extra network round-trip just to label things like "Action".
    private val GENRE_NAMES = mapOf(
        28 to "Action", 12 to "Adventure", 16 to "Animation", 35 to "Comedy", 80 to "Crime",
        99 to "Documentary", 18 to "Drama", 10751 to "Family", 14 to "Fantasy", 36 to "History",
        27 to "Horror", 10402 to "Music", 9648 to "Mystery", 10749 to "Romance",
        878 to "Science Fiction", 10770 to "TV Movie", 53 to "Thriller", 10752 to "War", 37 to "Western"
    )

    fun genreNames(ids: List<Int>): List<String> = ids.mapNotNull { GENRE_NAMES[it] }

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
            val genreIdsArr = r.optJSONArray("genre_ids")
            val genreIds = mutableListOf<Int>()
            if (genreIdsArr != null) for (j in 0 until genreIdsArr.length()) genreIds.add(genreIdsArr.optInt(j))
            out.add(
                MovieMatch(
                    id = r.optInt("id"),
                    title = r.optString("title"),
                    year = if (releaseDate.length >= 4) releaseDate.substring(0, 4) else "",
                    posterUrl = if (posterPath.isNotBlank()) "https://image.tmdb.org/t/p/w500$posterPath" else null,
                    genreIds = genreIds
                )
            )
        }
        return out
    }
}
