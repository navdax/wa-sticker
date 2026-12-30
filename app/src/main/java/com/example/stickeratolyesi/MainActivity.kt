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
    var iconTarget: Pack? = null
    var soundTarget: Pair<Pack, File>? = null
    val lim = arrayOf<InputFilter>(InputFilter.LengthFilter(128))
    fun dp(v: Int) = Ui.dp(this, v)
    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        Thread { File(filesDir, "vosk").deleteRecursively() }.start()   // eski altyazı modelleri artık kullanılmıyor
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
        body.addView(pickCard("🎞️  GIF / Video", "Hareketli sticker yap: galeriden seç ya da Giphy / KLIPY'de GIF ara. İstediğin bölümü (en fazla 8 sn) ve boyutu ayarlarsın.", arrayOf("video/*", "image/gif"), true))
        body.addView(Ui.gap(this, 12))
        body.addView(Ui.label(this, "Aynı pakette hareketli ve statik sticker bir arada olabilir; WhatsApp\u2019a eklerken karma ekleyebilir ya da ikiye bölebilirsin.", 12f, false, Ui.MUT))
    }
    fun pickCard(t: String, d: String, types: Array<String>, online: Boolean = false): View {
        val c = Ui.card(this)
        c.addView(Ui.label(this, t, 17f, true)); c.addView(Ui.label(this, d, 13f, false, Ui.MUT)); c.addView(Ui.gap(this, 8))
        val gallery = { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, types), 1) }
        c.addView(Ui.btn(this, "Seç") {
            if (!online) gallery()
            else AlertDialog.Builder(this).setTitle("GIF / Video kaynağı")
                .setItems(arrayOf("📁  Galeriden video / GIF seç", "🔎  Çevrimiçi GIF ara (Giphy, KLIPY)")) { _, i ->
                    if (i == 0) gallery() else startActivityForResult(Intent(this, GifSearchActivity::class.java), 6)
                }.show()
        })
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
        cd.addView(Ui.label(this, "${fl.size} sticker" + (if (p.mixed) " · karma paket" else if (p.animated) " · hareketli paket" else "") + (if (fl.size in 1 until Pack.WA_MIN) " · WhatsApp'ta ${Pack.WA_MIN}'e tamamlanır" else ""), 13f, false, Ui.MUT))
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
        val ic = Ui.card(this)
        val irow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        p.iconSourceFile()?.let { irow.addView(thumb(it, false), LinearLayout.LayoutParams(dp(56), dp(56)).apply { rightMargin = dp(12) }) }
        irow.addView(Ui.label(this, "Paket ikonu", 15f, true), LinearLayout.LayoutParams(0, -2, 1f))
        irow.addView(Ui.btn(this, "Değiştir", false) { iconDialog(p) }.apply { layoutParams = LinearLayout.LayoutParams(dp(110), dp(44)) })
        ic.addView(irow)
        body.addView(ic); body.addView(Ui.gap(this, 12))
        body.addView(Ui.label(this, "${p.stickers().size} / 30 sticker · dokun: emoji · uzun bas: sil", 13f, false, Ui.MUT))
        val g = GridLayout(this).apply { columnCount = 3 }
        p.stickers().forEach { f ->
            g.addView(thumb(f, true).apply {
                layoutParams = GridLayout.LayoutParams().apply { width = dp(96); height = dp(96); setMargins(dp(4), dp(4), dp(4), dp(4)) }
                setOnClickListener { emojiDialog(p, f) }
                setOnLongClickListener { p.soundFile(f).delete(); f.delete(); p.bump(); render(); true }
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
    fun iconDialog(p: Pack) {
        AlertDialog.Builder(this).setTitle("Paket ikonu")
            .setItems(arrayOf("Paketteki bir stickerı seç", "Galeriden görsel seç", "Otomatik (ilk sticker)")) { _, i ->
                when (i) {
                    0 -> iconFromPack(p)
                    1 -> { iconTarget = p; startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 5) }
                    else -> { p.iconChoice = ""; p.bump(); render() }
                }
            }.show()
    }
    fun iconFromPack(p: Pack) {
        val fl = p.stickers()
        if (fl.isEmpty()) { toast("Önce pakete bir sticker ekle"); return }
        val g = GridLayout(this).apply { columnCount = 4; setPadding(dp(8), dp(8), dp(8), dp(8)) }
        lateinit var dlg: AlertDialog
        fl.forEach { f ->
            g.addView(thumb(f, false).apply {
                layoutParams = GridLayout.LayoutParams().apply { width = dp(64); height = dp(64); setMargins(dp(4), dp(4), dp(4), dp(4)) }
                setOnClickListener { p.iconChoice = f.name; p.bump(); dlg.dismiss(); render() }
            })
        }
        dlg = AlertDialog.Builder(this).setTitle("İkon olarak kullanılacak sticker")
            .setView(ScrollView(this).apply { addView(g) }).setNegativeButton("Vazgeç", null).create()
        dlg.show()
    }
    /** Galeriden seçilen görseli ortadan kare kırpıp paket ikonu olarak kaydeder. */
    fun saveIcon(p: Pack, u: Uri) {
        Thread {
            try {
                val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, u)) { dec, info, _ ->
                    dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val m = maxOf(info.size.width, info.size.height)
                    if (m > 1024) { val k = 1024f / m; dec.setTargetSize(maxOf(1, (info.size.width * k).toInt()), maxOf(1, (info.size.height * k).toInt())) }
                }
                val side = minOf(b.width, b.height)
                val sq = Bitmap.createBitmap(b, (b.width - side) / 2, (b.height - side) / 2, side, side)
                val icon = Bitmap.createScaledBitmap(sq, 256, 256, true)
                java.io.FileOutputStream(p.iconFile).use { icon.compress(Bitmap.CompressFormat.PNG, 100, it) }
                p.iconChoice = "custom"; p.bump()
                runOnUiThread { toast("Paket ikonu güncellendi"); render() }
            } catch (e: Exception) { runOnUiThread { toast("İkon kaydedilemedi: ${e.message}") } }
        }.start()
    }
    fun emojiDialog(p: Pack, f: File) {
        val et = EditText(this).apply { setText(p.emojis(f).replace(",", "")) }
        AlertDialog.Builder(this).setTitle(if (p.soundFile(f).exists()) "Emoji (en fazla 3) · 🔊 sesli" else "Emoji (en fazla 3)").setView(et)
            .setPositiveButton("Tamam") { _, _ -> p.setEmoji(f, et.text.toString()); p.bump() }
            .setNeutralButton("🔊 Ses") { _, _ -> soundDialog(p, f) }.show()
    }
    fun soundDialog(p: Pack, f: File) {
        val snd = p.soundFile(f)
        val items = if (snd.exists()) arrayOf("Ses ya da video dosyasından değiştir", "Dinle", "Sesi kaldır")
            else arrayOf("Ses ya da video dosyasından ekle")
        AlertDialog.Builder(this).setTitle("Sticker sesi (en fazla ${SoundMaker.MAX_MS / 1000.0} sn)").setItems(items) { _, i ->
            when (i) {
                0 -> {
                    soundTarget = p to f
                    startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "video/*")), 7)
                }
                1 -> try {
                    android.media.MediaPlayer().apply { setDataSource(snd.path); setOnCompletionListener { it.release() }; prepare(); start() }
                } catch (e: Exception) { toast("Çalınamadı") }
                else -> { snd.delete(); p.bump(); render() }
            }
        }.show()
    }
    /** Arka plan iş parçacığında çağrılır. Başarısız olursa eski ses korunur. */
    fun addSound(p: Pack, f: File, u: Uri, st: Long, en: Long) {
        val tmp = File(cacheDir, "snd_${System.currentTimeMillis()}.opus")
        val ok = try { SoundMaker.make(this, u, st, en, tmp, Maker.animDuration(f)) } catch (e: Exception) { false }
        if (ok) { tmp.copyTo(p.soundFile(f), true); p.bump() }
        tmp.delete()
        runOnUiThread { toast(if (ok) "Ses eklendi" else "Ses eklenemedi (dosyada ses olmayabilir)") }
    }
    fun send(p: Pack) {
        if (p.stickers().size < Pack.MIN_STICKERS) { toast("Önce pakete bir sticker ekle"); return }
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
        toast(if (n.size == 2) "İki paket oluşturuldu" else "Paket oluşturuldu")
    }
    fun push(p: Pack) {
        toast(if (p.stickers().size < Pack.WA_MIN) "WhatsApp en az ${Pack.WA_MIN} sticker istediği için eksikler mevcut stickerların kopyasıyla tamamlanıyor" else "Paket hazırlanıyor…")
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
    fun store(p: Pack, fr: List<Bitmap>?, ms: Int, first: Bitmap, totalMs: Int = 0, after: (File) -> Unit = {}) {
        try {
            val anim = (fr?.size ?: 0) > 1
            val file = File(p.d, "s${System.currentTimeMillis()}.webp")
            file.writeBytes(if (anim) Maker.anim(fr!!, ms, total = if (totalMs > 0) totalMs else fr.size * ms) else Maker.still(first))
            after(file)
            p.bump()
        } catch (e: Exception) { runOnUiThread { toast("Dönüştürülemedi: ${e.message}") } }
        runOnUiThread { toast("Eklendi"); tab = 1; open = p; render() }
    }
    fun convert(u: Uri, t: String, st: Long, en: Long, z: Float = 1f, px: Float = 0f, py: Float = 0f, subs: List<Cue> = emptyList(), snd: Boolean = false) {
        val p = target ?: return
        toast("Dönüştürülüyor…")
        Thread {
            var fr: List<Bitmap>? = null; var ms = 100
            try {
                if (t.startsWith("video/")) Maker.video(this, u, st, en, z, px, py, subs)?.let { fr = it.first; ms = it.second }
                else if (t == "image/gif") Maker.gif(this, u, st, en, z, px, py)?.let { fr = it.first; ms = it.second }
            } catch (e: Exception) {}
            if ((fr?.size ?: 0) > 1) store(p, fr, ms, fr!![0], if (t.startsWith("video/")) (minOf(en, st + 8000) - st).toInt() else 0) { file -> if (snd && t.startsWith("video/")) addSound(p, file, u, st, en) }
            else runOnUiThread { startActivityForResult(Intent(this, EditorActivity::class.java).setData(u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), 3) }
        }.start()
    }
    override fun onActivityResult(r: Int, c: Int, d: Intent?) {
        if (c != RESULT_OK) return
        if (r == 7) {
            val (sp, sf) = soundTarget ?: return; val su = d?.data ?: return
            Thread { addSound(sp, sf, su, 0L, SoundMaker.MAX_MS); runOnUiThread { render() } }.start(); return
        }
        if (r == 5) { val ip = iconTarget ?: return; val iu = d?.data ?: return; saveIcon(ip, iu); return }
        val p = target ?: return
        if (r == 3) {
            val b = BitmapFactory.decodeFile(File(cacheDir, "out.png").path) ?: return
            Thread { store(p, null, 100, Maker.frame(b)) }.start(); return
        }
        if (r == 4) { val u = pend ?: return; convert(u, pendT, d?.getLongExtra("s", 0L) ?: 0L, d?.getLongExtra("e", 0L) ?: 0L, d?.getFloatExtra("z", 1f) ?: 1f, d?.getFloatExtra("x", 0f) ?: 0f, d?.getFloatExtra("y", 0f) ?: 0f, Captions.fromJson(d?.getStringExtra("subs")), d?.getBooleanExtra("snd", false) ?: false); return }
        if (r != 1 && r != 6) return
        // r == 6: çevrimiçi aramadan inen GIF (uygulama önbelleğindeki dosya yolu)
        val u = (if (r == 6) d?.getStringExtra("path")?.let { Uri.fromFile(File(it)) } else d?.data) ?: return
        if (p.stickers().size >= Pack.MAX_STICKERS) { toast("Paket dolu (${Pack.MAX_STICKERS})"); return }
        val t = if (r == 6) "image/gif" else (contentResolver.getType(u) ?: "")
        if (t.startsWith("video/") || t == "image/gif") {
            val dur = try { Maker.duration(this, u, t) } catch (e: Exception) { 0L }
            if (dur > 0) { pend = u; pendT = t; startActivityForResult(Intent(this, TrimActivity::class.java).setData(u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra("t", t).putExtra("d", dur), 4); return }
            convert(u, t, 0L, dur)
        } else convert(u, t, 0L, 0L)
    }
}
