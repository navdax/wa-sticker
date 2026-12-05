package com.example.stickeratolyesi
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Küçük arayüz yardımcıları: renkler, kart, buton, etiket. */
object Ui {
    val BG = 0xFFF4F7F3.toInt()
    val G = 0xFF1FA463.toInt()
    val MUT = 0xFF6B7A6E.toInt()
    val INK = 0xFF18231B.toInt()
    val SOFT = 0xFFE3F2E9.toInt()

    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    fun bg(c: Context, color: Int, r: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(c, r).toFloat()
    }

    fun label(c: Context, t: String, size: Float, bold: Boolean, color: Int = INK) = TextView(c).apply {
        text = t; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    fun card(c: Context) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14))
        background = bg(c, Color.WHITE, 16)
    }

    fun btn(c: Context, t: String, primary: Boolean = true, onClick: () -> Unit) = Button(c).apply {
        text = t; isAllCaps = false; textSize = 15f; stateListAnimator = null
        setTextColor(if (primary) Color.WHITE else G)
        background = bg(c, if (primary) G else SOFT, 12)
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(-1, dp(c, 48)).apply { topMargin = dp(c, 6) }
    }

    fun gap(c: Context, h: Int) = View(c).apply { layoutParams = LinearLayout.LayoutParams(-1, dp(c, h)) }

    fun row(c: Context, a: View, b: View) = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(a, LinearLayout.LayoutParams(0, dp(c, 48), 1f).apply { topMargin = dp(c, 6); rightMargin = dp(c, 4) })
        addView(b, LinearLayout.LayoutParams(0, dp(c, 48), 1f).apply { topMargin = dp(c, 6); leftMargin = dp(c, 4) })
    }
}
