package dev.ehssan.ehssanslist

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class PublishedPost(val title: String, val url: String, val posterUrl: String?, val publishedAt: Long, val postId: String = "")

/** A small local record of what this app has published, purely for your own reference —
 *  nothing here is sent anywhere. Kept as a flat JSON array in SharedPreferences, newest first. */
object History {
    private const val FILE = "ehssanslist_history"
    private const val KEY = "posts"
    private const val MAX = 50

    private fun p(ctx: Context) = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun add(ctx: Context, post: PublishedPost) {
        val list = all(ctx).toMutableList()
        list.add(0, post)
        while (list.size > MAX) list.removeAt(list.size - 1)
        save(ctx, list)
    }

    fun all(ctx: Context): List<PublishedPost> {
        val raw = p(ctx).getString(KEY, null) ?: return emptyList()
        val arr = JSONArray(raw)
        val out = mutableListOf<PublishedPost>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                PublishedPost(
                    title = o.optString("title"),
                    url = o.optString("url"),
                    posterUrl = o.optString("posterUrl").ifBlank { null },
                    publishedAt = o.optLong("publishedAt"),
                    postId = o.optString("postId")
                )
            )
        }
        return out
    }

    private fun save(ctx: Context, list: List<PublishedPost>) {
        val arr = JSONArray()
        for (post in list) {
            arr.put(
                JSONObject()
                    .put("title", post.title)
                    .put("url", post.url)
                    .put("posterUrl", post.posterUrl ?: "")
                    .put("publishedAt", post.publishedAt)
                    .put("postId", post.postId)
            )
        }
        p(ctx).edit().putString(KEY, arr.toString()).apply()
    }
}
