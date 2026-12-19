package com.kajal.multisession

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject

class Tab(val id: String, var name: String, var url: String) {
    var web: WebView? = null
}

class MainActivity : Activity() {
    private val tabs = mutableListOf<Tab>()
    private var activeId = ""
    private var counter = 0
    private lateinit var prefs: SharedPreferences
    private lateinit var tabBar: LinearLayout
    private lateinit var urlBox: EditText
    private lateinit var holder: FrameLayout
    private var fileCb: ValueCallback<Array<Uri>>? = null
    private val supported by lazy { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("multi", Context.MODE_PRIVATE)
        buildUi()
        load()
        if (!supported) {
            AlertDialog.Builder(this)
                .setMessage("Aapke phone ka Android System WebView purana hai, isliye tabs ka session alag nahi ho paayega. Play Store se 'Android System WebView' aur 'Chrome' update karo.")
                .setPositiveButton("OK", null).show()
        }
        select(activeId)
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1E1F22"))
        }
        val scroll = HorizontalScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#2B2D31"))
            isHorizontalScrollBarEnabled = false
        }
        tabBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        scroll.addView(tabBar)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#4A4E55"))
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        fun btn(label: String, onClick: () -> Unit) = TextView(this).apply {
            text = label; setTextColor(Color.WHITE); textSize = 18f
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener { onClick() }
        }
        bar.addView(btn("◀") { activeWeb()?.let { if (it.canGoBack()) it.goBack() } })
        bar.addView(btn("⟳") { activeWeb()?.reload() })
        urlBox = EditText(this).apply {
            setSingleLine(true)
            setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY)
            hint = "URL likho ya kuch bhi search karo"
            textSize = 14f
            setBackgroundColor(Color.parseColor("#2B2D31"))
            setPadding(dp(10), dp(6), dp(10), dp(6))
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { v, _, _ ->
                activeWeb()?.loadUrl(toUrl(v.text.toString()))
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .hideSoftInputFromWindow(v.windowToken, 0)
                v.clearFocus()
                true
            }
        }
        bar.addView(urlBox, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        holder = FrameLayout(this)
        root.addView(holder, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun toUrl(text: String): String {
        val t = text.trim()
        if (t.isEmpty()) return "https://chatgpt.com"
        if (Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(t)) return t
        if (!t.contains(" ") && Regex("\\.[a-zA-Z]{2,}").containsMatchIn(t)) return "https://$t"
        return "https://www.google.com/search?q=" + Uri.encode(t)
    }

    private fun activeWeb(): WebView? = tabs.firstOrNull { it.id == activeId }?.web

    private fun load() {
        counter = prefs.getInt("counter", 0)
        prefs.getString("tabs", null)?.let { s ->
            val a = JSONArray(s)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                tabs.add(Tab(o.getString("id"), o.getString("name"), o.getString("url")))
            }
        }
        activeId = prefs.getString("active", "") ?: ""
        if (tabs.isEmpty()) newTab() else if (tabs.none { it.id == activeId }) activeId = tabs[0].id
    }

    private fun save() {
        val a = JSONArray()
        tabs.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("url", it.url)) }
        prefs.edit().putString("tabs", a.toString()).putString("active", activeId).putInt("counter", counter).apply()
    }

    private fun newTab() {
        counter++
        val t = Tab("t$counter", "Account $counter", "https://chatgpt.com")
        tabs.add(t)
        activeId = t.id
    }

    private fun ensureWeb(tab: Tab): WebView {
        tab.web?.let { return it }
        val w = WebView(this)
        // Har tab ka alag profile = alag cookies/login/storage
        if (supported) WebViewCompat.setProfile(w, "p" + tab.id)
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.settings.userAgentString = w.settings.userAgentString.replace("; wv", "")
        w.webViewClient = object : WebViewClient() {
            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                tab.url = url
                if (tab.id == activeId) urlBox.setText(url)
                save()
            }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams
            ): Boolean {
                fileCb?.onReceiveValue(null)
                fileCb = cb
                return try {
                    startActivityForResult(params.createIntent(), 1); true
                } catch (e: Exception) { fileCb = null; false }
            }
        }
        w.loadUrl(tab.url)
        tab.web = w
        return w
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == 1) {
            fileCb?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            fileCb = null
        }
    }

    private fun select(id: String) {
        val tab = tabs.firstOrNull { it.id == id } ?: return
        activeId = id
        holder.removeAllViews()
        holder.addView(ensureWeb(tab), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        urlBox.setText(tab.url)
        renderTabs()
        save()
    }

    private fun renderTabs() {
        tabBar.removeAllViews()
        val lp = { LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(2), dp(4), dp(2), 0) } }
        tabs.forEach { t ->
            val tv = TextView(this).apply {
                text = t.name; setTextColor(Color.WHITE); textSize = 14f
                setPadding(dp(14), dp(10), dp(14), dp(10))
                setBackgroundColor(Color.parseColor(if (t.id == activeId) "#4A4E55" else "#3A3D42"))
                setOnClickListener { select(t.id) }
                setOnLongClickListener { tabMenu(t); true }
            }
            tabBar.addView(tv, lp())
        }
        val plus = TextView(this).apply {
            text = "＋"; setTextColor(Color.WHITE); textSize = 18f
            setPadding(dp(16), dp(6), dp(16), dp(6))
            setOnClickListener { newTab(); select(activeId) }
        }
        tabBar.addView(plus, lp())
    }

    private fun tabMenu(t: Tab) {
        AlertDialog.Builder(this)
            .setTitle(t.name)
            .setItems(arrayOf("Naam badlo", "Tab band karo (login save rahe)", "Tab band + login delete karo")) { _, which ->
                when (which) {
                    0 -> rename(t)
                    1 -> closeTab(t, false)
                    2 -> closeTab(t, true)
                }
            }.show()
    }

    private fun rename(t: Tab) {
        val input = EditText(this).apply { setText(t.name) }
        AlertDialog.Builder(this).setTitle("Tab ka naam").setView(input)
            .setPositiveButton("Save") { _, _ ->
                val n = input.text.toString().trim()
                if (n.isNotEmpty()) { t.name = n; save(); renderTabs() }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun closeTab(t: Tab, wipe: Boolean) {
        t.web?.let { holder.removeView(it); it.destroy() }
        t.web = null
        tabs.remove(t)
        if (wipe && supported) {
            try {
                val name = "p" + t.id
                ProfileStore.getInstance().getProfile(name)?.let {
                    it.cookieManager.removeAllCookies(null)
                    it.webStorage.deleteAllData()
                }
                ProfileStore.getInstance().deleteProfile(name)
            } catch (e: Exception) { }
        }
        if (tabs.isEmpty()) { newTab(); select(activeId) }
        else if (activeId == t.id) select(tabs[0].id)
        else { renderTabs(); save() }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val w = activeWeb()
        if (w != null && w.canGoBack()) w.goBack() else super.onBackPressed()
    }
}
