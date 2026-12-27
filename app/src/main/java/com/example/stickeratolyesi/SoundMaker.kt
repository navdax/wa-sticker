package com.example.stickeratolyesi
import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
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

    /** Kaynağın [st, en) sesini out dosyasına yazar (en fazla 8 sn). Ses yoksa false. */
    fun make(c: Context, u: Uri, st: Long, en: Long, out: File): Boolean {
        val end = minOf(en, st + 8000)
        val pcm = ByteArrayOutputStream()
        if (AudioPcm.stream(c, u, st, end, { false }, RATE) { b, n -> pcm.write(b, 0, n) } < 0) return false
        var data = pcm.toByteArray()
        val max = ((end - st) * RATE / 1000 * 2).toInt()
        if (data.size > max) data = data.copyOf(max)
        if (data.size < 2) return false
        encode(data, out)
        return out.length() in 1..MAX_BYTES
    }

    private fun encode(pcm: ByteArray, out: File) {
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, RATE, 1).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, 32000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        var mux: MediaMuxer? = null
        try {
            enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start()
            val m = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
            mux = m
            val info = MediaCodec.BufferInfo()
            var pos = 0; var inDone = false; var track = -1; var started = false
            while (true) {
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
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = m.addTrack(enc.outputFormat); m.start(); started = true }
                else if (o >= 0) {
                    if (started && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0)
                        m.writeSampleData(track, enc.getOutputBuffer(o)!!, info)
                    val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    enc.releaseOutputBuffer(o, false)
                    if (eos) break
                }
            }
            if (started) m.stop()
        } finally {
            try { enc.stop() } catch (e: Exception) {}
            enc.release()
            try { mux?.release() } catch (e: Exception) {}
        }
    }
}
