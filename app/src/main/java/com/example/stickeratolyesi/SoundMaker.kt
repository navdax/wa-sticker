package com.example.stickeratolyesi
import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Sticker sesi üretir: Ogg içinde Opus, mono. WhatsApp sınırları: en fazla 256 KB ve 10 sn.
 * (WhatsApp Android 2.26.48.10 ve üzeri sesi çalar; eski sürümler yok sayar.)
 */
object SoundMaker {
    private const val RATE = 24000
    const val MAX_BYTES = 256 * 1024L
    /** WhatsApp sınırı 10 sn; kodlayıcı payı için biraz altında. */
    const val MAX_MS = 9800L

    /** Kaynağın [st, en) sesini out dosyasına yazar (en fazla MAX_MS). Ses yoksa false. */
    fun make(c: Context, u: Uri, st: Long, en: Long, out: File, animMs: Int = 0): Boolean {
        val end = minOf(en, st + MAX_MS)
        val pcm = ByteArrayOutputStream()
        val first = AudioPcm.stream(c, u, st, end, { false }, RATE) { b, n -> pcm.write(b, 0, n) }
        if (first < 0) return false
        var data = pcm.toByteArray()
        val perMs = RATE / 1000 * 2   // 1 ms'lik bayt
        // Sesin başlangıcını bölümün başlangıcına hizala
        val off = ((first - st) * perMs).toInt()
        data = if (off > 0) ByteArray(off) + data else data.copyOfRange(minOf(-off, data.size), data.size)
        val max = ((end - st) * perMs).toInt()
        if (data.size > max) data = data.copyOf(max)
        if (data.size < perMs) return false
        // Hareketli stickerda ses, animasyon döngüsünün tam katı uzunlukta olur (loopta kayma olmaz)
        if (animMs > 0) {
            val natural = data.size / perMs
            var loops = maxOf(1, (natural + animMs - 201) / animMs)
            loops = minOf(loops, maxOf(1, (MAX_MS / animMs).toInt()))
            data = data.copyOf(loops * animMs * perMs)   // kısaysa sessizlikle tamamlar
        }
        encode(data, out)
        return out.length() in 1..MAX_BYTES
    }

    private fun encode(audio: ByteArray, out: File) {
        val samples = audio.size / 2L
        val pcm = audio.copyOf(audio.size + RATE / 25 * 2)   // kodlayıcı gecikmesi için 40 ms pay; sonda kırpılır
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, RATE, 1).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, 32000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        val packets = ArrayList<ByteArray>()
        var preSkip = 312
        try {
            enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start()
            val info = MediaCodec.BufferInfo()
            var pos = 0; var inDone = false; var idle = 0
            while (idle < 500) {
                if (!inDone) {
                    val i = enc.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = enc.getInputBuffer(i)!!
                        buf.clear()
                        val n = minOf(buf.remaining(), pcm.size - pos) and 1.inv()
                        val pts = (pos / 2) * 1_000_000L / RATE
                        if (n <= 0) { enc.queueInputBuffer(i, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { buf.put(pcm, pos, n); enc.queueInputBuffer(i, 0, n, pts, 0); pos += n }
                    }
                }
                val o = enc.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val h = enc.outputFormat.getByteBuffer("csd-0")?.duplicate()
                    if (h != null && h.remaining() >= 12) {
                        val a = ByteArray(h.remaining()); h.get(a)
                        if (String(a, 0, 8) == "OpusHead") preSkip = (a[10].toInt() and 255) or ((a[11].toInt() and 255) shl 8)
                    }
                } else if (o >= 0) {
                    idle = 0
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val ob = enc.getOutputBuffer(o)!!
                        ob.position(info.offset); ob.limit(info.offset + info.size)
                        val a = ByteArray(info.size); ob.get(a); packets.add(a)
                    }
                    val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    enc.releaseOutputBuffer(o, false)
                    if (eos) break
                } else if (inDone) idle++
            }
        } finally {
            try { enc.stop() } catch (e: Exception) {}
            enc.release()
        }
        if (packets.isNotEmpty()) out.writeBytes(OggOpus.mux(packets, preSkip, RATE, preSkip + samples * (48000L / RATE)))
    }
}
