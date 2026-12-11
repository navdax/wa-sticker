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
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView

/**
 * Video/GIF bölüm seçici.
 * Önizleme kare, stickerın gerçek görünümüdür: seçilen aralık gerçek hızında döngüde oynar.
 * Önizlemede sürükleyerek konumlandırabilir, kaydırıcı ya da iki parmakla yakınlaştırabilirsin.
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
    private lateinit var inner: FrameLayout
    private lateinit var zoomBar: SeekBar
    private lateinit var zoomLbl: TextView
    private var content: View? = null
    private var video: VideoView? = null
    private var mp: MediaPlayer? = null
    private var movie: Movie? = null
    private var gifView: ImageView? = null
    private var gifBmp: Bitmap? = null
    private var playing = false
    private var t0 = 0L
    private var gen = 0
    private var zoom = 1f
    private var panX = 0f
    private var panY = 0f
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
        root.addView(Ui.label(this, "Bölüm ve boyut", 22f, true))
        root.addView(Ui.label(this, "Alttaki tutamaçlarla bölümü seç (en fazla 8 sn). Önizlemede sürükle: konumlandır · iki parmak ya da kaydırıcı: büyüt.", 12f, false, Ui.MUT))
        root.addView(Ui.gap(this, 8))

        box = FrameLayout(this)
        root.addView(box, LinearLayout.LayoutParams(-1, 0, 1f))
        inner = FrameLayout(this).apply {
            background = Ui.bg(this@TrimActivity, 0xFFEAEFE9.toInt(), 16); clipToOutline = true; clipChildren = true
        }
        box.addView(inner, FrameLayout.LayoutParams(100, 100, Gravity.CENTER))
        box.addOnLayoutChangeListener { _, l, tp, r, b, _, _, _, _ ->
            val side = minOf(r - l, b - tp)
            val lp = inner.layoutParams
            if (side > 0 && (lp.width != side || lp.height != side)) { lp.width = side; lp.height = side; inner.layoutParams = lp }
        }
        inner.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyTransform() }

        val zr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        zoomLbl = Ui.label(this, "Büyüt: 100%", 13f, true).apply {
            setOnClickListener { zoom = 1f; panX = 0f; panY = 0f; zoomBar.progress = 0; applyTransform() }
        }
        zoomBar = SeekBar(this).apply { max = 300; progress = 0 }
        zoomBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) { zoom = 1f + p / 100f; applyTransform() }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        zr.addView(zoomLbl, LinearLayout.LayoutParams(Ui.dp(this, 100), -2))
        zr.addView(zoomBar, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(zr)
        setupGestures()

        info = Ui.label(this, "", 14f, true, Ui.G).apply { setPadding(0, Ui.dp(this@TrimActivity, 6), 0, Ui.dp(this@TrimActivity, 4)) }
        root.addView(info)
        strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(HorizontalScrollView(this).apply { addView(strip); isHorizontalScrollBarEnabled = false }, LinearLayout.LayoutParams(-1, Ui.dp(this, 56)))

        bar = RangeBar(this, dur)
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        bar.onChange = { _, _ -> onDrag() }
        bar.onDone = { onRelease() }

        root.addView(Ui.row(this,
            Ui.btn(this, "Vazgeç", false) { setResult(RESULT_CANCELED); finish() },
            Ui.btn(this, "Tamam") {
                setResult(RESULT_OK, Intent().putExtra("s", bar.start).putExtra("e", bar.end)
                    .putExtra("z", zoom).putExtra("x", panX).putExtra("y", panY))
                finish()
            }))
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

    // ---- Yakınlaştırma / konumlandırma
    private fun applyTransform() {
        zoomLbl.text = "Büyüt: ${(zoom * 100).toInt()}%"
        val c = content ?: return
        c.scaleX = zoom; c.scaleY = zoom
        c.translationX = panX * inner.width; c.translationY = panY * inner.height
    }

    private fun setupGestures() {
        val sgd = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                zoom = (zoom * d.scaleFactor).coerceIn(1f, 4f)
                zoomBar.progress = ((zoom - 1f) * 100).toInt()
                applyTransform(); return true
            }
        })
        var lx = Float.NaN; var ly = Float.NaN
        inner.setOnTouchListener { v, e ->
            sgd.onTouchEvent(e)
            if (sgd.isInProgress || e.pointerCount > 1) { lx = Float.NaN; ly = Float.NaN }
            else when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { lx = e.x; ly = e.y }
                MotionEvent.ACTION_MOVE -> {
                    if (lx.isNaN()) { lx = e.x; ly = e.y }
                    else {
                        panX = (panX + (e.x - lx) / v.width).coerceIn(-1.5f, 1.5f)
                        panY = (panY + (e.y - ly) / v.height).coerceIn(-1.5f, 1.5f)
                        lx = e.x; ly = e.y; applyTransform()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { lx = Float.NaN; ly = Float.NaN }
            }
            true
        }
    }

    // ---- Oynatıcı kurulumu
    private fun setupPlayer() {
        if (isGif) {
            movie = contentResolver.openInputStream(u)?.use { Movie.decodeStream(it) }
            val m = movie
            if (m == null || m.width() <= 0 || m.duration() <= 0) { Toast.makeText(this, "GIF açılamadı", Toast.LENGTH_LONG).show(); finish(); return }
            val iv = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
            gifView = iv; content = iv
            inner.addView(iv, FrameLayout.LayoutParams(-1, -1))
            val k = minOf(1f, 480f / m.width())
            gifBmp = Bitmap.createBitmap(maxOf(1, (m.width() * k).toInt()), maxOf(1, (m.height() * k).toInt()), Bitmap.Config.ARGB_8888)
            t0 = SystemClock.uptimeMillis(); playing = true
        } else {
            val vv = VideoView(this)
            video = vv; content = vv
            inner.addView(vv, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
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
                        LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)).apply { rightMargin = Ui.dp(this@TrimActivity, 4) })
                }
            }
        }.start()
    }

    override fun onPause() { playing = false; video?.pause(); super.onPause() }
    override fun onResume() { super.onResume(); if (isGif || mp != null) { t0 = SystemClock.uptimeMillis(); video?.start(); playing = true } }
    override fun onDestroy() { h.removeCallbacks(tick); video?.stopPlayback(); super.onDestroy() }
}
