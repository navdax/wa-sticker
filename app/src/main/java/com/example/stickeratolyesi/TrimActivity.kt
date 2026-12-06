package com.example.stickeratolyesi
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Movie
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView

/**
 * Video/GIF bölüm seçici.
 * Önizleme, seçilen aralığı gerçek hızında döngüde oynatır (video: VideoView, GIF: Movie).
 * Tutamacı sürüklerken o anın karesi gösterilir; bırakınca seçilen bölüm baştan oynar.
 */
class TrimActivity : Activity() {
    private lateinit var u: Uri
    private var t = ""
    private var dur = 0L
    private val isGif get() = t == "image/gif"
    private lateinit var bar: RangeBar
    private lateinit var info: TextView
    private lateinit var strip: LinearLayout
    private lateinit var box: FrameLayout
    private var video: VideoView? = null
    private var mp: MediaPlayer? = null
    private var movie: Movie? = null
    private var gifView: ImageView? = null
    private var gifBmp: Bitmap? = null
    private var playing = false
    private var t0 = 0L
    private var gen = 0
    private val h = Handler(Looper.getMainLooper())

    private val tick = object : Runnable {
        override fun run() {
            if (playing) { if (isGif) playGif() else loopVideo() }
            h.postDelayed(this, if (isGif) 33L else 40L)
        }
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        u = intent.data ?: run { finish(); return }
        t = intent.getStringExtra("t") ?: ""
        dur = intent.getLongExtra("d", 0L)
        if (dur <= 0L) { finish(); return }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG)
            setPadding(Ui.dp(this@TrimActivity, 16), Ui.dp(this@TrimActivity, 40), Ui.dp(this@TrimActivity, 16), Ui.dp(this@TrimActivity, 16))
        }
        root.addView(Ui.label(this, "Bölüm seç", 22f, true))
        root.addView(Ui.label(this, "Tutamaçları sürükle (en fazla 8 sn). Önizleme yalnızca seçtiğin bölümü döngüde oynatır.", 13f, false, Ui.MUT))
        root.addView(Ui.gap(this, 10))

        box = FrameLayout(this).apply { background = Ui.bg(this@TrimActivity, 0xFFEAEFE9.toInt(), 16); clipToOutline = true }
        root.addView(box, LinearLayout.LayoutParams(-1, 0, 1f))
        info = Ui.label(this, "", 14f, true, Ui.G).apply { setPadding(0, Ui.dp(this@TrimActivity, 10), 0, Ui.dp(this@TrimActivity, 6)) }
        root.addView(info)

        strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(HorizontalScrollView(this).apply { addView(strip); isHorizontalScrollBarEnabled = false }, LinearLayout.LayoutParams(-1, Ui.dp(this, 64)))

        bar = RangeBar(this, dur)
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        bar.onChange = { _, _ -> onDrag() }
        bar.onDone = { onRelease() }

        root.addView(Ui.row(this,
            Ui.btn(this, "Vazgeç", false) { setResult(RESULT_CANCELED); finish() },
            Ui.btn(this, "Tamam") { setResult(RESULT_OK, Intent().putExtra("s", bar.start).putExtra("e", bar.end)); finish() }))
        setContentView(root)
        info.text = span(bar.start, bar.end)
        setupPlayer()
        loadStrip()
        h.post(tick)
    }

    private fun span(a: Long, b: Long): String {
        val sec = (b - a) / 100 / 10.0
        return "Seçilen süre: $sec sn  (${a / 1000}.${(a % 1000) / 100} – ${b / 1000}.${(b % 1000) / 100} sn)"
    }

    // ---- Oynatıcı kurulumu
    private fun setupPlayer() {
        if (isGif) {
            movie = contentResolver.openInputStream(u)?.use { Movie.decodeStream(it) }
            val m = movie
            if (m == null || m.width() <= 0 || m.duration() <= 0) { Toast.makeText(this, "GIF açılamadı", Toast.LENGTH_LONG).show(); finish(); return }
            val iv = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
            gifView = iv
            box.addView(iv, FrameLayout.LayoutParams(-1, -1))
            val k = minOf(1f, 480f / m.width())
            gifBmp = Bitmap.createBitmap(maxOf(1, (m.width() * k).toInt()), maxOf(1, (m.height() * k).toInt()), Bitmap.Config.ARGB_8888)
            t0 = SystemClock.uptimeMillis(); playing = true
        } else {
            val vv = VideoView(this)
            video = vv
            box.addView(vv, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
            vv.setOnPreparedListener { p ->
                mp = p; p.setVolume(0f, 0f)
                p.seekTo(bar.start, MediaPlayer.SEEK_CLOSEST)
                vv.start(); playing = true
            }
            vv.setOnCompletionListener { p -> p.seekTo(bar.start, MediaPlayer.SEEK_CLOSEST); vv.start() }
            vv.setOnErrorListener { _, _, _ -> Toast.makeText(this, "Video oynatılamadı", Toast.LENGTH_LONG).show(); true }
            vv.setVideoURI(u)
        }
    }

    // ---- Döngü
    private fun loopVideo() {
        val vv = video ?: return; val p = mp ?: return
        val pos = vv.currentPosition
        if (pos >= bar.end || pos < bar.start - 250) p.seekTo(bar.start, MediaPlayer.SEEK_CLOSEST)
    }

    private fun renderGif(ms: Long) {
        val m = movie ?: return; val b = gifBmp ?: return
        m.setTime(ms.toInt().coerceIn(0, maxOf(m.duration() - 1, 0)))
        b.eraseColor(Color.TRANSPARENT)
        val cv = Canvas(b); val k = b.width.toFloat() / m.width()
        cv.scale(k, k); m.draw(cv, 0f, 0f)
        gifView?.setImageBitmap(b); gifView?.invalidate()
    }

    private fun playGif() {
        val len = maxOf(bar.end - bar.start, 1L)
        renderGif(bar.start + (SystemClock.uptimeMillis() - t0) % len)
    }

    // ---- Tutamaç etkileşimi
    private fun onDrag() {
        info.text = span(bar.start, bar.end)
        playing = false
        val at = if (bar.drag == 1) bar.start else maxOf(bar.start, bar.end - 50)
        if (isGif) renderGif(at) else { video?.pause(); mp?.seekTo(at, MediaPlayer.SEEK_CLOSEST_SYNC) }
    }

    private fun onRelease() {
        t0 = SystemClock.uptimeMillis()
        if (!isGif) { mp?.seekTo(bar.start, MediaPlayer.SEEK_CLOSEST); video?.start() }
        playing = true
        loadStrip()
    }

    // ---- Kare şeridi (seçilen bölümden 8 küçük kare)
    private fun loadStrip() {
        val st = bar.start; val en = bar.end; val my = ++gen
        Thread {
            val fr = try { Media.frames(this, u, t, st, en, 8) } catch (e: Exception) { emptyList() }
            runOnUiThread {
                if (my != gen || isFinishing) return@runOnUiThread
                strip.removeAllViews()
                for (b in fr.take(8)) {
                    strip.addView(ImageView(this).apply { setImageBitmap(b); scaleType = ImageView.ScaleType.CENTER_CROP },
                        LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64)).apply { rightMargin = Ui.dp(this@TrimActivity, 4) })
                }
            }
        }.start()
    }

    override fun onPause() { playing = false; video?.pause(); super.onPause() }
    override fun onResume() { super.onResume(); if (isGif || mp != null) { t0 = SystemClock.uptimeMillis(); video?.start(); playing = true } }
    override fun onDestroy() { h.removeCallbacks(tick); video?.stopPlayback(); super.onDestroy() }
}
