package com.example.stickeratolyesi
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder

/** Videonun ses kanalını çözüp 16 kHz, mono, 16-bit PCM olarak akıtır (konuşma tanıma için). */
object AudioPcm {
    /**
     * [st, en) aralığındaki sesi sink'e (bayt dizisi, uzunluk) parça parça verir.
     * Dönüş: ilk ses bloğunun videodaki zamanı (ms); videoda ses yoksa -1.
     */
    fun stream(c: Context, u: Uri, st: Long, en: Long, cancelled: () -> Boolean, outRate: Int = 16000, sink: (ByteArray, Int) -> Unit): Long {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(c, u, null)
            var track = -1; var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) { track = i; fmt = f; break }
            }
            if (track < 0 || fmt == null) return -1
            ex.selectTrack(track)
            ex.seekTo(st * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            codec = dec
            dec.configure(fmt, null, null, 0); dec.start()
            var rate = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            var ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
            val info = MediaCodec.BufferInfo()
            var inDone = false; var outDone = false; var firstUs = -1L
            // Kutu süzgeçli yeniden örnekleme durumu (örnekleme hızını 16 kHz'e indirir)
            var acc = 0L; var cnt = 0; var phase = 0.0
            while (!outDone && !cancelled()) {
                if (!inDone) {
                    val ii = dec.dequeueInputBuffer(10_000)
                    if (ii >= 0) {
                        val ib = dec.getInputBuffer(ii)!!
                        val size = ex.readSampleData(ib, 0)
                        val ts = ex.sampleTime
                        if (size < 0 || ts > en * 1000) { dec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { dec.queueInputBuffer(ii, 0, size, ts, 0); ex.advance() }
                    }
                }
                val oi = dec.dequeueOutputBuffer(info, 10_000)
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = dec.outputFormat
                    rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE); ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else if (oi >= 0) {
                    if (info.size > 0) {
                        if (firstUs < 0) firstUs = info.presentationTimeUs
                        val ob = dec.getOutputBuffer(oi)!!
                        ob.position(info.offset); ob.limit(info.offset + info.size)
                        val sb = ob.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val frames = sb.remaining() / maxOf(ch, 1)
                        val out = ByteArray(((frames * outRate.toLong() / rate) + 4).toInt() * 2)
                        var o = 0
                        val step = rate / outRate.toDouble()
                        for (f in 0 until frames) {
                            var sum = 0
                            for (k in 0 until ch) sum += sb.get(f * ch + k).toInt()
                            acc += (sum / ch).toLong(); cnt++; phase += 1.0
                            if (phase >= step) {
                                val v = (acc / cnt).toInt().coerceIn(-32768, 32767)
                                // Kaynak hızı hedeften düşükse aynı örnek tekrarlanır (hız ve perde bozulmaz)
                                while (phase >= step && o + 2 <= out.size) {
                                    phase -= step
                                    out[o++] = v.toByte(); out[o++] = (v shr 8).toByte()
                                }
                                acc = 0; cnt = 0
                            }
                        }
                        if (o > 0) sink(out, o)
                    }
                    dec.releaseOutputBuffer(oi, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                }
            }
            return if (firstUs < 0) -1 else firstUs / 1000
        } finally {
            try { codec?.stop(); codec?.release() } catch (e: Exception) {}
            ex.release()
        }
    }
}
