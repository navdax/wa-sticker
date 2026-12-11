package com.example.stickeratolyesi
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Çevrimiçi GIF arama: Giphy ve KLIPY (Tenor API'si 30 Haziran 2026'da kapandı).
 * Seçilen GIF uygulama önbelleğine indirilir; yolu "path" olarak geri döner.
 * Her servis için kullanıcının kendi ücretsiz API anahtarı gerekir; anahtar yalnızca bu telefonda saklanır.
 */
class GifSearchActivity : Activity() {
    private class Item(val thumb: String, val full: String)

    private val prefs by lazy { getSharedPreferences("gifsearch", 0) }
    private val pool = Executors.newFixedThreadPool(4)
    private var provider = "giphy"
    private var query = ""
    private var page = 0
    private var gen = 0
    private var cell = 0
    private lateinit var grid: GridLayout
    private lateinit var more: Button
    private lateinit var status: TextView
    private lateinit var input: EditText
    private lateinit var credit: TextView
    private lateinit var bGiphy: Button
    private lateinit var bKlipy: Button

    private fun dp(v: Int) = Ui.dp(this, v)
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun key() = prefs.getString("${provider}_key", "") ?: ""
    private fun pname() = if (provider == "giphy") "Giphy" else "KLIPY"

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        cell = (resources.displayMetrics.widthPixels - dp(32) - dp(24)) / 3
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG); setPadding(dp(16), dp(40), dp(16), dp(12)) }
        root.addView(Ui.label(this, "GIF ara", 22f, true))

        val provRow = LinearLayout(this)
        bGiphy = provBtn("Giphy") { setProvider("giphy") }
        bKlipy = provBtn("KLIPY") { setProvider("klipy") }
        provRow.addView(bGiphy, LinearLayout.LayoutParams(0, dp(40), 1f).apply { setMargins(0, dp(8), dp(4), dp(8)) })
        provRow.addView(bKlipy, LinearLayout.LayoutParams(0, dp(40), 1f).apply { setMargins(dp(4), dp(8), 0, dp(8)) })
        root.addView(provRow)

        val sr = LinearLayout(this).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
        input = EditText(this).apply {
            hint = "Ara (boş bırak: popüler)"; setSingleLine(); imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, _, _ -> doSearch(); true }
        }
        sr.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        sr.addView(Button(this).apply {
            text = "Ara"; isAllCaps = false; stateListAnimator = null; setTextColor(Color.WHITE); background = Ui.bg(this@GifSearchActivity, Ui.G, 12)
            setOnClickListener { doSearch() }
        }, LinearLayout.LayoutParams(dp(72), dp(44)).apply { leftMargin = dp(8) })
        root.addView(sr)

        status = Ui.label(this, "", 13f, false, Ui.MUT).apply { setPadding(0, dp(6), 0, dp(6)) }
        root.addView(status)

        grid = GridLayout(this).apply { columnCount = 3 }
        more = Ui.btn(this, "Daha fazla", false) { load(false) }.apply { visibility = View.GONE }
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(grid); addView(more) }
        root.addView(ScrollView(this).apply { addView(inner) }, LinearLayout.LayoutParams(-1, 0, 1f))

        val foot = LinearLayout(this).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
        credit = Ui.label(this, "", 12f, false, Ui.MUT)
        foot.addView(credit, LinearLayout.LayoutParams(0, -2, 1f))
        foot.addView(Ui.btn(this, "API anahtarı", false) { askKey(null) }.apply { layoutParams = LinearLayout.LayoutParams(dp(130), dp(40)) })
        foot.addView(Ui.btn(this, "Kapat", false) { setResult(RESULT_CANCELED); finish() }.apply { layoutParams = LinearLayout.LayoutParams(dp(80), dp(40)).apply { leftMargin = dp(6) } })
        root.addView(foot)
        setContentView(root)
        setProvider("giphy")
    }

    private fun provBtn(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; stateListAnimator = null; setOnClickListener { onClick() }
    }

    private fun setProvider(p: String) {
        provider = p
        for ((b, id) in listOf(bGiphy to "giphy", bKlipy to "klipy")) {
            val on = id == p
            b.background = Ui.bg(this, if (on) Ui.G else Ui.SOFT, 12)
            b.setTextColor(if (on) Color.WHITE else Ui.G)
        }
        credit.text = "Powered by ${pname().uppercase()}"
        query = input.text.toString().trim()
        load(true)
    }

    private fun doSearch() { query = input.text.toString().trim(); load(true) }

    private fun askKey(then: (() -> Unit)?) {
        val et = EditText(this).apply { hint = "API anahtarı"; setText(key()); setSingleLine() }
        val where = if (provider == "giphy") "developers.giphy.com → ücretsiz hesap aç → Create an App (API seç) → anahtarı kopyala."
        else "klipy.com/developers → ücretsiz hesap aç → API anahtarı oluştur → anahtarı kopyala."
        AlertDialog.Builder(this).setTitle("${pname()} API anahtarı")
            .setMessage("GIF aramak için kendi ücretsiz anahtarın gerekir.\n\n$where\n\nAnahtar yalnızca bu telefonda saklanır.")
            .setView(et)
            .setPositiveButton("Kaydet") { _, _ ->
                prefs.edit().putString("${provider}_key", et.text.toString().trim()).apply()
                then?.invoke() ?: load(true)
            }
            .setNegativeButton("Vazgeç", null).show()
    }

    // ---- Arama
    private fun load(reset: Boolean) {
        val k = key()
        if (reset) { page = 0; grid.removeAllViews(); gen++; more.visibility = View.GONE }
        if (k.isBlank()) { status.text = "${pname()} için API anahtarı gerekli."; askKey { load(true) }; return }
        val my = gen; val q = query; val prov = provider; val pg = page
        status.text = "Yükleniyor…"
        Thread {
            try {
                val res = if (prov == "giphy") giphy(k, q, pg) else klipy(k, q, pg)
                runOnUiThread {
                    if (my != gen || isFinishing) return@runOnUiThread
                    page = pg + 1
                    status.text = if (res.isEmpty() && pg == 0) "Sonuç bulunamadı" else ""
                    res.forEach { addCell(it) }
                    more.visibility = if (res.size >= 20) View.VISIBLE else View.GONE
                }
            } catch (e: Exception) {
                runOnUiThread { if (my == gen) status.text = "Hata: ${e.message}" }
            }
        }.start()
    }

    private fun http(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000; c.readTimeout = 15000
        c.setRequestProperty("User-Agent", "StickerAtolyesi/1.0")
        val code = c.responseCode
        if (code !in 200..299) throw IOException(when (code) {
            401, 403 -> "API anahtarı geçersiz ya da yetkisiz ($code)"
            429 -> "İstek limiti doldu (429), biraz sonra tekrar dene"
            else -> "Sunucu hatası ($code)"
        })
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    private fun fetch(url: String, max: Int): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000; c.readTimeout = 20000
        c.setRequestProperty("User-Agent", "StickerAtolyesi/1.0")
        if (c.responseCode !in 200..299) throw IOException("İndirilemedi (${c.responseCode})")
        c.inputStream.use { inp ->
            val out = ByteArrayOutputStream(); val buf = ByteArray(16384); var n = 0; var tot = 0
            while (inp.read(buf).also { n = it } > 0) { tot += n; if (tot > max) throw IOException("Dosya çok büyük"); out.write(buf, 0, n) }
            return out.toByteArray()
        }
    }

    private fun giphy(k: String, q: String, pg: Int): List<Item> {
        val base = if (q.isBlank()) "https://api.giphy.com/v1/gifs/trending" else "https://api.giphy.com/v1/gifs/search"
        val u = "$base?api_key=${enc(k)}&limit=24&offset=${pg * 24}&rating=pg-13" + (if (q.isBlank()) "" else "&q=${enc(q)}")
        val arr = JSONObject(http(u)).optJSONArray("data") ?: JSONArray()
        val l = ArrayList<Item>()
        for (i in 0 until arr.length()) {
            val im = arr.getJSONObject(i).optJSONObject("images") ?: continue
            val th = im.optJSONObject("fixed_width_small")?.optString("url") ?: ""
            val fu = (im.optJSONObject("downsized_medium") ?: im.optJSONObject("original"))?.optString("url") ?: ""
            if (th.isNotBlank() && fu.isNotBlank()) l.add(Item(th, fu))
        }
        return l
    }

    private fun klipy(k: String, q: String, pg: Int): List<Item> {
        var cid = prefs.getString("klipy_cid", null)
        if (cid == null) { cid = UUID.randomUUID().toString(); prefs.edit().putString("klipy_cid", cid).apply() }
        val ep = if (q.isBlank()) "trending" else "search"
        val u = "https://api.klipy.com/api/v1/${enc(k)}/gifs/$ep?page=${pg + 1}&per_page=24&customer_id=${enc(cid)}" + (if (q.isBlank()) "" else "&q=${enc(q)}")
        val root = JSONObject(http(u))
        val d = root.optJSONObject("data") ?: throw IOException("Beklenmeyen yanıt")
        val arr = d.optJSONArray("data") ?: JSONArray()
        val l = ArrayList<Item>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val f = o.optJSONObject("file") ?: o.optJSONObject("files") ?: continue
            fun pick(order: List<String>): String =
                order.firstNotNullOfOrNull { sz -> f.optJSONObject(sz)?.optJSONObject("gif")?.optString("url")?.takeIf { it.isNotBlank() } } ?: ""
            val th = pick(listOf("xs", "sm", "md", "hd"))
            val fu = pick(listOf("md", "hd", "sm", "xs"))
            if (th.isNotBlank() && fu.isNotBlank()) l.add(Item(th, fu))
        }
        return l
    }

    // ---- Izgara
    private fun addCell(item: Item) {
        val iv = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP; background = Ui.bg(this@GifSearchActivity, 0xFFEAEFE9.toInt(), 10)
            layoutParams = GridLayout.LayoutParams().apply { width = cell; height = cell; setMargins(dp(4), dp(4), dp(4), dp(4)) }
            clipToOutline = true
            setOnClickListener { pick(item) }
        }
        grid.addView(iv)
        val my = gen
        pool.execute {
            try {
                val bytes = fetch(item.thumb, 2_000_000)
                val d = ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes)))
                runOnUiThread { if (my == gen && !isFinishing) { iv.setImageDrawable(d); (d as? AnimatedImageDrawable)?.start() } }
            } catch (e: Exception) {}
        }
    }

    private fun pick(item: Item) {
        toast("GIF indiriliyor…")
        pool.execute {
            try {
                val b = fetch(item.full, 20_000_000)
                val f = File(cacheDir, "gif_${System.currentTimeMillis()}.gif")
                f.writeBytes(b)
                runOnUiThread { setResult(RESULT_OK, Intent().putExtra("path", f.absolutePath)); finish() }
            } catch (e: Exception) { runOnUiThread { toast("İndirilemedi: ${e.message}") } }
        }
    }

    override fun onDestroy() { pool.shutdownNow(); super.onDestroy() }
}
