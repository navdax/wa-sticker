package com.example.stickeratolyesi
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import org.json.JSONArray

/** Altyazı satırı: [start, end) aralığı videonun mutlak zamanıdır (ms). */
class Cue(val start: Long, var end: Long, var text: String)

object Captions {
    fun toJson(l: List<Cue>): String {
        val a = JSONArray()
        l.forEach { a.put(JSONArray().put(it.start).put(it.end).put(it.text)) }
        return a.toString()
    }

    fun fromJson(s: String?): List<Cue> {
        if (s.isNullOrBlank()) return emptyList()
        return try {
            val a = JSONArray(s)
            (0 until a.length()).map { val r = a.getJSONArray(it); Cue(r.getLong(0), r.getLong(1), r.getString(2)) }
        } catch (e: Exception) { emptyList() }
    }

    fun at(l: List<Cue>, ms: Long): Cue? = l.firstOrNull { ms >= it.start && ms < it.end }

    /** 512x512 karenin altına, siyah çerçeveli beyaz altyazı çizer. Bitmap değiştirilebilir olmalı. */
    fun draw(b: Bitmap, text: String) {
        if (text.isBlank()) return
        val fill = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 38f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val stroke = TextPaint(fill).apply {
            style = Paint.Style.STROKE; strokeWidth = 8f; strokeJoin = Paint.Join.ROUND; color = Color.BLACK
        }
        fun layout(p: TextPaint) = StaticLayout.Builder.obtain(text, 0, text.length, p, 480)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(3).setEllipsize(TextUtils.TruncateAt.END).build()
        val ls = layout(stroke); val lf = layout(fill)
        val cv = Canvas(b)
        cv.save(); cv.translate(16f, 512f - 14f - lf.height); ls.draw(cv); lf.draw(cv); cv.restore()
    }
}
