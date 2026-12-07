package dev.ehssan.ehssanslist

import android.content.Context

object Prefs {
    private const val FILE = "ehssanslist_prefs"
    private const val KEY_TMDB = "tmdb_key"
    private const val KEY_YOUTUBE = "youtube_key"
    private const val KEY_BLOG_URL = "blog_url"
    private const val KEY_BLOG_ID = "blog_id"

    private fun p(ctx: Context) = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun getTmdbKey(ctx: Context): String? = p(ctx).getString(KEY_TMDB, null)
    fun setTmdbKey(ctx: Context, v: String?) { p(ctx).edit().putString(KEY_TMDB, v).apply() }

    fun getYoutubeKey(ctx: Context): String? = p(ctx).getString(KEY_YOUTUBE, null)
    fun setYoutubeKey(ctx: Context, v: String?) { p(ctx).edit().putString(KEY_YOUTUBE, v).apply() }

    fun getBlogUrl(ctx: Context): String = p(ctx).getString(KEY_BLOG_URL, "https://www.ehssanslist.com/") ?: "https://www.ehssanslist.com/"
    fun setBlogUrl(ctx: Context, v: String) { p(ctx).edit().putString(KEY_BLOG_URL, v).apply() }

    fun getBlogId(ctx: Context): String? = p(ctx).getString(KEY_BLOG_ID, null)
    fun setBlogId(ctx: Context, v: String?) { p(ctx).edit().putString(KEY_BLOG_ID, v).apply() }

    fun isConfigured(ctx: Context): Boolean =
        !getTmdbKey(ctx).isNullOrBlank() && !getYoutubeKey(ctx).isNullOrBlank()
}
