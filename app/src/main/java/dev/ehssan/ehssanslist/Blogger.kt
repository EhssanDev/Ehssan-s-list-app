package dev.ehssan.ehssanslist

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

data class BlogPost(val id: String, val title: String, val url: String, val thumbUrl: String?, val published: String)

/** Blogger API v3 — publishing to Ehssan's own blog. Needs an OAuth access token with the
 *  https://www.googleapis.com/auth/blogger scope (see Auth.kt). */
object Blogger {

    /** Call from a background thread. Resolves the numeric blog ID once from the blog's URL. */
    fun resolveBlogId(accessToken: String, blogUrl: String): String {
        val url = "https://www.googleapis.com/blogger/v3/blogs/byurl?url=" + URLEncoder.encode(blogUrl, "UTF-8")
        val json = Http.getJson(url, mapOf("Authorization" to "Bearer $accessToken"))
        return json.getString("id")
    }

    /** Call from a background thread. Returns the published post's public URL and its post ID. */
    fun publishPost(
        accessToken: String,
        blogId: String,
        title: String,
        contentHtml: String,
        isDraft: Boolean,
        labels: List<String> = emptyList()
    ): Pair<String, String> {
        val url = "https://www.googleapis.com/blogger/v3/blogs/$blogId/posts?isDraft=$isDraft"
        val body = JSONObject()
            .put("kind", "blogger#post")
            .put("title", title)
            .put("content", contentHtml)
        if (labels.isNotEmpty()) {
            body.put("labels", JSONArray(labels))
        }
        val resp = Http.postJson(url, body, mapOf("Authorization" to "Bearer $accessToken"))
        return resp.optString("url", "") to resp.optString("id", "")
    }

    /** Call from a background thread. Returns a page of posts (newest first) plus a token for the next page, if any. */
    fun listPosts(accessToken: String, blogId: String, pageToken: String? = null, maxResults: Int = 40): Pair<List<BlogPost>, String?> {
        val fields = URLEncoder.encode("nextPageToken,items(id,title,url,published,images)", "UTF-8")
        var url = "https://www.googleapis.com/blogger/v3/blogs/$blogId/posts?maxResults=$maxResults&fetchImages=true&fields=$fields"
        if (!pageToken.isNullOrBlank()) url += "&pageToken=" + URLEncoder.encode(pageToken, "UTF-8")
        val json = Http.getJson(url, mapOf("Authorization" to "Bearer $accessToken"))
        val items = json.optJSONArray("items") ?: JSONArray()
        val out = mutableListOf<BlogPost>()
        for (i in 0 until items.length()) {
            val p = items.getJSONObject(i)
            val images = p.optJSONArray("images")
            val thumb = if (images != null && images.length() > 0) images.getJSONObject(0).optString("url").ifBlank { null } else null
            out.add(
                BlogPost(
                    id = p.optString("id"),
                    title = p.optString("title"),
                    url = p.optString("url"),
                    thumbUrl = thumb,
                    published = p.optString("published", "")
                )
            )
        }
        val next = json.optString("nextPageToken", "").ifBlank { null }
        return out to next
    }

    /** Call from a background thread. Permanently deletes a post from the blog. */
    fun deletePost(accessToken: String, blogId: String, postId: String) {
        val url = "https://www.googleapis.com/blogger/v3/blogs/$blogId/posts/$postId"
        Http.delete(url, mapOf("Authorization" to "Bearer $accessToken"))
    }
}
