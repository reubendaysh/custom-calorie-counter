package com.reubendaysh.caloriecounter

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

private const val LOWEST_TARGET = 1200

class MainActivity : Activity() {
    private val store by lazy { Store(this) }
    private var category = CATEGORIES.first()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        category = savedInstanceState?.getString("category") ?: category
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("category", category)
    }

    override fun onResume() {
        super.onResume()
        draw()
    }

    // Rebuilds the whole screen. Simple, and plenty fast for a personal food list.
    private fun draw() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(24))
        }

        // Today's total
        val used = store.eaten().sumOf { it.calories }
        val target = store.target
        val left = target - used
        val big = if (target == 0) "$used used" else if (left >= 0) "$left left" else "${-left} over"
        page.addView(label(big, 44f))
        page.addView(label(
            if (target == 0) "Tap to set your daily calories" else "$used used of $target. Tap to change.",
            16f, GREY))
        page.getChildAt(0).setOnClickListener { askTarget() }
        page.getChildAt(1).setOnClickListener { askTarget() }
        page.addView(button("Today's food") { showToday() })

        // Categories
        val tabs = LinearLayout(this)
        CATEGORIES.forEach { name ->
            val tab = button(name) { category = name; draw() }
            tab.alpha = if (name == category) 1f else 0.4f
            tabs.addView(tab)
        }
        page.addView(HorizontalScrollView(this).apply { addView(tabs) })

        // Foods, two across
        val foods = store.foods().filter { it.category == category }.sortedBy { it.name.lowercase() }
        val grid = GridLayout(this).apply { columnCount = 2 }
        val cardWidth = (resources.displayMetrics.widthPixels - dp(32)) / 2 - dp(8)
        foods.forEach { food ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(CARD)
                setPadding(dp(8), dp(8), dp(8), dp(8))
                isFocusable = true
                setOnClickListener { pick(food) }
            }
            val image = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(0xFF333333.toInt())
                contentDescription = food.name
                setImageBitmap(BitmapFactory.decodeFile(store.photo(food.id).path))
            }
            card.addView(image, LinearLayout.LayoutParams(-1, cardWidth - dp(16)))
            card.addView(label(food.name, 16f))
            card.addView(label("${food.calories} cal", 14f, GREY))
            grid.addView(card, GridLayout.LayoutParams().apply {
                width = cardWidth
                setMargins(dp(4), dp(4), dp(4), dp(4))
            })
        }
        page.addView(grid)
        if (foods.isEmpty()) page.addView(label("Nothing in ${category.lowercase()} yet.", 16f, GREY))

        page.addView(button("Add food") {
            startActivity(Intent(this, FoodActivity::class.java).putExtra("category", category))
        })

        setContentView(ScrollView(this).apply {
            setBackgroundColor(BACKGROUND)
            fitsSystemWindows = true
            addView(page)
        })
    }

    private fun pick(food: Food) {
        val used = store.eaten().sumOf { it.calories }
        val after = store.target - used - food.calories
        val effect = if (store.target == 0) ""
            else if (after >= 0) "\nThat leaves $after for today."
            else "\nThat puts you ${-after} over today."
        AlertDialog.Builder(this).setTitle(food.name)
            .setMessage("${food.calories} cal$effect")
            .setPositiveButton("I ate this") { _, _ -> store.eat(food); draw() }
            .setNeutralButton("Edit") { _, _ ->
                startActivity(Intent(this, FoodActivity::class.java).putExtra("id", food.id))
            }
            .setNegativeButton("Back", null).show()
    }

    private fun showToday() {
        val eaten = store.eaten()
        val dialog = AlertDialog.Builder(this).setTitle("Today (tap one to remove it)")
            .setNegativeButton("Close", null)
        if (eaten.isEmpty()) dialog.setTitle("Today").setMessage("Nothing added yet.")
        else dialog.setItems(eaten.map { "${it.name}: ${it.calories} cal" }.toTypedArray()) { _, i ->
            store.removeEaten(i)
            draw()
        }
        dialog.show()
    }

    private fun askTarget() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            gravity = Gravity.CENTER
            if (store.target > 0) setText(store.target.toString())
        }
        AlertDialog.Builder(this).setTitle("Daily calories").setView(input)
            .setPositiveButton("Save") { _, _ ->
                val value = input.text.toString().toIntOrNull() ?: return@setPositiveButton
                if (value < LOWEST_TARGET) {
                    Toast.makeText(this, "Use at least $LOWEST_TARGET. Lower than that needs a doctor's advice.",
                        Toast.LENGTH_LONG).show()
                } else {
                    store.target = value
                    draw()
                }
            }
            .setNegativeButton("Cancel", null).show()
    }
}
