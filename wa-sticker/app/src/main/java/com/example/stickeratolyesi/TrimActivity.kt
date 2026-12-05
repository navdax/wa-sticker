package com.example.stickeratolyesi
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Video/GIF bölüm seçici: seçilen aralığın tüm sekansı hem şerit olarak hem de döngüde oynatılarak gösterilir. */
class TrimActivity : Activity() {
    private lateinit var u: Uri
    private var t = ""
    private var dur = 0L
    private lateinit var bar: RangeBar
    private lateinit var info: TextView
    private lateinit var preview: ImageView
    private lateinit var strip: LinearLayout
    private val h = Handler(Looper.getMainLooper())
    private var frames: List<Bitmap> = emptyList()
    private var idx = 0
    private var stepMs = 120L
    private var gen = 0

    private val tick = object : Runnable {
        override fun run() {
            if (frames.isNotEmpty()) { idx = (idx + 1) % frames.size; preview.setImageBitmap(frames[idx]) }
            h.postDelayed(this, stepMs)
        }
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        u = intent.data ?: run { finish(); return }
        t = intent.getStringExtra("t") ?: ""
        dur = intent.getLongExtra("d", 0L)
        if (dur <= 0L) { finish(); return }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG); setPadding(Ui.dp(this@TrimActivity, 16), Ui.dp(this@TrimActivity, 40), Ui.dp(this@TrimActivity, 16), Ui.dp(this@TrimActivity, 16)) }
        root.addView(Ui.label(this, "Bölüm seç", 22f, true))
        root.addView(Ui.label(this, "Tutamaçları sürükle (en fazla 8 sn). Aşağıda seçtiğin sekans döngüde oynar.", 13f, false, Ui.MUT))
        root.addView(Ui.gap(this, 10))

        preview = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; background = Ui.bg(this@TrimActivity, 0xFFEAEFE9.toInt(), 16) }
        root.addView(preview, LinearLayout.LayoutParams(-1, 0, 1f))
        info = Ui.label(this, "", 14f, true, Ui.G).apply { setPadding(0, Ui.dp(this@TrimActivity, 10), 0, Ui.dp(this@TrimActivity, 6)) }
        root.addView(info)

        strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(HorizontalScrollView(this).apply { addView(strip); isHorizontalScrollBarEnabled = false }, LinearLayout.LayoutParams(-1, Ui.dp(this, 64)))

        bar = RangeBar(this, dur)
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        bar.onChange = { a, b -> info.text = span(a, b) }
        bar.onDone = { reload() }

        root.addView(Ui.row(this,
            Ui.btn(this, "Vazgeç", false) { setResult(RESULT_CANCELED); finish() },
            Ui.btn(this, "Tamam") { setResult(RESULT_OK, Intent().putExtra("s", bar.start).putExtra("e", bar.end)); finish() }))
        setContentView(root)
        info.text = span(bar.start, bar.end)
        reload()
    }

    private fun span(a: Long, b: Long): String {
        val sec = (b - a) / 100 / 10.0
        return "Seçilen süre: $sec sn  (${a / 1000}.${(a % 1000) / 100} – ${b / 1000}.${(b % 1000) / 100} sn)"
    }

    private fun reload() {
        val st = bar.start; val en = bar.end; val my = ++gen
        val count = ((en - st) / 150L).toInt().coerceIn(8, 24)
        Thread {
            val fr = try { Media.frames(this, u, t, st, en, count) } catch (e: Exception) { emptyList() }
            runOnUiThread {
                if (my != gen || isFinishing) return@runOnUiThread
                frames = fr; idx = -1
                stepMs = if (fr.isEmpty()) 120L else ((en - st) / fr.size).coerceIn(60L, 500L)
                strip.removeAllViews()
                val n = minOf(8, fr.size)
                for (i in 0 until n) {
                    val b = fr[i * fr.size / n]
                    strip.addView(ImageView(this).apply { setImageBitmap(b); scaleType = ImageView.ScaleType.CENTER_CROP },
                        LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64)).apply { rightMargin = Ui.dp(this@TrimActivity, 4) })
                }
                h.removeCallbacks(tick); h.post(tick)
            }
        }.start()
    }

    override fun onDestroy() { h.removeCallbacks(tick); super.onDestroy() }
}
