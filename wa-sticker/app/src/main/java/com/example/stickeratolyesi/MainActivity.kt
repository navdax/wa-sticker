package com.example.stickeratolyesi
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputFilter
import android.view.View
import android.widget.*
import java.io.File

class MainActivity : Activity() {
    lateinit var body: LinearLayout; lateinit var tabs: LinearLayout
    var tab = 0; var open: Pack? = null; var target: Pack? = null
    var pend: Uri? = null; var pendT = ""
    val lim = arrayOf<InputFilter>(InputFilter.LengthFilter(128))
    fun dp(v: Int) = Ui.dp(this, v)
    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG) }
        root.addView(Ui.label(this, "Sticker Atölyesi", 24f, true).apply { setPadding(dp(20), dp(44), dp(20), dp(8)) })
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(16)) }
        root.addView(ScrollView(this).apply { addView(body) }, LinearLayout.LayoutParams(-1, 0, 1f))
        tabs = LinearLayout(this).apply { setBackgroundColor(Color.WHITE) }
        root.addView(tabs)
        setContentView(root); render()
    }
    override fun onBackPressed() { if (tab == 1 && open != null) { open = null; render() } else super.onBackPressed() }

    fun render() {
        body.removeAllViews(); tabs.removeAllViews()
        tabs.addView(tabBtn("✨  Oluştur", 0), LinearLayout.LayoutParams(0, -2, 1f))
        tabs.addView(tabBtn("📦  Paketlerim", 1), LinearLayout.LayoutParams(0, -2, 1f))
        val o = open
        if (tab == 1 && o != null) detail(o) else if (tab == 1) packList() else create()
    }
    fun tabBtn(t: String, i: Int) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 15f; stateListAnimator = null
        setTextColor(if (tab == i) Ui.G else Ui.MUT); background = Ui.bg(this@MainActivity, Color.WHITE, 0)
        setOnClickListener { tab = i; if (i == 1) open = null; render() }
    }

    // ---- Oluştur sekmesi
    fun create() {
        var packs = Pack.all(this)
        if (packs.isEmpty()) { Pack.create(this, "Paketim 1"); packs = Pack.all(this) }
        val ps = packs
        if (ps.none { it.id == target?.id }) target = ps.last()
        val c1 = Ui.card(this)
        c1.addView(Ui.label(this, "Hedef paket", 13f, false, Ui.MUT))
        val sp = Spinner(this)
        sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, ps.map { it.name + "  (" + it.stickers().size + ")" })
        sp.setSelection(ps.indexOfFirst { it.id == target?.id })
        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, i: Int, id: Long) { target = ps[i] }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        c1.addView(sp); c1.addView(Ui.btn(this, "+ Yeni paket", false) { newPack { render() } })
        body.addView(c1); body.addView(Ui.gap(this, 12))
        body.addView(pickCard("🖼️  Görsel", "Fotoğraftan sticker yap: kes, arka planı otomatik sil, yazı ve kenarlık ekle.", arrayOf("image/*")))
        body.addView(Ui.gap(this, 12))
        body.addView(pickCard("🎞️  GIF / Video", "Hareketli sticker yap: videonun istediğin bölümünü seç (en fazla 8 sn).", arrayOf("video/*", "image/gif")))
        body.addView(Ui.gap(this, 12))
        body.addView(Ui.label(this, "Aynı pakette hareketli ve statik sticker bir arada olabilir; WhatsApp\u2019a eklerken karma ekleyebilir ya da ikiye bölebilirsin.", 12f, false, Ui.MUT))
    }
    fun pickCard(t: String, d: String, types: Array<String>): View {
        val c = Ui.card(this)
        c.addView(Ui.label(this, t, 17f, true)); c.addView(Ui.label(this, d, 13f, false, Ui.MUT)); c.addView(Ui.gap(this, 8))
        c.addView(Ui.btn(this, "Seç") { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, types), 1) })
        return c
    }
    fun newPack(done: (Pack) -> Unit) {
        val et = EditText(this).apply { hint = "Paket adı"; filters = lim }
        AlertDialog.Builder(this).setTitle("Yeni paket").setView(et)
            .setPositiveButton("Oluştur") { _, _ -> val p = Pack.create(this, et.text.toString().ifBlank { "Paketim" }); target = p; done(p) }
            .setNegativeButton("Vazgeç", null).show()
    }

    // ---- Paketlerim sekmesi
    fun packList() {
        val packs = Pack.all(this)
        body.addView(Ui.btn(this, "+ Yeni paket") { newPack { render() } })
        if (packs.isEmpty()) body.addView(Ui.label(this, "Henüz paket yok.", 14f, false, Ui.MUT))
        packs.forEach { p -> body.addView(Ui.gap(this, 12)); body.addView(packCard(p)) }
    }
    fun packCard(p: Pack): View {
        val cd = Ui.card(this); val fl = p.stickers()
        cd.addView(Ui.label(this, p.name, 17f, true))
        cd.addView(Ui.label(this, "${fl.size} sticker" + (if (p.mixed) " · karma paket" else if (p.animated) " · hareketli paket" else "") + (if (fl.size < 3) " · en az 3 gerekli" else ""), 13f, false, Ui.MUT))
        val row = LinearLayout(this)
        fl.take(5).forEach { f -> row.addView(thumb(f, false), LinearLayout.LayoutParams(dp(56), dp(56)).apply { setMargins(0, dp(10), dp(6), dp(6)) }) }
        cd.addView(row)
        cd.addView(Ui.row(this, Ui.btn(this, "Aç", false) { open = p; render() }, Ui.btn(this, "WhatsApp’a ekle") { send(p) }))
        return cd
    }
    fun thumb(f: File, anim: Boolean) = ImageView(this).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER; background = Ui.bg(this@MainActivity, 0xFFEAEFE9.toInt(), 10)
        try {
            if (anim) { val d = ImageDecoder.decodeDrawable(ImageDecoder.createSource(f)); setImageDrawable(d); (d as? AnimatedImageDrawable)?.start() }
            else setImageBitmap(ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { x, _, _ -> x.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; x.setTargetSize(128, 128) })
        } catch (e: Exception) {}
    }
    fun detail(p: Pack) {
        body.addView(Ui.btn(this, "‹ Paketler", false) { open = null; render() }); body.addView(Ui.gap(this, 8))
        val nm = EditText(this).apply { setText(p.name); hint = "Paket adı"; filters = lim }
        val au = EditText(this).apply { setText(p.author); hint = "Yazar"; filters = lim }
        val c1 = Ui.card(this); c1.addView(nm); c1.addView(au)
        c1.addView(Ui.btn(this, "Kaydet", false) { p.name = nm.text.toString(); p.author = au.text.toString(); p.bump(); toast("Kaydedildi") })
        body.addView(c1); body.addView(Ui.gap(this, 12))
        body.addView(Ui.label(this, "${p.stickers().size} / 30 sticker · dokun: emoji · uzun bas: sil", 13f, false, Ui.MUT))
        val g = GridLayout(this).apply { columnCount = 3 }
        p.stickers().forEach { f ->
            g.addView(thumb(f, true).apply {
                layoutParams = GridLayout.LayoutParams().apply { width = dp(96); height = dp(96); setMargins(dp(4), dp(4), dp(4), dp(4)) }
                setOnClickListener { emojiDialog(p, f) }
                setOnLongClickListener { f.delete(); p.bump(); render(); true }
            })
        }
        body.addView(g); body.addView(Ui.gap(this, 12))
        body.addView(Ui.btn(this, "+ Bu pakete sticker ekle", false) { target = p; tab = 0; render() })
        body.addView(Ui.btn(this, "WhatsApp’a ekle") { send(p) })
        body.addView(Ui.btn(this, "Paketi sil", false) {
            AlertDialog.Builder(this).setMessage("“${p.name}” silinsin mi?")
                .setPositiveButton("Sil") { _, _ -> p.delete(); open = null; render() }.setNegativeButton("Vazgeç", null).show()
        })
    }
    fun emojiDialog(p: Pack, f: File) {
        val et = EditText(this).apply { setText(p.emojis(f).replace(",", "")) }
        AlertDialog.Builder(this).setTitle("Emoji (en fazla 3)").setView(et)
            .setPositiveButton("Tamam") { _, _ -> p.setEmoji(f, et.text.toString()); p.bump() }.show()
    }
    fun send(p: Pack) {
        if (p.stickers().size < Pack.MIN_STICKERS) { toast("En az ${Pack.MIN_STICKERS} sticker gerekli"); return }
        if (p.mixed) {
            AlertDialog.Builder(this).setTitle("Karma paket")
                .setMessage("Bu pakette hareketli ve statik sticker var. WhatsApp bir paketin ya hep hareketli ya hep statik olmasını ister.\n\n• Karma ekle: statikler 2 kareli hareketliye çevrilerek aynı pakete eklenir (hareket etmez).\n• İkiye böl: “${p.name} (Hareketli)” ve “${p.name} (Statik)” paketleri oluşturulur.")
                .setPositiveButton("Karma ekle") { _, _ -> push(p) }
                .setNeutralButton("İkiye böl") { _, _ -> splitPack(p) }
                .setNegativeButton("Vazgeç", null).show()
            return
        }
        push(p)
    }
    fun splitPack(p: Pack) {
        val n = try { p.split() } catch (e: Exception) { toast("Bölünemedi: ${e.message}"); return }
        tab = 1; open = null; render()
        val kucuk = n.filter { it.stickers().size < Pack.MIN_STICKERS }.joinToString { it.name }
        toast(if (kucuk.isEmpty()) "İki paket oluşturuldu" else "Oluşturuldu. En az 3 sticker gereken paket: $kucuk")
    }
    fun push(p: Pack) {
        toast("Paket hazırlanıyor…")
        Thread {
            try { p.build() } catch (e: Exception) { runOnUiThread { toast("Paket hazırlanamadı: ${e.message}") }; return@Thread }
            runOnUiThread {
                val i = Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK").putExtra("sticker_pack_id", p.id)
                    .putExtra("sticker_pack_authority", Pack.AUTH).putExtra("sticker_pack_name", p.name)
                try { startActivityForResult(i, 2) } catch (e: Exception) { toast("WhatsApp bulunamadı") }
            }
        }.start()
    }

    // ---- Sticker üretimi
    fun store(p: Pack, fr: List<Bitmap>?, ms: Int, first: Bitmap) {
        try {
            val anim = (fr?.size ?: 0) > 1
            File(p.d, "s${System.currentTimeMillis()}.webp").writeBytes(if (anim) Maker.anim(fr!!, ms) else Maker.still(first))
            p.bump()
        } catch (e: Exception) { runOnUiThread { toast("Dönüştürülemedi: ${e.message}") } }
        runOnUiThread { toast("Eklendi"); tab = 1; open = p; render() }
    }
    fun convert(u: Uri, t: String, st: Long, en: Long) {
        val p = target ?: return
        toast("Dönüştürülüyor…")
        Thread {
            var fr: List<Bitmap>? = null; var ms = 100
            try {
                if (t.startsWith("video/")) Maker.video(this, u, st, en)?.let { fr = it.first; ms = it.second }
                else if (t == "image/gif") Maker.gif(this, u, st, en)?.let { fr = it.first; ms = it.second }
            } catch (e: Exception) {}
            if ((fr?.size ?: 0) > 1) store(p, fr, ms, fr!![0])
            else runOnUiThread { startActivityForResult(Intent(this, EditorActivity::class.java).setData(u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), 3) }
        }.start()
    }
    override fun onActivityResult(r: Int, c: Int, d: Intent?) {
        if (c != RESULT_OK) return
        val p = target ?: return
        if (r == 3) {
            val b = BitmapFactory.decodeFile(File(cacheDir, "out.png").path) ?: return
            Thread { store(p, null, 100, Maker.frame(b)) }.start(); return
        }
        if (r == 4) { val u = pend ?: return; convert(u, pendT, d?.getLongExtra("s", 0L) ?: 0L, d?.getLongExtra("e", 0L) ?: 0L); return }
        if (r != 1) return
        val u = d?.data ?: return
        if (p.stickers().size >= Pack.MAX_STICKERS) { toast("Paket dolu (${Pack.MAX_STICKERS})"); return }
        val t = contentResolver.getType(u) ?: ""
        if (t.startsWith("video/") || t == "image/gif") {
            val dur = try { Maker.duration(this, u, t) } catch (e: Exception) { 0L }
            if (dur > 3000) { pend = u; pendT = t; startActivityForResult(Intent(this, TrimActivity::class.java).setData(u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra("t", t).putExtra("d", dur), 4); return }
            convert(u, t, 0L, dur)
        } else convert(u, t, 0L, 0L)
    }
}
