package dev.ehssan.ehssanslist

import org.json.JSONObject
import java.net.URLEncoder

/** Blogger API v3 — publishing to Ehssan's own blog. Needs an OAuth access token with the
 *  https://www.googleapis.com/auth/blogger scope (see Auth.kt). */
object Blogger {

    /** Call from a background thread. Resolves the numeric blog ID once from the blog's URL. */
    fun resolveBlogId(accessToken: String, blogUrl: String): String {
        val url = "https://www.googleapis.com/blogger/v3/blogs/byurl?url=" + URLEncoder.encode(blogUrl, "UTF-8")
        val json = Http.getJson(url, mapOf("Authorization" to "Bearer $accessToken"))
        return json.getString("id")
    }

    /** Call from a background thread. Returns the published post's public URL. */
    fun publishPost(accessToken: String, blogId: String, title: String, contentHtml: String, isDraft: Boolean): String {
        val url = "https://www.googleapis.com/blogger/v3/blogs/$blogId/posts?isDraft=$isDraft"
        val body = JSONObject()
            .put("kind", "blogger#post")
            .put("title", title)
            .put("content", contentHtml)
        val resp = Http.postJson(url, body, mapOf("Authorization" to "Bearer $accessToken"))
        return resp.optString("url", "")
    }
}
