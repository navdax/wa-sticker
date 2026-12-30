package com.example.stickeratolyesi
import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.ByteArrayOutputStream

object Maker {
    /** Görseli 512x512 tuvale sığdırır. zoom: yakınlaştırma (1 = sığdır), px/py: tuval boyutuna oranla kaydırma. */
    fun frame(src: Bitmap, zoom: Float = 1f, px: Float = 0f, py: Float = 0f): Bitmap {
        val b = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val s = minOf(512f / src.width, 512f / src.height) * zoom
        val w = src.width * s; val h = src.height * s
        val cx = 256f + px * 512f; val cy = 256f + py * 512f
        Canvas(b).drawBitmap(src, null, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        return b
    }
    /** Kare tamamen doluysa (dört köşe opaksa) köşeleri WhatsApp'taki gibi yuvarlar. */
    fun round(b: Bitmap): Bitmap {
        if (listOf(1 to 1, 510 to 1, 1 to 510, 510 to 510).any { (x, y) -> Color.alpha(b.getPixel(x, y)) < 255 }) return b
        val corners = Path().apply {
            addRoundRect(RectF(0f, 0f, 512f, 512f), 44f, 44f, Path.Direction.CW)
            fillType = Path.FillType.INVERSE_WINDING
        }
        Canvas(b).drawPath(corners, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
        return b
    }
    /** Animasyonlu WebP'nin toplam döngü süresi (ms); statikse 0. */
    fun animDuration(f: java.io.File): Int {
        val b = f.readBytes(); var p = 12; var sum = 0
        fun u(at: Int, n: Int): Int { var v = 0; for (i in n - 1 downTo 0) v = (v shl 8) or (b[at + i].toInt() and 255); return v }
        while (p + 8 <= b.size) {
            val size = u(p + 4, 4)
            if (String(b, p, 4) == "ANMF" && p + 23 <= b.size) sum += u(p + 8 + 12, 3)
            p += 8 + size + (size and 1)
        }
        return sum
    }
    private fun webp(b: Bitmap, q: Int): ByteArray {
        val o = ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.WEBP_LOSSY, q, o); return o.toByteArray()
    }
    fun still(b: Bitmap): ByteArray {
        var q = 90; var r: ByteArray
        do { r = webp(b, q); q -= 10 } while (r.size > 100_000 && q > 5)
        return r
    }
    fun duration(c: Context, u: Uri, t: String): Long {
        if (t == "image/gif") return c.contentResolver.openInputStream(u)?.use { Movie.decodeStream(it) }?.duration()?.toLong() ?: 0L
        val r = MediaMetadataRetriever(); r.setDataSource(c, u)
        val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L; r.release(); return d
    }
    fun thumb(c: Context, u: Uri, t: String, ms: Long): Bitmap? {
        if (t == "image/gif") {
            val m = c.contentResolver.openInputStream(u)?.use { Movie.decodeStream(it) } ?: return null
            val b = Bitmap.createBitmap(m.width(), m.height(), Bitmap.Config.ARGB_8888)
            m.setTime(minOf(ms.toInt(), maxOf(m.duration() - 1, 0))); m.draw(Canvas(b), 0f, 0f); return b
        }
        val r = MediaMetadataRetriever(); r.setDataSource(c, u)
        val b = r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST); r.release(); return b
    }
    /** GIF -> kareler (100 ms aralık), seçilen [st, en) aralığı, en fazla 8 sn */
    fun gif(c: Context, u: Uri, st: Long, en: Long, z: Float = 1f, px: Float = 0f, py: Float = 0f): Pair<List<Bitmap>, Int>? {
        val m = c.contentResolver.openInputStream(u)?.use { Movie.decodeStream(it) } ?: return null
        if (m.duration() <= 0 || m.width() <= 0) return null
        val cap = minOf(en, m.duration().toLong(), st + 8000); val l = ArrayList<Bitmap>(); var t = st
        while (t < cap) {
            val b = Bitmap.createBitmap(m.width(), m.height(), Bitmap.Config.ARGB_8888)
            m.setTime(t.toInt()); m.draw(Canvas(b), 0f, 0f); l.add(round(frame(b, z, px, py))); t += 100
        }
        return if (l.isEmpty()) null else l to 100
    }
    /** Video -> kareler (125 ms aralık), seçilen [st, en) aralığı, en fazla 8 sn */
    fun video(c: Context, u: Uri, st: Long, en: Long, z: Float = 1f, px: Float = 0f, py: Float = 0f, subs: List<Cue> = emptyList()): Pair<List<Bitmap>, Int>? {
        val r = MediaMetadataRetriever(); r.setDataSource(c, u)
        // Kareler seçili süreye eşit aralıklarla alınır; animasyonun toplam süresi sesle birebir aynı olur
        val total = minOf(en, st + 8000) - st; val n = maxOf(1L, (total + 124) / 125).toInt(); val l = ArrayList<Bitmap>()
        for (i in 0 until n) {
            val t = st + total * i / n
            r.getFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST)?.let { src ->
                val fb = round(frame(src, z, px, py)); Captions.at(subs, t)?.let { cue -> Captions.draw(fb, cue.text) }; l.add(fb)
            }
        }
        r.release()
        return if (l.isEmpty()) null else l to (total / n).toInt()
    }
    /** Animasyonlu WebP: 500 KB altına inene kadar kaliteyi, sonra kare sayısını düşürür */
    fun anim(fr: List<Bitmap>, ms: Int, q0: Int = 70, total: Int = fr.size * ms): ByteArray {
        var f = fr; var q = q0
        while (true) {
            val out = mux(f.map { webp(it, q) }, total)
            if (out.size <= 500_000 || (q <= 10 && f.size <= 4)) return out
            if (q > 30) q -= 15 else if (f.size > 4) { f = f.filterIndexed { i, _ -> i % 2 == 0 } } else q = maxOf(q - 5, 5)
        }
    }
    private fun le(n: Int, b: Int) = ByteArray(b) { ((n shr (8 * it)) and 255).toByte() }
    private fun chunk(t: String, d: ByteArray): ByteArray {
        val o = ByteArrayOutputStream(); o.write(t.toByteArray()); o.write(le(d.size, 4)); o.write(d)
        if (d.size % 2 == 1) o.write(0); return o.toByteArray()
    }
    /** Tek tek WebP karelerini RIFF/ANMF ile animasyonlu WebP'ye birleştirir (harici kütüphane yok) */
    private fun mux(frames: List<ByteArray>, total: Int): ByteArray {
        val body = ByteArrayOutputStream()
        body.write("WEBP".toByteArray())
        body.write(chunk("VP8X", le(0x12, 4) + le(511, 3) + le(511, 3)))
        body.write(chunk("ANIM", le(0, 4) + le(0, 2)))
        for ((idx, w) in frames.withIndex()) {
            val ms = (total.toLong() * (idx + 1) / frames.size - total.toLong() * idx / frames.size).toInt()
            val data = ByteArrayOutputStream(); var p = 12
            while (p + 8 <= w.size) {
                val t = String(w, p, 4); var sz = 0
                for (i in 3 downTo 0) sz = (sz shl 8) or (w[p + 4 + i].toInt() and 255)
                val end = p + 8 + sz + (sz and 1)
                if (t == "ALPH" || t == "VP8 " || t == "VP8L") data.write(w, p, minOf(end, w.size) - p)
                p = end
            }
            body.write(chunk("ANMF", le(0, 3) + le(0, 3) + le(511, 3) + le(511, 3) + le(ms, 3) + byteArrayOf(1) + data.toByteArray()))
        }
        val b = body.toByteArray(); val o = ByteArrayOutputStream()
        o.write("RIFF".toByteArray()); o.write(le(b.size, 4)); o.write(b); return o.toByteArray()
    }
}
