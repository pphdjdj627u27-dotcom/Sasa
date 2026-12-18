package com.myai.assistant

import android.content.Context
import android.graphics.drawable.GradientDrawable

object Colors {
    val BG = 0xFFF6F7FB.toInt()
    val PANEL = 0xFFFFFFFF.toInt()
    val PRIMARY = 0xFF6C5CE7.toInt()
    val TEXT = 0xFF1B1D2A.toInt()
    val MUTED = 0xFF7A7F93.toInt()
    val BORDER = 0xFFDDE0EC.toInt()
    val ERROR = 0xFFC0392B.toInt()
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.rounded(color: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable {
    val g = GradientDrawable()
    g.setColor(color)
    g.cornerRadius = dp(radiusDp).toFloat()
    if (strokeColor != null) g.setStroke(dp(1), strokeColor)
    return g
}
