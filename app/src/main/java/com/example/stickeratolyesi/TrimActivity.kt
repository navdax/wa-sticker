package com.example.stickeratolyesi
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Movie
import android.graphics.Typeface
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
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
    private var fill = 1f
    private var panX = 0f
    private var panY = 0f
    private var cues: List<Cue> = emptyList()
    private lateinit var capView: TextView
    private lateinit var subBtn: Button
    private lateinit var sndBox: CheckBox
    private lateinit var progress: ProgressBar
    private lateinit var progressLbl: TextView
    private var gifPos = 0L
    @Volatile private var cancelSubs = false
    private val subLabel = "💬  Otomatik altyazı ekle"
    private val h = Handler(Looper.getMainLooper())

    private val tick = object : Runnable {
        override fun run() {
            if (playing) { if (isGif) playGif() else loopVideo() }
            updateCaption()
            updateProgress()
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
        root.addView(Ui.label(this, "Alttaki tutamaçlarla bölümü seç (en fazla 8 sn). Önizlemede sürükle: konumlandır · iki parmak ya da kaydırıcı: büyüt. “Büyüt” yazısına dokun: doldur / sığdır.", 12f, false, Ui.MUT))
        root.addView(Ui.gap(this, 8))

        box = FrameLayout(this)
        root.addView(box, LinearLayout.LayoutParams(-1, 0, 1f))
        val pr = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(Ui.G)
        }
        progressLbl = Ui.label(this, "", 12f, false, Ui.MUT).apply { gravity = Gravity.END }
        pr.addView(progress, LinearLayout.LayoutParams(0, -2, 1f))
        pr.addView(progressLbl, LinearLayout.LayoutParams(Ui.dp(this, 96), -2))
        root.addView(pr)
        inner = FrameLayout(this).apply {
            background = Ui.bg(this@TrimActivity, 0xFFEAEFE9.toInt(), 16); clipToOutline = true; clipChildren = true
        }
        box.addView(inner, FrameLayout.LayoutParams(100, 100, Gravity.CENTER))
        box.addOnLayoutChangeListener { _, l, tp, r, b, _, _, _, _ ->
            val side = minOf(r - l, b - tp)
            val lp = inner.layoutParams
            if (side > 0 && (lp.width != side || lp.height != side)) { lp.width = side; lp.height = side; inner.layoutParams = lp }
        }
        inner.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyTransform(); sizeCaption() }

        val zr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        zoomLbl = Ui.label(this, "Büyüt: 100%", 13f, true).apply {
            setOnClickListener {   // dokun: doldur <-> sığdır
                setZoomTo(if (zoom > 1.01f) 1f else fill); panX = 0f; panY = 0f; applyTransform()
            }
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
        subBtn = Ui.btn(this, subLabel, false) { subtitleMenu() }
        subBtn.layoutParams = LinearLayout.LayoutParams(-1, Ui.dp(this, 42)).apply { topMargin = Ui.dp(this@TrimActivity, 4) }
        if (isGif) subBtn.visibility = View.GONE   // GIF'te ses yok
        root.addView(subBtn)
        sndBox = CheckBox(this).apply {
            text = "🔊  Videonun sesini stickera ekle"; setTextColor(Ui.INK)
            setOnCheckedChangeListener { _, on -> val v = if (on) 1f else 0f; try { mp?.setVolume(v, v) } catch (e: Exception) {} }
        }
        if (isGif) sndBox.visibility = View.GONE
        root.addView(sndBox)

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
                    .putExtra("z", zoom).putExtra("x", panX).putExtra("y", panY).putExtra("subs", Captions.toJson(cues)).putExtra("snd", sndBox.isChecked))
                finish()
            }))
        setContentView(root)
        info.text = span(bar.start, bar.end)
        setupPlayer()
        capView = TextView(this).apply {
            gravity = Gravity.CENTER; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            setShadowLayer(6f, 0f, 0f, Color.BLACK); maxLines = 3; visibility = View.GONE
        }
        inner.addView(capView, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        loadStrip()
        h.post(tick)
    }

    private fun span(a: Long, b: Long): String {
        val sec = (b - a) / 100 / 10.0
        return "Seçilen süre: $sec sn  (${a / 1000}.${(a % 1000) / 100} – ${b / 1000}.${(b % 1000) / 100} sn)"
    }

    // ---- Otomatik altyazı
    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()
    /** Uzun hata metinlerini kaydırılabilir ve seçilebilir bir pencerede gösterir. */
    private fun showError(msg: String) {
        val tv = TextView(this).apply {
            text = msg; textSize = 13f; setTextIsSelectable(true)
            setPadding(Ui.dp(this@TrimActivity, 20), Ui.dp(this@TrimActivity, 12), Ui.dp(this@TrimActivity, 20), 0)
        }
        AlertDialog.Builder(this).setTitle("Altyazı oluşturulamadı").setView(ScrollView(this).apply { addView(tv) })
            .setPositiveButton("Tamam", null).show()
    }
    private fun fmt(ms: Long) = "${ms / 1000}.${(ms % 1000) / 100} sn"

    private fun sizeCaption() {
        if (!::capView.isInitialized || inner.height <= 0) return
        capView.setTextSize(TypedValue.COMPLEX_UNIT_PX, inner.height * 38f / 512f)
        capView.setPadding(inner.width / 32, 0, inner.width / 32, inner.height * 14 / 512)
    }

    /** Önizlemede o anki altyazı satırını gösterir (sticker'a yazılacak olanla aynı konum ve oran). */
    private fun updateCaption() {
        if (!::capView.isInitialized) return
        val txt = if (cues.isEmpty() || isGif) "" else Captions.at(cues, (video?.currentPosition ?: 0).toLong())?.text ?: ""
        if (capView.text.toString() != txt) capView.text = txt
        val vis = if (txt.isEmpty()) View.GONE else View.VISIBLE
        if (capView.visibility != vis) capView.visibility = vis
    }

    private fun refreshSubLabel() {
        subBtn.text = if (cues.isEmpty()) subLabel else "💬  Altyazı: ${cues.size} satır (düzenle)"
    }

    private fun subtitleMenu() {
        if (cues.isEmpty()) { chooseLang(); return }
        AlertDialog.Builder(this).setTitle("Altyazı (${cues.size} satır)")
            .setItems(arrayOf("Düzenle", "Yeniden oluştur", "Kaldır")) { _, i ->
                when (i) {
                    0 -> editCues()
                    1 -> chooseLang()
                    else -> { cues = emptyList(); refreshSubLabel() }
                }
            }.show()
    }

    private fun chooseLang() {
        AlertDialog.Builder(this).setTitle("Videodaki konuşma dili")
            .setItems(Subtitler.LANGS.map { it.label }.toTypedArray()) { _, i -> startSubs(Subtitler.LANGS[i]) }
            .show()
    }

    private fun askKey(then: () -> Unit) {
        val et = EditText(this).apply { hint = "gsk_..."; setText(Subtitler.key(this@TrimActivity)); setSingleLine() }
        AlertDialog.Builder(this).setTitle("Groq API anahtarı")
            .setMessage("Altyazı için ücretsiz bir anahtar gerekir:\nconsole.groq.com → giriş yap → API Keys → Create API Key.\n\nSeçtiğin bölümün sesi yazıya çevrilmek üzere Groq'a gönderilir.")
            .setView(et)
            .setPositiveButton("Kaydet") { _, _ -> Subtitler.setKey(this, et.text.toString()); if (Subtitler.key(this).isNotEmpty()) then() }
            .setNegativeButton("Vazgeç", null).show()
    }

    private fun startSubs(l: Subtitler.Lang) {
        if (Subtitler.key(this).isEmpty()) { askKey { startSubs(l) }; return }
        cancelSubs = false
        val dlg = AlertDialog.Builder(this).setTitle("Altyazı").setMessage("Konuşma yazıya çevriliyor…").setCancelable(false)
            .setNegativeButton("İptal") { _, _ -> cancelSubs = true }.create()
        dlg.show()
        val st = bar.start; val en = bar.end
        Thread {
            try {
                val res = Subtitler.transcribe(this, l, u, st, en) { cancelSubs }
                runOnUiThread {
                    if (cancelSubs || isFinishing) return@runOnUiThread
                    dlg.dismiss()
                    if (res.isEmpty()) toast("Bu bölümde konuşma bulunamadı. Dili ve bölümü kontrol et.")
                    else { cues = res; refreshSubLabel(); editCues() }
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    if (cancelSubs || isFinishing) return@runOnUiThread
                    dlg.dismiss()
                    val m = e.message ?: e.toString()
                    if (m.contains("401")) { Subtitler.setKey(this, ""); askKey { startSubs(l) } } else showError(m)
                }
            }
        }.start()
    }

    /** Satırları düzenle; boş bırakılan satır silinir. */
    private fun editCues() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(this@TrimActivity, 16), Ui.dp(this@TrimActivity, 8), Ui.dp(this@TrimActivity, 16), 0) }
        val fields = ArrayList<Pair<Cue, EditText>>()
        for (c in cues) {
            col.addView(Ui.label(this, "${fmt(c.start)} – ${fmt(c.end)}", 11f, false, Ui.MUT))
            val et = EditText(this).apply { setText(c.text); maxLines = 3 }
            col.addView(et); fields.add(c to et)
        }
        AlertDialog.Builder(this).setTitle("Altyazıyı düzenle")
            .setView(ScrollView(this).apply { addView(col) })
            .setPositiveButton("Tamam") { _, _ ->
                cues = fields.mapNotNull { (c, et) -> val t2 = et.text.toString().trim(); if (t2.isEmpty()) null else Cue(c.start, c.end, t2) }
                refreshSubLabel()
            }
            .setNegativeButton("Vazgeç", null).show()
    }

    /** Seçili bölümde oynatmanın neresinde olunduğunu gösterir. */
    private fun updateProgress() {
        if (!playing) return
        val pos = if (isGif) gifPos else (video?.currentPosition ?: 0).toLong()
        val len = maxOf(bar.end - bar.start, 1L)
        val at = (pos - bar.start).coerceIn(0L, len)
        progress.progress = (at * 1000 / len).toInt()
        progressLbl.text = "${fmt(at).removeSuffix(" sn")} / ${fmt(len)}"
        bar.playhead = bar.start + at
    }

    // ---- Yakınlaştırma / konumlandırma
    private fun setZoomTo(z: Float) { zoom = z; zoomBar.progress = ((z - 1f) * 100).toInt(); applyTransform() }

    /** Kaynak kare değilse başlangıçta kareyi dolduracak kadar yakınlaştır. */
    private fun startFilled(w: Int, hgt: Int) {
        if (w <= 0 || hgt <= 0) return
        fill = maxOf(w, hgt).toFloat() / minOf(w, hgt)
        zoomBar.max = maxOf(300, ((fill - 1f) * 100).toInt() + 200)
        setZoomTo(fill)
    }

    private fun applyTransform() {
        zoomLbl.text = "Büyüt: ${(zoom * 100).toInt()}%"
        val c = content ?: return
        c.scaleX = zoom; c.scaleY = zoom
        c.translationX = panX * inner.width; c.translationY = panY * inner.height
    }

    private fun setupGestures() {
        val sgd = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                zoom = (zoom * d.scaleFactor).coerceIn(1f, maxOf(4f, fill * 2))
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
            startFilled(m.width(), m.height())
        } else {
            val vv = VideoView(this)
            video = vv; content = vv
            inner.addView(vv, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
            vv.setOnPreparedListener { p ->
                mp = p; val v = if (sndBox.isChecked) 1f else 0f; p.setVolume(v, v)
                p.seekTo(bar.start, MediaPlayer.SEEK_CLOSEST)
                vv.start(); playing = true
                startFilled(p.videoWidth, p.videoHeight)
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
        gifPos = bar.start + (SystemClock.uptimeMillis() - t0) % len
        renderGif(gifPos)
    }

    // ---- Tutamaç etkileşimi
    private fun onDrag() {
        info.text = span(bar.start, bar.end)
        playing = false
        bar.playhead = -1L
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
