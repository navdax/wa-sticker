package com.example.stickeratolyesi
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import java.io.File
import java.io.FileOutputStream

/** Bir sticker paketi: filesDir/packs/<id>/ içinde s*.webp dosyaları; WhatsApp için hazırlananlar out/ içinde. */
class Pack(val c: Context, val id: String) {
    companion object {
        const val AUTH = "com.example.stickeratolyesi.stickercontentprovider"
        private val LOCK = Any()
        // WhatsApp sınırları
        const val MIN_STICKERS = 3
        const val MAX_STICKERS = 30
        const val STATIC_LIMIT = 100 * 1024L
        const val ANIM_LIMIT = 500 * 1024L
        const val TRAY_LIMIT = 50 * 1024L
        fun root(c: Context) = File(c.filesDir, "packs").apply { mkdirs() }
        fun all(c: Context): List<Pack> = (root(c).listFiles { f -> f.isDirectory } ?: emptyArray()).sortedBy { it.name }.map { Pack(c, it.name) }
        fun create(c: Context, name: String): Pack {
            var t = System.currentTimeMillis()
            while (File(root(c), "p$t").exists()) t++
            val id = "p$t"; File(root(c), id).mkdirs()
            return Pack(c, id).also { it.name = name }
        }
    }
    val d = File(root(c), id)
    val out = File(d, "out")
    private val sp = c.getSharedPreferences("packs", 0)
    var name: String
        get() = sp.getString("${id}_n", "Paketim")!!
        set(v) { sp.edit().putString("${id}_n", v.trim().ifEmpty { "Paketim" }).apply() }
    var author: String
        get() = sp.getString("${id}_a", "Ben")!!
        set(v) { sp.edit().putString("${id}_a", v.trim().ifEmpty { "Ben" }).apply() }
    val version: String get() = sp.getInt("${id}_v", 1).toString()
    fun bump() { sp.edit().putInt("${id}_v", sp.getInt("${id}_v", 1) + 1).apply() }
    fun stickers(): List<File> = (d.listFiles { f -> f.name.endsWith(".webp") } ?: emptyArray()).sortedBy { it.name }
    fun emojis(f: File): String {
        val s = sp.getString("e_${id}_${f.name}", "😀")!!
        val bi = java.text.BreakIterator.getCharacterInstance(); bi.setText(s)
        val l = ArrayList<String>(); var a = bi.first(); var b = bi.next()
        while (b != java.text.BreakIterator.DONE && l.size < 3) { l.add(s.substring(a, b)); a = b; b = bi.next() }
        return if (l.isEmpty()) "😀" else l.joinToString(",")
    }
    fun setEmoji(f: File, v: String) { sp.edit().putString("e_${id}_${f.name}", v.trim()).apply() }
    fun isAnim(f: File): Boolean {
        val b = ByteArray(21); val n = f.inputStream().use { it.read(b) }
        return n == 21 && String(b, 12, 4) == "VP8X" && (b[20].toInt() and 2) != 0
    }
    /** Pakette en az bir animasyonlu sticker varsa paket animasyonludur; statikler build() ile animasyonluya çevrilir. */
    val animated: Boolean get() = stickers().any { isAnim(it) }
    /** Hem hareketli hem statik sticker içeriyor mu? */
    val mixed: Boolean get() = stickers().let { l -> l.any { isAnim(it) } && l.any { !isAnim(it) } }
    fun delete() { d.deleteRecursively() }

    /** Karma paketi ikiye böler: "<ad> (Hareketli)" ve "<ad> (Statik)". Orijinal paket korunur. */
    fun split(): List<Pack> {
        val (an, st) = stickers().partition { isAnim(it) }
        val res = ArrayList<Pack>()
        fun mk(list: List<File>, suffix: String) {
            if (list.isEmpty()) return
            val p = create(c, "$name ($suffix)"); p.author = author
            list.forEach { f ->
                val g = File(p.d, f.name); f.copyTo(g, true)
                p.setEmoji(g, emojis(f).replace(",", ""))
            }
            res.add(p)
        }
        mk(an, "Hareketli"); mk(st, "Statik")
        return res
    }

    /** out/ güncel değilse (paket sürümü değişmişse) yeniden hazırlar. WhatsApp'ın sağlayıcıdan okuması için. */
    fun ensureBuilt() {
        synchronized(LOCK) {
            val v = File(out, ".ver")
            if (!(v.exists() && v.readText() == version)) build()
        }
    }

    /** WhatsApp için out/ klasörünü hazırlar ve limitleri doğrular; sorun varsa açıklayıcı hata fırlatır. */
    fun build() {
        synchronized(LOCK) {
            val src = stickers()
            if (src.size < MIN_STICKERS) throw IllegalStateException("En az $MIN_STICKERS sticker gerekli")
            if (src.size > MAX_STICKERS) throw IllegalStateException("En fazla $MAX_STICKERS sticker olabilir")
            out.deleteRecursively(); out.mkdirs()
            val an = animated
            for (f in src) File(out, f.name).writeBytes(if (an && !isAnim(f)) Media.staticToAnim(f) else f.readBytes())
            val limit = if (an) ANIM_LIMIT else STATIC_LIMIT
            for (f in out.listFiles { x -> x.name.endsWith(".webp") } ?: emptyArray())
                if (f.length() > limit) throw IllegalStateException("Bir sticker çok büyük (${f.length() / 1024} KB, sınır ${limit / 1024} KB)")
            val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(src.first())) { x, _, _ -> x.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
            val tray = File(out, "tray.png")
            FileOutputStream(tray).use { Bitmap.createScaledBitmap(b, 96, 96, true).compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (tray.length() > TRAY_LIMIT) throw IllegalStateException("Paket ikonu çok büyük")
            File(out, ".ver").writeText(version)
        }
    }
}
