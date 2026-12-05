package com.example.stickeratolyesi
import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File

object Media {
    /** Statik stickerı, aynı karenin iki kez tekrarlandığı animasyonlu WebP'ye çevirir (karma paket için). WhatsApp animasyonlu stickerda >1 kare ister. */
    fun staticToAnim(f: File): ByteArray {
        val b = BitmapFactory.decodeFile(f.path) ?: return f.readBytes()
        return Maker.anim(listOf(b, b), 1000, 92)
    }
    /** [st, en) aralığından küçük önizleme kareleri; kareler arası süre (en-st)/count. */
    fun frames(c: Context, u: Uri, t: String, st: Long, en: Long, count: Int): List<Bitmap> {
        val l = ArrayList<Bitmap>(); val step = maxOf(1L, (en - st) / maxOf(count, 1))
        fun small(b: Bitmap) = Bitmap.createScaledBitmap(b, 240, maxOf(1, 240 * b.height / b.width), true)
        if (t == "image/gif") {
            val m = c.contentResolver.openInputStream(u)?.use { Movie.decodeStream(it) } ?: return l
            var x = st
            while (x < en) {
                val b = Bitmap.createBitmap(m.width(), m.height(), Bitmap.Config.ARGB_8888)
                m.setTime(minOf(x.toInt(), maxOf(m.duration() - 1, 0))); m.draw(Canvas(b), 0f, 0f); l.add(small(b)); x += step
            }
        } else {
            val r = MediaMetadataRetriever(); r.setDataSource(c, u)
            var x = st
            while (x < en) { r.getFrameAtTime(x * 1000, MediaMetadataRetriever.OPTION_CLOSEST)?.let { l.add(small(it)) }; x += step }
            r.release()
        }
        return l
    }
}
