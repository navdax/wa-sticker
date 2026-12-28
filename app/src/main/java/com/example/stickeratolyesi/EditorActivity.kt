package com.example.stickeratolyesi
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.widget.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.io.File
import java.io.FileOutputStream

/** Görsel düzenleyici: kes (serbest çizim), arka planı otomatik sil, yazı, kenarlık, geri al. */
class EditorActivity : Activity() {
    private lateinit var view: EditorView
    private lateinit var hint: TextView
    private lateinit var lassoBtn: Button
    private lateinit var borderBtn: Button
    private val borderNames = arrayOf("Kapalı", "İnce", "Orta", "Kalın")
    private lateinit var zoomBar: SeekBar
    private lateinit var zoomLbl: TextView
    private var seg: SubjectSegmenter? = null
    private var segBusy = false
    private fun dp(v: Int) = Ui.dp(this, v)
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val uri = intent.data ?: run { finish(); return }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG); setPadding(dp(12), dp(40), dp(12), dp(12)) }
        root.addView(Ui.label(this, "Düzenle", 22f, true).apply { setPadding(dp(4), 0, 0, dp(8)) })

        view = EditorView(this)
        root.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        view.onTextTap = { textDialog(it) }
        view.onLassoDone = { setLasso(false) }

        hint = Ui.label(this, "", 12f, false, Ui.MUT).apply { setPadding(dp(4), dp(8), dp(4), dp(8)) }
        root.addView(hint)

        val zr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        zoomLbl = Ui.label(this, "Boyut: 100%", 13f, true, Ui.INK)
        zoomBar = SeekBar(this).apply { max = 370; progress = 70 }
        zoomBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) view.setZoom((30 + p) / 100f)
                zoomLbl.text = "Boyut: ${30 + p}%"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) { view.beginTransform() }
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        view.onZoomChanged = { z -> zoomBar.progress = ((z * 100).toInt() - 30).coerceIn(0, 370) }
        zr.addView(zoomLbl, LinearLayout.LayoutParams(dp(96), -2))
        zr.addView(zoomBar, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(zr)

        val tools = LinearLayout(this)
        lassoBtn = tool("✂️\nKes") { setLasso(!view.lasso) }
        borderBtn = tool("▢\nKenarlık") {
            val i = view.cycleBorder(); updateBorderLabel(i)
        }
        tools.addView(lassoBtn, toolLp())
        tools.addView(tool("🪄\nArka plan") { removeBg() }, toolLp())
        tools.addView(tool("Aa\nYazı") { textDialog(null) }, toolLp())
        tools.addView(borderBtn, toolLp())
        tools.addView(tool("↩\nGeri al") { if (!view.undo()) toast("Geri alınacak bir şey yok") else updateBorderLabel(view.borderIdx) }, toolLp())
        root.addView(tools)

        root.addView(Ui.row(this,
            Ui.btn(this, "Vazgeç", false) { setResult(RESULT_CANCELED); finish() },
            Ui.btn(this, "Bitti") { save() }))
        setContentView(root)
        setLasso(false)

        Thread {
            val b = try { load(uri) } catch (e: Exception) { null }
            runOnUiThread {
                if (b == null) { toast("Görsel açılamadı"); finish() } else view.setInitial(
                    if (b.hasAlpha()) Maker.frame(b)   // saydam görsel: tamamı görünsün
                    else {
                        // Fotoğraf: kısa kenar kareyi doldurur (WhatsApp gibi); sürükleyip küçültebilirsin
                        val k = 512f / minOf(b.width, b.height)
                        Bitmap.createScaledBitmap(b, maxOf(512, (b.width * k).toInt()), maxOf(512, (b.height * k).toInt()), true)
                    })
            }
        }.start()
    }

    private fun load(uri: android.net.Uri): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { dec, info, _ ->
            dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val m = maxOf(info.size.width, info.size.height)
            if (m > 1024) {
                val k = 1024f / m
                dec.setTargetSize(maxOf(1, (info.size.width * k).toInt()), maxOf(1, (info.size.height * k).toInt()))
            }
        }

    private fun tool(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 12f; stateListAnimator = null; setPadding(0, 0, 0, 0)
        setTextColor(Ui.G); background = Ui.bg(this@EditorActivity, Ui.SOFT, 12)
        setOnClickListener { onClick() }
    }
    private fun toolLp() = LinearLayout.LayoutParams(0, dp(56), 1f).apply { setMargins(dp(3), 0, dp(3), 0) }

    private fun updateBorderLabel(i: Int) { borderBtn.text = "▢\nKenarlık: ${borderNames[i]}" }

    private fun setLasso(on: Boolean) {
        view.lasso = on
        lassoBtn.background = Ui.bg(this, if (on) Ui.G else Ui.SOFT, 12)
        lassoBtn.setTextColor(if (on) Color.WHITE else Ui.G)
        hint.text = if (on) "Sticker'ın etrafını parmağınla çiz; çizdiğin alan kalır, dışı silinir."
        else "Boşluğu sürükle: görseli taşı · iki parmak ya da kaydırıcı: büyüt/küçült · yazıya dokun: düzenle."
    }

    private fun segmenter(): SubjectSegmenter =
        seg ?: SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableForegroundBitmap().build()).also { seg = it }

    private fun resetSegmenter() { try { seg?.close() } catch (e: Exception) {}; seg = null }

    /** Arka planı siler. Aynı istemci tekrar kullanılır; hata olursa istemci yenilenip bir kez daha denenir. */
    private fun removeBg(retry: Boolean = true) {
        if (segBusy) { toast("Önceki işlem sürüyor, bir saniye bekle"); return }
        segBusy = true
        if (retry) toast("Arka plan siliniyor… (ilk seferde model indirilebilir, internet gerekir)")
        view.bake()
        val src = view.base.copy(Bitmap.Config.ARGB_8888, false)
        segmenter().process(InputImage.fromBitmap(src, 0))
            .addOnSuccessListener { r ->
                segBusy = false
                val fg = r.foregroundBitmap
                if (fg != null && !isFinishing) view.applySegment(fg.copy(Bitmap.Config.ARGB_8888, false)) else toast("Görselde ayrılacak bir konu bulunamadı")
            }
            .addOnFailureListener { e ->
                segBusy = false
                resetSegmenter()
                if (retry && !isFinishing) removeBg(false) else toast("Arka plan silinemedi: ${e.message}")
            }
    }

    override fun onDestroy() { resetSegmenter(); super.onDestroy() }

    private fun textDialog(item: EditorView.TextItem?) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val et = EditText(this).apply { setText(item?.text ?: ""); hint = "Yazı"; maxLines = 3 }
        val sz = SeekBar(this).apply { max = 140; progress = ((item?.size ?: 80f) - 24f).toInt().coerceIn(0, 140) }
        var color = item?.color ?: Color.WHITE
        val colors = intArrayOf(Color.WHITE, Color.BLACK, 0xFFFFD60A.toInt(), 0xFFFF453A.toInt(), 0xFF30D158.toInt(), 0xFF0A84FF.toInt())
        val row = LinearLayout(this)
        for (col in colors) {
            val d = Ui.bg(this, col, 20).apply { setStroke(dp(1), 0xFFB8C4BB.toInt()) }
            row.addView(View(this).apply { background = d; setOnClickListener { color = col } },
                LinearLayout.LayoutParams(dp(36), dp(36)).apply { setMargins(dp(4), dp(10), dp(4), dp(6)) })
        }
        box.addView(et); box.addView(Ui.label(this, "Boyut", 12f, false, Ui.MUT)); box.addView(sz); box.addView(row)
        val b = AlertDialog.Builder(this).setTitle(if (item == null) "Yazı ekle" else "Yazıyı düzenle").setView(box)
            .setPositiveButton("Tamam") { _, _ ->
                val txt = et.text.toString()
                if (txt.isNotBlank()) {
                    val size = 24f + sz.progress
                    if (item == null) view.addText(txt, size, color) else view.updateText(item, txt, size, color)
                }
            }
            .setNegativeButton("Vazgeç", null)
        if (item != null) b.setNeutralButton("Sil") { _, _ -> view.removeText(item) }
        b.show()
    }

    private fun save() {
        toast("Kaydediliyor…")
        Thread {
            try {
                val b = view.export()
                FileOutputStream(File(cacheDir, "out.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                runOnUiThread { setResult(RESULT_OK); finish() }
            } catch (e: Exception) { runOnUiThread { toast("Kaydedilemedi: ${e.message}") } }
        }.start()
    }
}
