package com.example.stickeratolyesi
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 512x512'lik sticker tuvali: görseli taşıma/yakınlaştırma, kesme (serbest çizim), otomatik arka plan sonucu,
 * yazılar ve kenarlık. Tüm koordinatlar 512x512 tuval koordinatlarıdır.
 */
class EditorView(c: Context) : View(c) {
    class TextItem(var text: String, var x: Float, var y: Float, var size: Float, var color: Int)
    private class Snap(val b: Bitmap, val t: List<TextItem>, val border: Int, val z: Float, val x: Float, val y: Float)

    companion object {
        const val S = 512
        val BORDERS = intArrayOf(0, 8, 16, 26)
        const val ZMIN = 0.3f
        const val ZMAX = 4f
    }

    var base: Bitmap = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888)
        private set
    val texts = ArrayList<TextItem>()
    var borderIdx = 0
        private set
    val zoom: Float get() = bz
    var lasso = false
    var onTextTap: ((TextItem) -> Unit)? = null
    var onLassoDone: (() -> Unit)? = null
    var onZoomChanged: ((Float) -> Unit)? = null

    // Görselin tuvaldeki dönüşümü: merkez etrafında bz kat büyütme, sonra (bx, by) kaydırma
    private var bz = 1f
    private var bx = 0f
    private var by = 0f

    private val undo = ArrayList<Snap>()
    private var cache: Bitmap? = null
    private var ox = 0f; private var oy = 0f; private var sc = 1f
    private val checker = Paint().apply {
        val b = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b); cv.drawColor(0xFFFFFFFF.toInt())
        val p = Paint().apply { color = 0xFFE6ECE7.toInt() }
        cv.drawRect(0f, 0f, 16f, 16f, p); cv.drawRect(16f, 16f, 32f, 32f, p)
        shader = BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val lassoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Ui.G; strokeWidth = Ui.dp(c, 3).toFloat()
        pathEffect = DashPathEffect(floatArrayOf(20f, 12f), 0f)
    }
    private val path = Path()
    private var drawing = false
    private var sel: TextItem? = null
    private var dx = 0f; private var dy = 0f; private var moved = false
    private var panning = false; private var panMoved = false
    private var lx = 0f; private var ly = 0f

    private val sgd = ScaleGestureDetector(c, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(d: ScaleGestureDetector): Boolean { push(); return true }
        override fun onScale(d: ScaleGestureDetector): Boolean {
            bz = (bz * d.scaleFactor).coerceIn(ZMIN, ZMAX); changed(); onZoomChanged?.invoke(bz); return true
        }
    })

    // ---- Durum
    private fun snap() = Snap(base, texts.map { TextItem(it.text, it.x, it.y, it.size, it.color) }, borderIdx, bz, bx, by)
    private fun push() { undo.add(snap()); if (undo.size > 20) undo.removeAt(0) }
    private fun changed() { cache = null; invalidate() }

    fun undo(): Boolean {
        val s = undo.removeLastOrNull() ?: return false
        base = s.b; texts.clear(); texts.addAll(s.t); borderIdx = s.border; bz = s.z; bx = s.x; by = s.y
        changed(); onZoomChanged?.invoke(bz); return true
    }
    fun setInitial(b: Bitmap) {
        base = b; undo.clear(); texts.clear(); borderIdx = 0; bz = 1f; bx = 0f; by = 0f
        changed(); onZoomChanged?.invoke(bz)
    }
    /** Kaydırıcıyla yakınlaştırmadan önce çağrılır (geri alınabilsin diye). */
    fun beginTransform() { push() }
    fun setZoom(z: Float) { bz = z.coerceIn(ZMIN, ZMAX); changed() }
    /** Taşıma/yakınlaştırmayı görsele işler; kesme ve arka plan silme işlemlerinden önce gerekir. */
    fun bake() {
        if (bz == 1f && bx == 0f && by == 0f && base.width == S && base.height == S) return
        val o = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888)
        val cv = Canvas(o); cv.translate(bx, by); cv.scale(bz, bz, S / 2f, S / 2f); drawBase(cv)
        base = o; bz = 1f; bx = 0f; by = 0f; changed(); onZoomChanged?.invoke(bz)
    }
    /** Görsel tuvalden büyük olabilir (kareyi dolduran fotoğraf); her zaman ortalanır. */
    private fun drawBase(cv: Canvas) { cv.drawBitmap(base, (S - base.width) / 2f, (S - base.height) / 2f, bmpPaint) }
    fun applySegment(b: Bitmap) {
        push(); base = autoCrop(b); bz = 1f; bx = 0f; by = 0f; changed(); onZoomChanged?.invoke(bz)
    }
    fun cycleBorder(): Int { push(); borderIdx = (borderIdx + 1) % BORDERS.size; changed(); return borderIdx }
    fun addText(s: String, size: Float, color: Int) { push(); texts.add(TextItem(s, S / 2f, S / 2f, size, color)); changed() }
    fun updateText(t: TextItem, s: String, size: Float, color: Int) { push(); t.text = s; t.size = size; t.color = color; changed() }
    fun removeText(t: TextItem) { push(); texts.remove(t); changed() }
    fun export(): Bitmap = compose(true)

    // ---- Görüntü üretimi
    private fun lum(c: Int) = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)

    private fun drawText(cv: Canvas, t: TextItem) {
        val lines = t.text.split("\n")
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = t.size; color = t.color; textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val stroke = Paint(fill).apply {
            style = Paint.Style.STROKE; strokeWidth = t.size / 6f; strokeJoin = Paint.Join.ROUND
            color = if (lum(t.color) > 150f) Color.BLACK else Color.WHITE
        }
        val lh = t.size * 1.15f
        var y = t.y - (lines.size - 1) * lh / 2f + t.size * 0.35f
        for (l in lines) { cv.drawText(l, t.x, y, stroke); cv.drawText(l, t.x, y, fill); y += lh }
    }

    private fun compose(quality: Boolean): Bitmap {
        val layer = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888)
        val lc = Canvas(layer)
        lc.save(); lc.translate(bx, by); lc.scale(bz, bz, S / 2f, S / 2f)
        drawBase(lc)
        lc.restore()
        Maker.round(layer)
        for (t in texts) drawText(lc, t)
        val r = BORDERS[borderIdx].toFloat()
        if (r <= 0f) return layer
        val k = (S - 2 * r) / S
        val m = Matrix().apply { postScale(k, k, S / 2f, S / 2f) }
        val out = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888)
        val oc = Canvas(out)
        val tint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN) }
        val rings = if (quality) listOf(r to 28, r * 0.55f to 20) else listOf(r to 16)
        for ((rad, n) in rings) for (i in 0 until n) {
            val a = 2.0 * Math.PI * i / n
            val mm = Matrix(m); mm.postTranslate((cos(a) * rad).toFloat(), (sin(a) * rad).toFloat())
            oc.drawBitmap(layer, mm, tint)
        }
        oc.drawBitmap(layer, m, bmpPaint)
        return out
    }

    /** Saydam olmayan alanın sınırlarına kırpıp tuvale yeniden oturtur. */
    private fun autoCrop(b: Bitmap): Bitmap {
        val w = b.width; val h = b.height
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        var l = w; var t = h; var r = -1; var bt = -1
        for (y in 0 until h) for (x in 0 until w) if ((px[y * w + x] ushr 24) > 8) {
            if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > bt) bt = y
        }
        if (r < l || bt < t) return Maker.frame(b)
        return Maker.frame(Bitmap.createBitmap(b, l, t, r - l + 1, bt - t + 1))
    }

    // ---- Çizim
    override fun onDraw(cv: Canvas) {
        val side = min(width, height) - Ui.dp(context, 8).toFloat()
        sc = side / S; ox = (width - side) / 2f; oy = (height - side) / 2f
        val bmp = cache ?: compose(false).also { cache = it }
        cv.save(); cv.translate(ox, oy); cv.scale(sc, sc)
        cv.drawRect(0f, 0f, S.toFloat(), S.toFloat(), checker)
        cv.drawBitmap(bmp, 0f, 0f, bmpPaint)
        cv.restore()
        if (lasso && drawing) cv.drawPath(path, lassoPaint)
    }

    // ---- Dokunma
    private fun hit(t: TextItem, x: Float, y: Float): Boolean {
        val lines = t.text.split("\n")
        val w = (lines.maxOfOrNull { it.length } ?: 1) * t.size * 0.6f / 2f + 24f
        val h = lines.size * t.size * 1.15f / 2f + 24f
        return x in (t.x - w)..(t.x + w) && y in (t.y - h)..(t.y + h)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!lasso) {
            sgd.onTouchEvent(e)
            if (sgd.isInProgress || e.pointerCount > 1) { panning = false; sel = null; return true }
        }
        val cx = (e.x - ox) / sc; val cy = (e.y - oy) / sc
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                if (lasso) { path.reset(); path.moveTo(e.x, e.y); drawing = true }
                else {
                    sel = texts.lastOrNull { hit(it, cx, cy) }
                    val s = sel
                    if (s != null) { dx = s.x - cx; dy = s.y - cy; moved = false; panning = false }
                    else { panning = true; panMoved = false; lx = e.x; ly = e.y }
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (lasso && drawing) { path.lineTo(e.x, e.y); invalidate() }
                else if (panning) {
                    if (!panMoved) { push(); panMoved = true }
                    bx += (e.x - lx) / sc; by += (e.y - ly) / sc; lx = e.x; ly = e.y; changed()
                } else sel?.let {
                    if (!moved) { push(); moved = true }
                    it.x = cx + dx; it.y = cy + dy; cache = null; invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (lasso && drawing) { drawing = false; applyLasso() }
                else {
                    val s = sel
                    if (s != null && !moved && e.actionMasked == MotionEvent.ACTION_UP) onTextTap?.invoke(s)
                    sel = null; panning = false
                }
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    private fun applyLasso() {
        val bounds = RectF(); path.computeBounds(bounds, true)
        if (bounds.width() < 24f || bounds.height() < 24f) { path.reset(); invalidate(); return }
        val p = Path()
        path.transform(Matrix().apply { postTranslate(-ox, -oy); postScale(1f / sc, 1f / sc) }, p)
        p.close()
        push(); bake()
        val mask = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888)
        Canvas(mask).drawPath(p, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.BLACK })
        val out = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888)
        val oc = Canvas(out)
        oc.drawBitmap(base, 0f, 0f, null)
        oc.drawBitmap(mask, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        base = autoCrop(out)
        path.reset(); lasso = false; changed(); onLassoDone?.invoke()
    }
}
