package com.example.stickeratolyesi
import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Otomatik altyazı: seçilen bölümün sesi Groq üzerindeki Whisper large-v3 modeline gönderilir.
 * Kullanıcının kendi ücretsiz API anahtarı gerekir; anahtar yalnızca telefonda saklanır.
 */
object Subtitler {
    class Lang(val code: String, val label: String)
    val LANGS = listOf(Lang("tr", "Türkçe"), Lang("en", "English"))

    fun key(c: Context) = c.getSharedPreferences("subs", 0).getString("groq_key", "") ?: ""
    fun setKey(c: Context, k: String) { c.getSharedPreferences("subs", 0).edit().putString("groq_key", k.trim()).apply() }

    private class W(val w: String, val s: Double, val e: Double)

    private fun le(v: Int, n: Int) = ByteArray(n) { (v shr (8 * it)).toByte() }
    private fun wav(pcm: ByteArray): ByteArray = "RIFF".toByteArray() + le(36 + pcm.size, 4) + "WAVEfmt ".toByteArray() +
        le(16, 4) + le(1, 2) + le(1, 2) + le(16000, 4) + le(32000, 4) + le(2, 2) + le(16, 2) + "data".toByteArray() + le(pcm.size, 4) + pcm

    private fun request(k: String, lang: String, audio: ByteArray): JSONObject {
        val boundary = "----sticker${System.currentTimeMillis()}"
        val body = ByteArrayOutputStream()
        fun text(s: String) = body.write(s.toByteArray())
        for ((n, v) in listOf("model" to "whisper-large-v3", "language" to lang, "response_format" to "verbose_json",
                "temperature" to "0", "timestamp_granularities[]" to "word", "timestamp_granularities[]" to "segment"))
            text("--$boundary\r\nContent-Disposition: form-data; name=\"$n\"\r\n\r\n$v\r\n")
        text("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"ses.wav\"\r\nContent-Type: audio/wav\r\n\r\n")
        body.write(audio)
        text("\r\n--$boundary--\r\n")
        val c = URL("https://api.groq.com/openai/v1/audio/transcriptions").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.connectTimeout = 15000; c.readTimeout = 60000
        c.setRequestProperty("Authorization", "Bearer $k")
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        c.setRequestProperty("User-Agent", "StickerAtolyesi/1.0")
        c.setFixedLengthStreamingMode(body.size())
        c.outputStream.use { body.writeTo(it) }
        val code = c.responseCode
        if (code !in 200..299) {
            val err = c.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
            throw IOException(when (code) {
                401 -> "API anahtarı geçersiz (401). Anahtarı yeniden gir."
                429 -> "Ücretsiz kullanım sınırı doldu (429), biraz sonra tekrar dene."
                else -> "Sunucu hatası ($code): ${err.take(300)}"
            })
        }
        return JSONObject(c.inputStream.bufferedReader().use { it.readText() })
    }

    /** [st, en) aralığındaki konuşmayı altyazı satırlarına çevirir (zamanlar videonun mutlak zamanı). */
    fun transcribe(c: Context, l: Lang, u: Uri, st: Long, en: Long, cancelled: () -> Boolean): List<Cue> {
        val pcm = ByteArrayOutputStream()
        val first = AudioPcm.stream(c, u, st, en, cancelled) { b, n -> pcm.write(b, 0, n) }
        if (first < 0 || pcm.size() == 0) throw IOException("Videoda ses bulunamadı")
        if (cancelled()) throw IOException("İptal edildi")
        val json = request(key(c), l.code, wav(pcm.toByteArray()))

        val words = ArrayList<W>()
        fun read(name: String, field: String) {
            val a = json.optJSONArray(name) ?: return
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val t = o.optString(field).trim()
                if (t.isNotEmpty()) words.add(W(t, o.optDouble("start", 0.0), o.optDouble("end", 0.0)))
            }
        }
        read("words", "word")
        if (words.isEmpty()) read("segments", "text")

        val loc = Locale(l.code)
        val cues = ArrayList<Cue>()
        var cur = ArrayList<W>()
        fun flush() {
            if (cur.isEmpty()) return
            val s = first + (cur.first().s * 1000).toLong()
            val e = first + (cur.last().e * 1000).toLong() + 250
            cues.add(Cue(s, e, cur.joinToString(" ") { it.w }.replaceFirstChar { it.titlecase(loc) })); cur = ArrayList()
        }
        for (w in words) {
            if (cur.isNotEmpty()) {
                val len = cur.sumOf { it.w.length + 1 } + w.w.length
                if (w.s - cur.last().e > 0.7 || cur.size >= 6 || len > 34 || w.e - cur.first().s > 2.8 || cur.last().w.last() in ".?!") flush()
            }
            cur.add(w)
        }
        flush()
        for (i in 0 until cues.size - 1) if (cues[i].end > cues[i + 1].start) cues[i].end = cues[i + 1].start
        return cues.filter { it.end > it.start }
    }
}
