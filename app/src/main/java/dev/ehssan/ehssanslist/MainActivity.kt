package dev.ehssan.ehssanslist

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import coil.load
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlin.concurrent.thread

/**
 * Flow: type an English movie title -> pick the right TMDb match -> enter your rating (out of
 * 10) and an optional suffix like "(again)" -> pick the trailer from YouTube search results ->
 * review the composed title (editable) with a poster preview -> publish. The post title ends up
 * exactly like the existing ones: "<Title> <year> <suffix> <rating>/10 [<videoId>]", with the
 * poster image + a matching heading as the body. A local, on-device "history" screen remembers
 * what was published so far, purely for your own reference.
 */
class MainActivity : AppCompatActivity() {

    private enum class Step { SETTINGS, SEARCH, DETAILS, TRAILER, REVIEW, PUBLISHING, DONE, HISTORY }
    private var step = Step.SEARCH
    private var settingsReturnStep = Step.SEARCH

    // picked-so-far state
    private var searchResults: List<MovieMatch> = emptyList()
    private var selectedMovie: MovieMatch? = null
    private var ratingInput: String = ""
    private var suffixInput: String = ""
    private var trailerResults: List<VideoMatch> = emptyList()
    private var selectedVideoId: String? = null
    private var pendingTitleLine: String? = null
    private var pendingLabelsInput: String? = null
    private var pendingPublishLabels: List<String> = emptyList()
    private var lastError: String? = null
    private var lastPostUrl: String? = null
    private var searchQueryHolder = ""

    // live "Posts" (Blogger-backed) management screen state
    private var livePosts: List<BlogPost>? = null
    private var postsLoading = false
    private var postsError: String? = null
    private var nextPageToken: String? = null

    private val cBg = 0xFF0E1116.toInt()
    private val cSurface = 0xFF171B22.toInt()
    private val cOnSurface = 0xFFF2F4F7.toInt()
    private val cOnSurfaceVariant = 0xFFB7BFCB.toInt()
    private val cOnSurfaceMuted = 0xFF7E8795.toInt()
    private val cPrimary = 0xFF5B8DEF.toInt()
    private val cDanger = 0xFFE5584D.toInt()

    private lateinit var signInLauncher: ActivityResultLauncher<Intent>
    private lateinit var consentLauncher: ActivityResultLauncher<Intent>

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(text: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextColor(color)
        t.textSize = sizeSp
        if (bold) t.setTypeface(t.typeface, Typeface.BOLD)
        return t
    }

    private fun materialButton(text: String, iconRes: Int? = null, enabled: Boolean = true, onClick: () -> Unit): MaterialButton {
        val b = MaterialButton(this)
        b.text = text
        iconRes?.let { b.setIconResource(it) }
        b.isEnabled = enabled
        b.setOnClickListener { onClick() }
        return b
    }

    private fun textField(hint: String, prefill: String = "", imeInputType: Int? = null): Pair<TextInputLayout, TextInputEditText> {
        val til = TextInputLayout(this)
        til.hint = hint
        til.boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
        val et = TextInputEditText(til.context)
        et.setText(prefill)
        imeInputType?.let { et.inputType = it }
        til.addView(et)
        return til to et
    }

    /** A bare card used for list rows: a thumbnail + text, with a ripple when clickable. */
    private fun rowCard(onClick: (() -> Unit)? = null, builder: LinearLayout.() -> Unit): MaterialCardView {
        val card = MaterialCardView(this)
        card.radius = dp(12).toFloat()
        card.cardElevation = 0f
        card.setCardBackgroundColor(cSurface)
        card.isClickable = onClick != null
        card.isFocusable = onClick != null
        onClick?.let { cb -> card.setOnClickListener { cb() } }
        val inner = LinearLayout(this)
        inner.orientation = LinearLayout.HORIZONTAL
        inner.setPadding(dp(10), dp(10), dp(10), dp(10))
        inner.builder()
        card.addView(inner)
        return card
    }

    private fun posterThumb(url: String?, widthDp: Int, heightDp: Int): ImageView {
        val iv = ImageView(this)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.layoutParams = LinearLayout.LayoutParams(dp(widthDp), dp(heightDp))
        if (url != null) {
            iv.load(url) {
                placeholder(R.drawable.ic_image_placeholder)
                error(R.drawable.ic_image_placeholder)
                crossfade(true)
            }
        } else {
            iv.setImageResource(R.drawable.ic_image_placeholder)
        }
        return iv
    }

    private fun posterPreview(url: String?): View {
        val card = MaterialCardView(this)
        card.radius = dp(14).toFloat()
        card.cardElevation = 0f
        card.setCardBackgroundColor(cSurface)
        val iv = ImageView(this)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(260))
        if (url != null) {
            iv.load(url) {
                placeholder(R.drawable.ic_image_placeholder)
                error(R.drawable.ic_image_placeholder)
                crossfade(true)
            }
        } else {
            iv.setImageResource(R.drawable.ic_image_placeholder)
        }
        card.addView(iv)
        return card
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    /** A Toast truncates and auto-dismisses — not enough to read a full API error body.
     *  This shows it whole, selectable, so it can be copied and sent for diagnosis. */
    private fun showError(title: String, message: String) {
        val tv = TextView(this)
        tv.text = message
        tv.setTextIsSelectable(true)
        tv.setPadding(dp(20), dp(16), dp(20), dp(16))
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(tv)
            .setPositiveButton("حسناً", null)
            .show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        signInLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val account = Auth.fromSignInResult(result.data)
            if (account == null) {
                val code = Auth.lastErrorCode
                toast(if (code != null) "تسجيل الدخول فشل (كود $code)" else "تسجيل الدخول ما تم")
            }
            render()
        }
        consentLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            // user granted the Blogger scope; retry whatever needed the token
            pendingTitleLine?.let { doPublish(it, pendingPublishLabels) }
        }

        render()
    }

    override fun onResume() {
        super.onResume()
        if (step == Step.SETTINGS) render()
    }

    private fun needsSettings(): Boolean = !Prefs.isConfigured(this) || Auth.lastAccount(this) == null

    private fun render() {
        if (step != Step.PUBLISHING && step != Step.DONE && step != Step.SETTINGS && needsSettings()) {
            settingsReturnStep = step
            step = Step.SETTINGS
        }
        when (step) {
            Step.SETTINGS -> showSettings()
            Step.SEARCH -> showSearch()
            Step.DETAILS -> showDetails()
            Step.TRAILER -> showTrailer()
            Step.REVIEW -> showReview()
            Step.PUBLISHING -> showPublishing()
            Step.DONE -> showDone()
            Step.HISTORY -> showHistory()
        }
    }

    private fun scaffold(title: String, showBack: Boolean, onBack: (() -> Unit)? = null, builder: LinearLayout.() -> Unit) {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(cBg)

        val toolbar = MaterialToolbar(this)
        toolbar.title = title
        toolbar.setTitleTextColor(cOnSurface)
        toolbar.setBackgroundColor(cSurface)
        if (showBack) {
            toolbar.setNavigationIcon(R.drawable.ic_back)
            toolbar.setNavigationOnClickListener { onBack?.invoke() }
        }
        toolbar.inflateMenu(R.menu.main_menu)
        toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_settings -> { settingsReturnStep = step; step = Step.SETTINGS; render() }
                R.id.action_history -> { step = Step.HISTORY; render() }
            }
            true
        }
        root.addView(toolbar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val sv = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(20), dp(20), dp(24))
        col.builder()
        sv.addView(col)
        root.addView(sv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
    }

    // ---------------- Settings ----------------

    private fun showSettings() {
        val canGoBack = Prefs.isConfigured(this) && Auth.lastAccount(this) != null
        scaffold("الإعدادات", showBack = canGoBack, onBack = { step = settingsReturnStep; render() }) {
            addView(label("إعداد لمرة وحدة قبل أول استخدام", 13f, cOnSurfaceVariant).also { it.setPadding(0, 0, 0, dp(20)) })

            val (tmdbTil, tmdbEt) = textField("مفتاح TMDb API", prefill = tmdbKey ?: "")
            addView(label("مفتاح TMDb (للغلاف والعنوان)", 12.5f, cOnSurfaceMuted))
            addView(tmdbTil, lp())

            val (ytTil, ytEt) = textField("مفتاح YouTube Data API", prefill = youtubeKey ?: "")
            addView(label("مفتاح YouTube Data API (للتريلر)", 12.5f, cOnSurfaceMuted).also { it.setPadding(0, dp(14), 0, 0) })
            addView(ytTil, lp())

            addView(materialButton("حفظ المفاتيح") {
                tmdbKey = tmdbEt.text.toString().trim()
                youtubeKey = ytEt.text.toString().trim()
                toast("تم الحفظ")
                render()
            }, lp().also { it.topMargin = dp(16) })

            val account = Auth.lastAccount(this@MainActivity)
            addView(label("حساب جوجل (للنشر على المدونة)", 12.5f, cOnSurfaceMuted).also { it.setPadding(0, dp(24), 0, 0) })
            if (account != null) {
                addView(rowCard {
                    orientation = LinearLayout.VERTICAL
                    addView(label("مسجل الدخول: ${account.email}", 13f, 0xFF4CD37A.toInt()))
                }, lp().also { it.topMargin = dp(8) })
                addView(materialButton("تسجيل خروج", iconRes = R.drawable.ic_logout) {
                    Auth.client(this@MainActivity).signOut().addOnCompleteListener { render() }
                }, lp().also { it.topMargin = dp(10) })
            } else {
                addView(materialButton("تسجيل الدخول بجوجل") {
                    signInLauncher.launch(Auth.client(this@MainActivity).signInIntent)
                }, lp().also { it.topMargin = dp(8) })
            }

            if (Prefs.isConfigured(this@MainActivity) && account != null) {
                addView(materialButton("متابعة") { step = settingsReturnStep; render() }, lp().also { it.topMargin = dp(20) })
            }
        }
    }

    // ---------------- Search ----------------

    private fun showSearch() {
        scaffold(getString(R.string.app_name), showBack = false) {
            val (til, et) = textField("اسم الفيلم بالإنجليزي", prefill = searchQueryHolder)
            addView(til, lp())

            addView(materialButton("بحث", iconRes = R.drawable.ic_search) {
                val q = et.text.toString().trim()
                if (q.isBlank()) return@materialButton
                searchQueryHolder = q
                runSearch(q)
            }, lp().also { it.topMargin = dp(12) })

            if (searchResults.isNotEmpty()) {
                addView(label("اختر الفيلم الصح", 12.5f, cOnSurfaceMuted).also { it.setPadding(0, dp(20), 0, dp(8)) })
                for (m in searchResults) {
                    addView(movieRow(m) {
                        selectedMovie = m
                        ratingInput = ""
                        suffixInput = ""
                        selectedVideoId = null
                        pendingTitleLine = null
                        pendingLabelsInput = null
                        step = Step.DETAILS
                        render()
                    }, lp().also { it.topMargin = dp(8) })
                }
            }
        }
    }

    private fun movieRow(m: MovieMatch, onClick: () -> Unit): View {
        return rowCard(onClick = onClick) {
            gravity = Gravity.CENTER_VERTICAL
            addView(posterThumb(m.posterUrl, widthDp = 46, heightDp = 69))
            val titleText = if (m.year.isNotBlank()) "${m.title} (${m.year})" else m.title
            addView(
                label(titleText, 14f, cOnSurface),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).also { it.marginStart = dp(12) }
            )
        }
    }

    private fun runSearch(query: String) {
        val key = tmdbKey ?: return
        toast("يبحث...")
        thread {
            try {
                val results = Tmdb.search(key, query)
                runOnUiThread { searchResults = results; render() }
            } catch (e: Exception) {
                runOnUiThread { showError("فشل البحث", e.message ?: "خطأ غير معروف") }
            }
        }
    }

    // ---------------- Details (rating + suffix) ----------------

    private fun showDetails() {
        val m = selectedMovie ?: run { step = Step.SEARCH; render(); return }
        scaffold(if (m.year.isNotBlank()) "${m.title} (${m.year})" else m.title, showBack = true, onBack = { step = Step.SEARCH; render() }) {
            addView(posterPreview(m.posterUrl).also {
                it.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(180))
            })

            val (ratingTil, ratingEt) = textField(
                "التقييم من 10 (مثلاً 8 أو 7.5)", prefill = ratingInput,
                imeInputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            )
            addView(label("تقييمك", 12.5f, cOnSurfaceMuted).also { it.setPadding(0, dp(18), 0, dp(4)) })
            addView(ratingTil, lp())

            val (suffixTil, suffixEt) = textField("نص إضافي اختياري، مثل (again) أو (3D)", prefill = suffixInput)
            addView(label("إضافة اختيارية", 12.5f, cOnSurfaceMuted).also { it.setPadding(0, dp(16), 0, dp(4)) })
            addView(suffixTil, lp())

            addView(materialButton("التالي: البحث عن التريلر") {
                ratingInput = ratingEt.text.toString().trim()
                suffixInput = suffixEt.text.toString().trim()
                if (ratingInput.isBlank()) { toast("حط تقييم أول"); return@materialButton }
                runTrailerSearch()
            }, lp().also { it.topMargin = dp(20) })
        }
    }

    private fun runTrailerSearch() {
        val key = youtubeKey ?: return
        val m = selectedMovie ?: return
        val query = if (m.year.isNotBlank()) "${m.title} ${m.year}" else m.title
        toast("يبحث عن التريلر...")
        thread {
            try {
                val results = YouTube.searchTrailer(key, query)
                runOnUiThread { trailerResults = results; selectedVideoId = null; step = Step.TRAILER; render() }
            } catch (e: Exception) {
                runOnUiThread { showError("فشل البحث عن التريلر", e.message ?: "خطأ غير معروف") }
            }
        }
    }

    // ---------------- Trailer pick ----------------

    private fun showTrailer() {
        scaffold("اختر التريلر", showBack = true, onBack = { step = Step.DETAILS; render() }) {
            if (trailerResults.isEmpty()) {
                addView(label("ما لقينا نتائج — تقدر تكمل بدون تريلر", 13f, cOnSurfaceMuted).also { it.setPadding(0, dp(16), 0, 0) })
            }
            for (v in trailerResults) {
                addView(videoRow(v) {
                    selectedVideoId = v.videoId
                    pendingTitleLine = null
                    pendingLabelsInput = null
                    step = Step.REVIEW
                    render()
                }, lp().also { it.topMargin = dp(8) })
            }

            addView(materialButton("نشر بدون تريلر") {
                selectedVideoId = null
                pendingTitleLine = null
                pendingLabelsInput = null
                step = Step.REVIEW
                render()
            }, lp().also { it.topMargin = dp(18) })
        }
    }

    private fun videoRow(v: VideoMatch, onClick: () -> Unit): View {
        return rowCard(onClick = onClick) {
            gravity = Gravity.CENTER_VERTICAL
            addView(posterThumb(v.thumbUrl, widthDp = 90, heightDp = 50))
            val col = LinearLayout(this@MainActivity)
            col.orientation = LinearLayout.VERTICAL
            col.setPadding(dp(10), 0, 0, 0)
            col.addView(label(v.title, 13.5f, cOnSurface))
            col.addView(label(v.videoId, 11f, cOnSurfaceMuted).also { it.setPadding(0, dp(4), 0, 0) })
            addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    // ---------------- Review before publish ----------------

    private fun showReview() {
        val movie = selectedMovie ?: run { step = Step.SEARCH; render(); return }
        scaffold("مراجعة قبل النشر", showBack = true, onBack = { step = Step.TRAILER; render() }) {
            addView(posterPreview(movie.posterUrl), lp())

            val (til, et) = textField("نص العنوان (تقدر تعدله)", prefill = pendingTitleLine ?: composeTitleLine())
            addView(til, lp().also { it.topMargin = dp(16) })

            val (labelsTil, labelsEt) = textField("التصنيفات Labels (مفصولة بفاصلة، مكتشفة تلقائياً)", prefill = pendingLabelsInput ?: defaultLabelsLine())
            addView(label("التصنيفات", 12.5f, cOnSurfaceMuted).also { it.setPadding(0, dp(16), 0, dp(4)) })
            addView(labelsTil, lp())

            addView(materialButton("نشر الآن", iconRes = R.drawable.ic_send) {
                val finalTitle = et.text.toString().trim()
                if (finalTitle.isBlank()) { toast("العنوان فاضي"); return@materialButton }
                pendingLabelsInput = labelsEt.text.toString().trim()
                val labelsList = pendingLabelsInput!!.split(",").map { it.trim() }.filter { it.isNotBlank() }
                step = Step.PUBLISHING
                render()
                doPublish(finalTitle, labelsList)
            }, lp().also { it.topMargin = dp(16) })
        }
    }

    private fun defaultLabelsLine(): String {
        val movie = selectedMovie ?: return ""
        return Tmdb.genreNames(movie.genreIds).joinToString(", ")
    }

    private fun composeTitleLine(): String {
        val movie = selectedMovie ?: return ""
        val year = movie.year
        val suffix = if (suffixInput.isNotBlank()) " $suffixInput" else ""
        val videoTag = selectedVideoId?.let { " [$it]" } ?: ""
        return buildString {
            append(movie.title)
            if (year.isNotBlank()) append(" $year")
            append(suffix)
            append(" ${ratingInput}/10")
            append(videoTag)
        }
    }

    // ---------------- Publishing ----------------

    private fun showPublishing() {
        scaffold("ينشر...", showBack = false) {
            val row = LinearLayout(this@MainActivity)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.addView(ProgressBar(this@MainActivity))
            row.addView(label("لحظات...", 15f, cOnSurface).also { it.setPadding(dp(12), 0, 0, 0) })
            addView(row, lp().also { it.topMargin = dp(60) })
        }
    }

    private fun showDone() {
        val err = lastError
        scaffold(if (err != null) "صار خطأ" else "نُشر بنجاح", showBack = false) {
            if (err != null) {
                addView(label(err, 13f, cDanger).also { it.setPadding(0, dp(4), 0, dp(20)) })
                addView(materialButton("حاول ثانية") { step = Step.REVIEW; render() })
            } else {
                selectedMovie?.posterUrl?.let { addView(posterPreview(it), lp().also { lp -> lp.bottomMargin = dp(16) }) }
                lastPostUrl?.let { url ->
                    addView(label(url, 13f, cPrimary).also { it.setPadding(0, 0, 0, dp(16)) })
                    addView(materialButton("افتح البوست") {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }, lp().also { it.bottomMargin = dp(10) })
                }
                addView(materialButton("فيلم جديد") {
                    selectedMovie = null; searchResults = emptyList(); searchQueryHolder = ""
                    trailerResults = emptyList(); selectedVideoId = null; lastError = null; lastPostUrl = null
                    pendingTitleLine = null; pendingLabelsInput = null
                    step = Step.SEARCH
                    render()
                })
            }
        }
    }

    private fun doPublish(titleLine: String, labels: List<String>) {
        pendingTitleLine = titleLine
        pendingPublishLabels = labels
        val account = Auth.lastAccount(this) ?: run { lastError = "لازم تسجل دخول بجوجل أول"; step = Step.DONE; render(); return }
        val androidAccount = account.account ?: run { lastError = "ما قدرت أجيب الحساب"; step = Step.DONE; render(); return }
        val movie = selectedMovie ?: return

        thread {
            try {
                val token = try {
                    Auth.fetchAccessToken(this, androidAccount)
                } catch (e: UserRecoverableAuthException) {
                    val consentIntent = e.intent
                    runOnUiThread {
                        if (consentIntent != null) consentLauncher.launch(consentIntent)
                        else toast("لازم موافقة إضافية بس ما قدرت أفتحها")
                    }
                    return@thread
                }

                var blogId = blogId
                if (blogId.isNullOrBlank()) {
                    blogId = Blogger.resolveBlogId(token, blogUrl)
                    this.blogId = blogId
                }

                val posterTag = movie.posterUrl?.let { "<img src=\"$it\" width=\"400\"/><br/>" } ?: ""
                val html = "$posterTag<h3>$titleLine</h3>"

                val (url, postId) = Blogger.publishPost(token, blogId!!, titleLine, html, isDraft = false, labels = labels)
                History.add(this, PublishedPost(titleLine, url, movie.posterUrl, System.currentTimeMillis(), postId))
                runOnUiThread {
                    lastError = null; lastPostUrl = url; step = Step.DONE
                    livePosts = null; nextPageToken = null; postsError = null // force a refetch next time Posts is opened
                    render()
                }
            } catch (e: Exception) {
                runOnUiThread { lastError = e.message ?: "خطأ غير معروف"; step = Step.DONE; render() }
            }
        }
    }

    // ---------------- Posts (live from the blog — view & delete) ----------------

    private fun showHistory() {
        if (livePosts == null && !postsLoading && postsError == null) loadPosts(reset = true)

        scaffold("المنشورات", showBack = true, onBack = { step = Step.SEARCH; render() }) {
            addView(materialButton("تحديث", iconRes = R.drawable.ic_history, enabled = !postsLoading) {
                livePosts = null; nextPageToken = null; postsError = null
                loadPosts(reset = true)
            }, lp())

            if (postsLoading) {
                val row = LinearLayout(this@MainActivity)
                row.gravity = Gravity.CENTER_VERTICAL
                row.addView(ProgressBar(this@MainActivity))
                row.addView(label("يحمّل المنشورات...", 13f, cOnSurfaceMuted).also { it.setPadding(dp(12), 0, 0, 0) })
                addView(row, lp().also { it.topMargin = dp(16) })
            }

            val posts = livePosts
            if (posts != null) {
                if (posts.isEmpty()) {
                    addView(label("ما فيه منشورات بالمدونة", 13f, cOnSurfaceMuted).also { it.setPadding(0, dp(16), 0, 0) })
                } else {
                    for (post in posts) {
                        addView(blogPostRow(post), lp().also { it.topMargin = dp(8) })
                    }
                }
                if (nextPageToken != null) {
                    addView(materialButton("تحميل المزيد", enabled = !postsLoading) { loadPosts(reset = false) }, lp().also { it.topMargin = dp(14) })
                }
            } else if (postsError != null) {
                addView(label(postsError!!, 13f, cDanger).also { it.setPadding(0, dp(16), 0, dp(10)) })
                addView(materialButton("إعادة المحاولة") { postsError = null; loadPosts(reset = true) })

                val local = History.all(this@MainActivity)
                if (local.isNotEmpty()) {
                    addView(label("آخر ما نشرته من هذا الجهاز (سجل محلي، بدون حذف)", 12f, cOnSurfaceMuted).also { it.setPadding(0, dp(24), 0, dp(8)) })
                    for (post in local) addView(historyRow(post), lp().also { it.topMargin = dp(8) })
                }
            }
        }
    }

    private fun loadPosts(reset: Boolean) {
        postsLoading = true
        postsError = null
        render()

        val account = Auth.lastAccount(this) ?: run { postsLoading = false; postsError = "لازم تسجل دخول بجوجل أول"; render(); return }
        val androidAccount = account.account ?: run { postsLoading = false; postsError = "ما قدرت أجيب الحساب"; render(); return }

        thread {
            try {
                val token = Auth.fetchAccessToken(this, androidAccount)
                var bId = blogId
                if (bId.isNullOrBlank()) {
                    bId = Blogger.resolveBlogId(token, blogUrl)
                    blogId = bId
                }
                val (posts, next) = Blogger.listPosts(token, bId!!, pageToken = if (reset) null else nextPageToken)
                runOnUiThread {
                    livePosts = if (reset) posts else (livePosts ?: emptyList()) + posts
                    nextPageToken = next
                    postsLoading = false
                    render()
                }
            } catch (e: UserRecoverableAuthException) {
                runOnUiThread {
                    postsLoading = false
                    postsError = "وافق على صلاحية المدونة أول (من شاشة نشر فيلم) ثم جرب ثانية"
                    render()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    postsLoading = false
                    postsError = e.message ?: "تعذر تحميل المنشورات"
                    render()
                }
            }
        }
    }

    private fun blogPostRow(post: BlogPost): View {
        return rowCard(onClick = {
            if (post.url.isNotBlank()) startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(post.url)))
        }) {
            gravity = Gravity.CENTER_VERTICAL
            addView(posterThumb(post.thumbUrl, widthDp = 46, heightDp = 69))
            val col = LinearLayout(this@MainActivity)
            col.orientation = LinearLayout.VERTICAL
            col.setPadding(dp(12), 0, 0, 0)
            col.addView(label(post.title, 13.5f, cOnSurface))
            addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val delBtn = ImageView(this@MainActivity)
            delBtn.setImageResource(R.drawable.ic_delete)
            delBtn.setColorFilter(cDanger)
            delBtn.isClickable = true
            delBtn.isFocusable = true
            delBtn.setPadding(dp(6), dp(6), dp(6), dp(6))
            delBtn.layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).also { it.marginStart = dp(6) }
            delBtn.setOnClickListener { confirmDeletePost(post) }
            addView(delBtn)
        }
    }

    private fun confirmDeletePost(post: BlogPost) {
        AlertDialog.Builder(this)
            .setTitle("حذف المنشور؟")
            .setMessage(post.title)
            .setPositiveButton("حذف") { _, _ -> doDeletePost(post) }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun doDeletePost(post: BlogPost) {
        val account = Auth.lastAccount(this) ?: run { toast("لازم تسجل دخول بجوجل أول"); return }
        val androidAccount = account.account ?: return
        val bId = blogId ?: return
        toast("يحذف...")
        thread {
            try {
                val token = Auth.fetchAccessToken(this, androidAccount)
                Blogger.deletePost(token, bId, post.id)
                runOnUiThread {
                    livePosts = livePosts?.filter { it.id != post.id }
                    toast("تم الحذف")
                    render()
                }
            } catch (e: Exception) {
                runOnUiThread { showError("فشل الحذف", e.message ?: "خطأ غير معروف") }
            }
        }
    }

    private fun historyRow(post: PublishedPost): View {
        return rowCard(onClick = {
            if (post.url.isNotBlank()) startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(post.url)))
        }) {
            gravity = Gravity.CENTER_VERTICAL
            addView(posterThumb(post.posterUrl, widthDp = 46, heightDp = 69))
            val col = LinearLayout(this@MainActivity)
            col.orientation = LinearLayout.VERTICAL
            col.setPadding(dp(12), 0, 0, 0)
            col.addView(label(post.title, 13.5f, cOnSurface))
            col.addView(label(formatDate(post.publishedAt), 11f, cOnSurfaceMuted).also { it.setPadding(0, dp(4), 0, 0) })
            addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun formatDate(ts: Long): String {
        if (ts <= 0L) return ""
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
        return fmt.format(java.util.Date(ts))
    }

    // ---------------- small shared pieces ----------------

    private fun lp() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)

    // convenience accessors into Prefs
    private var tmdbKey: String?
        get() = Prefs.getTmdbKey(this)
        set(v) = Prefs.setTmdbKey(this, v)
    private var youtubeKey: String?
        get() = Prefs.getYoutubeKey(this)
        set(v) = Prefs.setYoutubeKey(this, v)
    private var blogUrl: String
        get() = Prefs.getBlogUrl(this)
        set(v) = Prefs.setBlogUrl(this, v)
    private var blogId: String?
        get() = Prefs.getBlogId(this)
        set(v) = Prefs.setBlogId(this, v)
}
