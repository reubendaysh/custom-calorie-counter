package com.reubendaysh.caloriecounter

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.text.InputType
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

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

// A box for typing in something with its energy. The name can be left blank.
fun Context.typeIn(title: String, done: (Eaten) -> Unit) {
    val what = EditText(this).apply {
        hint = "Name (optional)"
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    }
    val energy = EditText(this).apply {
        hint = "Calories"
        inputType = InputType.TYPE_CLASS_NUMBER
    }
    val inKj = CheckBox(this).apply { text = "That number is kJ" }
    val form = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), 0, dp(16), 0)
        addView(what); addView(energy); addView(inKj)
    }
    AlertDialog.Builder(this).setTitle(title).setView(form)
        .setPositiveButton("Add") { _, _ ->
            val value = energy.text.toString().toIntOrNull()
            if (value == null) {
                Toast.makeText(this, "Add a number", Toast.LENGTH_SHORT).show()
            } else {
                val name = what.text.toString().trim().ifEmpty { "Quick add" }
                done(Eaten(name, if (inKj.isChecked) (value / KJ_PER_CALORIE).roundToInt() else value))
            }
        }
        .setNegativeButton("Cancel", null).show()
}
