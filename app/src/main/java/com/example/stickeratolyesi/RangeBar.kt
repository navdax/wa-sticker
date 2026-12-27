package com.example.stickeratolyesi
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/** İki tutamaçlı aralık çubuğu: başlangıç/bitiş (ms). En fazla maxSpan, en az minSpan. */
class RangeBar(c: Context, private val total: Long, private val maxSpan: Long = 8000L, minSpanWanted: Long = 500L) : View(c) {
    private val minSpan = minOf(minSpanWanted, maxOf(total / 2, 1L))
    var start = 0L
    var end = minOf(total, maxSpan)
    /** Oynatma konumu (ms); -1 ise çizilmez. */
    var playhead = -1L
        set(v) { field = v; invalidate() }
    var onChange: ((Long, Long) -> Unit)? = null
    var onDone: (() -> Unit)? = null

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD5E3D9.toInt() }
    private val sel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.G }
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.G; style = Paint.Style.STROKE; strokeWidth = Ui.dp(c, 3).toFloat() }
    private val pad = Ui.dp(c, 18).toFloat()
    /** 0: sürüklenmiyor, 1: başlangıç, 2: bitiş tutamacı */
    var drag = 0
        private set

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(context, 56))
    }
    private fun xOf(ms: Long) = pad + (width - 2 * pad) * ms / maxOf(total, 1L).toFloat()
    private fun msOf(x: Float) = (((x - pad) / maxOf(width - 2 * pad, 1f)) * total).toLong().coerceIn(0L, total)

    override fun onDraw(cv: Canvas) {
        val cy = height / 2f; val th = Ui.dp(context, 8).toFloat()
        cv.drawRoundRect(RectF(pad, cy - th / 2, width - pad, cy + th / 2), th, th, track)
        cv.drawRoundRect(RectF(xOf(start), cy - th / 2, xOf(end), cy + th / 2), th, th, sel)
        if (playhead >= 0) {
            val x = xOf(playhead); val w = Ui.dp(context, 2).toFloat()
            cv.drawRect(x - w, cy - th * 1.6f, x + w, cy + th * 1.6f, Paint().apply { color = Ui.INK })
        }
        val r = Ui.dp(context, 11).toFloat()
        for (x in floatArrayOf(xOf(start), xOf(end))) { cv.drawCircle(x, cy, r, knob); cv.drawCircle(x, cy, r, ring) }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                drag = if (abs(e.x - xOf(start)) <= abs(e.x - xOf(end))) 1 else 2
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val m = msOf(e.x)
                if (drag == 1) start = m.coerceIn(maxOf(0L, end - maxSpan), end - minSpan)
                else if (drag == 2) end = m.coerceIn(start + minSpan, minOf(total, start + maxSpan))
                invalidate(); onChange?.invoke(start, end)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                drag = 0; onDone?.invoke(); return true
            }
        }
        return super.onTouchEvent(e)
    }
}
