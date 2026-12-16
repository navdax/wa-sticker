package com.example.stickeratolyesi
import android.content.Context
import android.net.Uri
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Çevrimdışı otomatik altyazı (Vosk). Dil modeli ilk kullanımda bir kez indirilir (~40 MB).
 * Vosk küçük harfle ve noktalamasız yazar, bu yüzden sonuç düzenlenebilir.
 */
object Subtitler {
    class Lang(val code: String, val label: String, val model: String)

    val LANGS = listOf(
        Lang("tr", "Türkçe", "vosk-model-small-tr-0.3"),
        Lang("en", "English", "vosk-model-small-en-us-0.15"),
        Lang("de", "Deutsch", "vosk-model-small-de-0.15"),
        Lang("es", "Español", "vosk-model-small-es-0.42"),
        Lang("fr", "Français", "vosk-model-small-fr-0.22"),
        Lang("ru", "Русский", "vosk-model-small-ru-0.22")
    )

    private fun root(c: Context) = File(c.filesDir, "vosk").apply { mkdirs() }
    private fun dir(c: Context, l: Lang) = File(root(c), l.model)
    fun ready(c: Context, l: Lang) = File(dir(c, l), ".ok").exists()

    /** Modeli indirip açar; progress 0..100. */
    fun download(c: Context, l: Lang, cancelled: () -> Boolean, progress: (Int) -> Unit) {
        val conn = URL("https://alphacephei.com/vosk/models/${l.model}.zip").openConnection() as HttpURLConnection
        conn.connectTimeout = 15000; conn.readTimeout = 30000
        if (conn.responseCode !in 200..299) throw IOException("Model indirilemedi (${conn.responseCode})")
        val total = conn.contentLengthLong
        var read = 0L; var lastPct = -1
        val counting = object : FilterInputStream(conn.inputStream) {
            private fun tick(n: Int) {
                if (n > 0) { read += n; if (total > 0) { val p = (read * 100 / total).toInt(); if (p != lastPct) { lastPct = p; progress(p) } } }
            }
            override fun read(): Int { val r = super.read(); if (r >= 0) tick(1); return r }
            override fun read(b: ByteArray, off: Int, len: Int): Int { val n = super.read(b, off, len); tick(n); return n }
        }
        val rootDir = root(c)
        // Yarım kalmış önceki denemelerin artıklarını temizle (tamamlanmış modellere dokunma)
        rootDir.listFiles()?.filter { it.isDirectory && !File(it, ".ok").exists() }?.forEach { it.deleteRecursively() }
        val tmp = File(rootDir, ".tmp_${l.model}")
        tmp.mkdirs()
        ZipInputStream(BufferedInputStream(counting as InputStream)).use { zin ->
            val buf = ByteArray(65536)
            var e = zin.nextEntry
            while (e != null) {
                if (cancelled()) { tmp.deleteRecursively(); throw IOException("İptal edildi") }
                val out = File(tmp, e.name.replace('\\', '/'))
                if (!out.canonicalPath.startsWith(tmp.canonicalPath + File.separator)) throw IOException("Geçersiz model arşivi")
                if (e.isDirectory) out.mkdirs()
                else {
                    out.parentFile?.mkdirs()
                    FileOutputStream(out).use { fo -> var n = 0; while (zin.read(buf).also { n = it } > 0) fo.write(buf, 0, n) }
                }
                zin.closeEntry(); e = zin.nextEntry
            }
        }
        // Model klasörünün adı ya da yeri değişebilir: arşivin içinde ara
        val found = findModelRoot(tmp, 3)
        if (found == null) {
            val seen = tmp.walkTopDown().maxDepth(4).filter { it != tmp }.take(40)
                .joinToString("\n") { it.relativeTo(tmp).path + (if (it.isFile) "  (${it.length()} B)" else "/") }
            tmp.deleteRecursively()
            throw IOException("Model dosyaları eksik. Arşivde bulunanlar:\n$seen")
        }
        val target = dir(c, l)
        target.deleteRecursively()
        if (!found.renameTo(target)) found.copyRecursively(target, true)
        tmp.deleteRecursively()
        File(target, ".ok").writeText("1")
    }

    /**
     * Vosk modeli klasörü. İki düzen vardır: yeni (am/final.mdl, conf/model.conf) ve eski
     * (final.mdl ile mfcc.conf doğrudan klasörde; Türkçe küçük model böyledir). Vosk ikisini de açar.
     */
    private fun findModelRoot(d: File, depth: Int): File? {
        if (File(d, "am/final.mdl").exists() || File(d, "conf/model.conf").exists() ||
            (File(d, "final.mdl").exists() && File(d, "mfcc.conf").exists())) return d
        if (depth == 0) return null
        d.listFiles()?.filter { it.isDirectory }?.forEach { sub -> findModelRoot(sub, depth - 1)?.let { return it } }
        return null
    }

    /** Videonun [st, en) aralığındaki konuşmayı altyazı satırlarına çevirir (zamanlar videonun mutlak zamanı). */
    fun transcribe(c: Context, l: Lang, u: Uri, st: Long, en: Long, cancelled: () -> Boolean): List<Cue> {
        class W(val w: String, val s: Double, val e: Double)
        val words = ArrayList<W>()
        var first = -1L
        Model(dir(c, l).absolutePath).use { model ->
            Recognizer(model, 16000f).use { rec ->
                rec.setWords(true)
                fun take(json: String) {
                    val a = JSONObject(json).optJSONArray("result") ?: return
                    for (i in 0 until a.length()) { val o = a.getJSONObject(i); words.add(W(o.getString("word"), o.getDouble("start"), o.getDouble("end"))) }
                }
                first = AudioPcm.stream(c, u, st, en, cancelled) { buf, n -> if (rec.acceptWaveForm(buf, n)) take(rec.result) }
                take(rec.finalResult)
            }
        }
        if (first < 0) throw IOException("Videoda ses bulunamadı")
        if (cancelled()) throw IOException("İptal edildi")

        val loc = Locale(l.code)
        val cues = ArrayList<Cue>()
        var cur = ArrayList<W>()
        fun flush() {
            if (cur.isEmpty()) return
            val s = first + (cur.first().s * 1000).toLong()
            val e = first + (cur.last().e * 1000).toLong() + 250
            val txt = cur.joinToString(" ") { it.w }.replaceFirstChar { it.titlecase(loc) }
            cues.add(Cue(s, e, txt)); cur = ArrayList()
        }
        for (w in words) {
            if (cur.isNotEmpty()) {
                val gap = w.s - cur.last().e
                val len = cur.sumOf { it.w.length + 1 } + w.w.length
                if (gap > 0.7 || cur.size >= 6 || len > 34 || (w.e - cur.first().s) > 2.8) flush()
            }
            cur.add(w)
        }
        flush()
        for (i in 0 until cues.size - 1) if (cues[i].end > cues[i + 1].start) cues[i].end = cues[i + 1].start
        return cues.filter { it.end > it.start }
    }
}
