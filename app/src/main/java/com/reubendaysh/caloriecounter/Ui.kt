package com.reubendaysh.caloriecounter

import android.content.Context
import android.graphics.Color
import android.widget.Button
import android.widget.TextView

const val BACKGROUND = 0xFF111111.toInt()
const val CARD = 0xFF222222.toInt()
const val GREY = 0xFF8C8C8C.toInt()

fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

fun Context.label(value: String, size: Float, colour: Int = Color.WHITE) = TextView(this).apply {
    text = value
    textSize = size
    setTextColor(colour)
}

fun Context.button(value: String, action: () -> Unit) = Button(this).apply {
    text = value
    setOnClickListener { action() }
}
