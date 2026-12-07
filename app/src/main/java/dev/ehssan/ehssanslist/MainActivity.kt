package dev.ehssan.ehssanslist

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import kotlin.concurrent.thread

/**
 * Flow: type an English movie title -> pick the right TMDb match -> enter your rating (out of
 * 10) and an optional suffix like "(again)" -> pick the trailer from YouTube search results ->
 * publish straight to the blog. The post title ends up exactly like the existing ones:
 * "<Title> <year> <suffix> <rating>/10 [<videoId>]", with the poster image + a matching
 * heading as the body.
 */
class MainActivity : AppCompatActivity() {

    private enum class Step { SETTINGS, SEARCH, DETAILS, TRAILER, PUBLISHING, DONE }
    private var step = Step.SEARCH

    // picked-so-far state
    private var searchResults: List<MovieMatch> = emptyList()
    private var selectedMovie: MovieMatch? = null
    private var ratingInput: String = ""
    private var suffixInput: String = ""
    private var trailerResults: List<VideoMatch> = emptyList()
    private var selectedVideoId: String? = null
    private var lastError: String? = null
    private var lastPostUrl: String? = null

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

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun primaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit): View {
        val b = label(text, 15f, 0xFFFFFFFF.toInt(), true)
        b.gravity = Gravity.CENTER
        b.background = rounded(cPrimary, 12)
        b.setPadding(dp(14), dp(14), dp(14), dp(14))
        b.alpha = if (enabled) 1f else 0.5f
        if (enabled) b.setOnClickListener { onClick() }
        return b
    }

    private fun card(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.background = rounded(cSurface, 14)
        c.setPadding(dp(14), dp(12), dp(14), dp(12))
        return c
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
            doPublish()
        }

        render()
    }

    override fun onResume() {
        super.onResume()
        if (step == Step.SETTINGS) render()
    }

    private fun needsSettings(): Boolean = !Prefs.isConfigured(this) || Auth.lastAccount(this) == null

    private fun render() {
        if (step != Step.PUBLISHING && step != Step.DONE && needsSettings()) step = Step.SETTINGS
        when (step) {
            Step.SETTINGS -> showSettings()
            Step.SEARCH -> showSearch()
            Step.DETAILS -> showDetails()
            Step.TRAILER -> showTrailer()
            Step.PUBLISHING -> showPublishing()
            Step.DONE -> showDone()
        }
    }

    private fun scaffold(builder: LinearLayout.() -> Unit) {
        val sv = ScrollView(this)
        sv.setBackgroundColor(cBg)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(44), dp(20), dp(24))
        col.builder()
        sv.addView(col)
        setContentView(sv)
    }

    // ---------------- Settings ----------------

    private fun showSettings() {
        scaffold {
            addView(label(getString(R.string.app_name), 22f, cOnSurface, true).also { it.setPadding(0, 0, 0, dp(4)) })
            addView(label("إعداد لمرة وحدة قبل أول استخدام", 13f, cOnSurfaceVariant).also { it.setPadding(0, 0, 0, dp(20)) })

            val tmdbBox = EditText(this@MainActivity)
            tmdbBox.hint = "مفتاح TMDb API"
            tmdbKey?.let { tmdbBox.setText(it) }
            addView(label("مفتاح TMDb (للغلاف والعنوان)", 12.5f, cOnSurfaceMuted))
            addView(tmdbBox, lp())

            val ytBox = EditText(this@MainActivity)
            ytBox.hint = "مفتاح YouTube Data API"
            youtubeKey?.let { ytBox.setText(it) }
            addView(label("مفتاح YouTube Data API (للتريلر)", 12.5f, cOnSurfaceMuted).also { it.setPadding(0, dp(14), 0, 0) })
            addView(ytBox, lp())

            addView(primaryButton("حفظ المفاتيح") {
                tmdbKey = tmdbBox.text.toString().trim()
                youtubeKey = ytBox.text.toString().trim()
                toast("تم الحفظ")
                render()
            }, lp().also { it.topMargin = dp(16) })

            val account = Auth.lastAccount(this@MainActivity)
            addView(label("حساب جوجل (للنشر على المدونة)", 12.5f, cOnSurfaceMuted).also { it.setPadding(0, dp(24), 0, 0) })
            if (account != null) {
                addView(card().apply {
                    addView(label("مسجل الدخول: ${account.email}", 13f, 0xFF4CD37A.toInt()))
                }, lp().also { it.topMargin = dp(8) })
                addView(primaryButton("تسجيل خروج") {
                    Auth.client(this@MainActivity).signOut().addOnCompleteListener { render() }
                }, lp().also { it.topMargin = dp(10) })
            } else {
                addView(primaryButton("تسجيل الدخول بجوجل") {
                    signInLauncher.launch(Auth.client(this@MainActivity).signInIntent)
                }, lp().also { it.topMargin = dp(8) })
            }

            if (Prefs.isConfigured(this@MainActivity) && account != null) {
                addView(primaryButton("متابعة") { step = Step.SEARCH; render() }, lp().also { it.topMargin = dp(20) })
            }
        }
    }

    // ---------------- Search ----------------

    private var searchQueryHolder = ""

    private fun showSearch() {
        scaffold {
            addView(headerRow("فيلم جديد") { step = Step.SETTINGS; render() })

            val input = EditText(this@MainActivity)
            input.hint = "اسم الفيلم بالإنجليزي"
            input.setText(searchQueryHolder)
            addView(input, lp().also { it.topMargin = dp(16) })

            addView(primaryButton("بحث") {
                val q = input.text.toString().trim()
                if (q.isBlank()) return@primaryButton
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
                        step = Step.DETAILS
                        render()
                    }, lp().also { it.topMargin = dp(8) })
                }
            }
        }
    }

    private fun movieRow(m: MovieMatch, onClick: () -> Unit): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.background = rounded(cSurface, 12)
        row.setPadding(dp(10), dp(10), dp(10), dp(10))
        val titleText = if (m.year.isNotBlank()) "${m.title} (${m.year})" else m.title
        row.addView(label(titleText, 14f, cOnSurface), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.setOnClickListener { onClick() }
        return row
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
        scaffold {
            addView(headerRow(if (m.year.isNotBlank()) "${m.title} (${m.year})" else m.title) { step = Step.SEARCH; render() })

            val ratingBox = EditText(this@MainActivity)
            ratingBox.hint = "التقييم من 10 (مثلاً 8 أو 7.5)"
            ratingBox.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            ratingBox.setText(ratingInput)
            addView(label("تقييمك", 12.5f, cOnSurfaceMuted).also { it.setPadding(0, dp(18), 0, dp(4)) })
            addView(ratingBox, lp())

            val suffixBox = EditText(this@MainActivity)
            suffixBox.hint = "نص إضافي اختياري، مثل (again) أو (3D)"
            suffixBox.setText(suffixInput)
            addView(label("إضافة اختيارية", 12.5f, cOnSurfaceMuted).also { it.setPadding(0, dp(16), 0, dp(4)) })
            addView(suffixBox, lp())

            addView(primaryButton("التالي: البحث عن التريلر", enabled = true) {
                ratingInput = ratingBox.text.toString().trim()
                suffixInput = suffixBox.text.toString().trim()
                if (ratingInput.isBlank()) { toast("حط تقييم أول"); return@primaryButton }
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
        scaffold {
            addView(headerRow("اختر التريلر") { step = Step.DETAILS; render() })

            if (trailerResults.isEmpty()) {
                addView(label("ما لقينا نتائج — تقدر تكمل بدون تريلر", 13f, cOnSurfaceMuted).also { it.setPadding(0, dp(16), 0, 0) })
            }
            for (v in trailerResults) {
                addView(videoRow(v) {
                    selectedVideoId = v.videoId
                    step = Step.PUBLISHING
                    render()
                    doPublish()
                }, lp().also { it.topMargin = dp(8) })
            }

            addView(primaryButton("نشر بدون تريلر") {
                selectedVideoId = null
                step = Step.PUBLISHING
                render()
                doPublish()
            }, lp().also { it.topMargin = dp(18) })
        }
    }

    private fun videoRow(v: VideoMatch, onClick: () -> Unit): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.VERTICAL
        row.background = rounded(cSurface, 12)
        row.setPadding(dp(10), dp(10), dp(10), dp(10))
        row.addView(label(v.title, 13.5f, cOnSurface))
        row.addView(label(v.videoId, 11f, cOnSurfaceMuted).also { it.setPadding(0, dp(4), 0, 0) })
        row.setOnClickListener { onClick() }
        return row
    }

    // ---------------- Publishing ----------------

    private fun showPublishing() {
        scaffold {
            val row = LinearLayout(this@MainActivity)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.addView(ProgressBar(this@MainActivity))
            row.addView(label("ينشر...", 15f, cOnSurface).also { it.setPadding(dp(12), 0, 0, 0) })
            addView(row, lp().also { it.topMargin = dp(60) })
        }
    }

    private fun showDone() {
        scaffold {
            val err = lastError
            if (err != null) {
                addView(label("صار خطأ", 18f, cDanger, true))
                addView(label(err, 13f, cOnSurfaceVariant).also { it.setPadding(0, dp(8), 0, dp(20)) })
                addView(primaryButton("حاول ثانية") { step = Step.TRAILER; render() })
            } else {
                addView(label("نُشر بنجاح", 18f, 0xFF4CD37A.toInt(), true))
                lastPostUrl?.let { url ->
                    addView(label(url, 13f, cPrimary).also { it.setPadding(0, dp(8), 0, dp(20)) })
                }
                addView(primaryButton("فيلم جديد") {
                    selectedMovie = null; searchResults = emptyList(); searchQueryHolder = ""
                    trailerResults = emptyList(); selectedVideoId = null; lastError = null; lastPostUrl = null
                    step = Step.SEARCH
                    render()
                })
            }
        }
    }

    private fun doPublish() {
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

                val year = movie.year
                val suffix = if (suffixInput.isNotBlank()) " ${suffixInput}" else ""
                val videoTag = selectedVideoId?.let { " [$it]" } ?: ""
                val titleLine = buildString {
                    append(movie.title)
                    if (year.isNotBlank()) append(" $year")
                    append(suffix)
                    append(" ${ratingInput}/10")
                    append(videoTag)
                }
                val posterTag = movie.posterUrl?.let { "<img src=\"$it\" width=\"400\"/><br/>" } ?: ""
                val html = "$posterTag<h3>$titleLine</h3>"

                val url = Blogger.publishPost(token, blogId!!, titleLine, html, isDraft = false)
                runOnUiThread { lastError = null; lastPostUrl = url; step = Step.DONE; render() }
            } catch (e: Exception) {
                runOnUiThread { lastError = e.message ?: "خطأ غير معروف"; step = Step.DONE; render() }
            }
        }
    }

    // ---------------- small shared pieces ----------------

    private fun headerRow(title: String, onBack: () -> Unit): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val back = label("‹", 22f, cOnSurface, true)
        back.setPadding(0, 0, dp(10), 0)
        back.setOnClickListener { onBack() }
        row.addView(back)
        row.addView(label(title, 18f, cOnSurface, true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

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
