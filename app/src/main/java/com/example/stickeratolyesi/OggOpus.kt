package com.example.stickeratolyesi
import java.io.ByteArrayOutputStream

/**
 * Ogg/Opus yazıcı (RFC 7845). Android'in MediaMuxer'ı yerine kullanılır: her sayfanın örnek sayısı
 * (granule) paketlerin gerçek süresinden hesaplanır, boşluk oluşmaz ve son sayfa işaretlenir.
 */
object OggOpus {
    private val CRC = IntArray(256) { i ->
        var r = i shl 24
        repeat(8) { r = if (r < 0) (r shl 1) xor 0x04c11db7 else r shl 1 }
        r
    }

    /** Paketin 48 kHz cinsinden süresi (ilk bayttaki TOC'tan). */
    fun samples(p: ByteArray): Int {
        if (p.isEmpty()) return 0
        val toc = p[0].toInt() and 255
        val cfg = toc shr 3
        val frame = when {
            cfg < 12 -> intArrayOf(480, 960, 1920, 2880)[cfg % 4]
            cfg < 16 -> intArrayOf(480, 960)[cfg % 2]
            else -> intArrayOf(120, 240, 480, 960)[cfg % 4]
        }
        val count = when (toc and 3) { 0 -> 1; 3 -> if (p.size > 1) p[1].toInt() and 63 else 0; else -> 2 }
        return frame * count
    }

    private fun le(v: Long, n: Int) = ByteArray(n) { (v shr (8 * it)).toByte() }

    private fun page(packets: List<ByteArray>, flags: Int, granule: Long, seq: Int): ByteArray {
        val lacing = ByteArrayOutputStream()
        for (p in packets) { repeat(p.size / 255) { lacing.write(255) }; lacing.write(p.size % 255) }
        val o = ByteArrayOutputStream()
        o.write("OggS".toByteArray()); o.write(0); o.write(flags)
        o.write(le(granule, 8)); o.write(le(0x57415354L, 4)); o.write(le(seq.toLong(), 4)); o.write(le(0, 4))
        o.write(lacing.size()); o.write(lacing.toByteArray())
        for (p in packets) o.write(p)
        val b = o.toByteArray()
        var crc = 0
        for (x in b) crc = (crc shl 8) xor CRC[((crc ushr 24) xor (x.toInt() and 255)) and 255]
        le(crc.toLong(), 4).copyInto(b, 22)
        return b
    }

    /** Mono Opus paketlerinden tam bir .opus dosyası üretir. */
    fun mux(packets: List<ByteArray>, preSkip: Int, inputRate: Int): ByteArray {
        val head = "OpusHead".toByteArray() + byteArrayOf(1, 1) + le(preSkip.toLong(), 2) + le(inputRate.toLong(), 4) + byteArrayOf(0, 0, 0)
        val vendor = "StickerAtolyesi".toByteArray()
        val tags = "OpusTags".toByteArray() + le(vendor.size.toLong(), 4) + vendor + le(0, 4)
        val out = ByteArrayOutputStream()
        out.write(page(listOf(head), 2, 0, 0))
        out.write(page(listOf(tags), 0, 0, 1))
        var seq = 2; var granule = 0L; var i = 0
        while (i < packets.size) {
            val group = ArrayList<ByteArray>(); var segs = 0; var dur = 0
            // Sayfa başına en fazla 1 sn ve 255 segment
            while (i < packets.size && dur < 48000 && segs + packets[i].size / 255 + 1 <= 255) {
                group.add(packets[i]); segs += packets[i].size / 255 + 1; dur += samples(packets[i]); i++
            }
            granule += dur
            out.write(page(group, if (i == packets.size) 4 else 0, granule, seq++))
        }
        return out.toByteArray()
    }

    /** Var olan bir Ogg/Opus dosyasının paketlerini okuyup baştan yazar (eski hatalı dosyaları onarır). */
    fun repair(b: ByteArray): ByteArray {
        val packets = ArrayList<ByteArray>()
        val cur = ByteArrayOutputStream()
        var p = 0
        while (p + 27 <= b.size && String(b, p, 4) == "OggS") {
            val n = b[p + 26].toInt() and 255
            if (p + 27 + n > b.size) break
            var d = p + 27 + n
            for (s in 0 until n) {
                val len = b[p + 27 + s].toInt() and 255
                if (d + len > b.size) return b
                cur.write(b, d, len); d += len
                if (len < 255) { packets.add(cur.toByteArray()); cur.reset() }
            }
            p = d
        }
        val head = packets.firstOrNull() ?: return b
        if (head.size < 19 || String(head, 0, 8) != "OpusHead") return b
        fun u(at: Int) = head[at].toInt() and 255
        val preSkip = u(10) or (u(11) shl 8)
        val rate = u(12) or (u(13) shl 8) or (u(14) shl 16) or (u(15) shl 24)
        val audio = packets.drop(1).filter { it.isNotEmpty() && !(it.size >= 8 && String(it, 0, 8) == "OpusTags") }
        return if (audio.isEmpty()) b else mux(audio, preSkip, rate)
    }
}
