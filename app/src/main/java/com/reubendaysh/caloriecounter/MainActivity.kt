package com.reubendaysh.caloriecounter

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import kotlin.math.roundToInt

private const val LOWEST_TARGET = 1200

class MainActivity : Activity() {
    private val store by lazy { Store(this) }
    private val backup by lazy { Backup(this, store) }
    private var category = CATEGORIES.first()
    // For logging something that isn't saved as a food.
    private val lookup = Lookup(this) { log(Eaten(it.name, it.calories)) }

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
        page.addView(button("Quick log (don't save food)") { quickLog() })
        page.addView(button("Today's food") { showToday() })

        // Categories
        // Five equal tabs that always fit, so there's nothing to scroll.
        val tabs = LinearLayout(this)
        CATEGORIES.forEach { name ->
            val tab = label(name, 14f, if (name == category) BACKGROUND else Color.WHITE).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                setAutoSizeTextTypeUniformWithConfiguration(8, 14, 1, TypedValue.COMPLEX_UNIT_SP)
                setBackgroundColor(if (name == category) Color.WHITE else CARD)
                setPadding(dp(4), 0, dp(4), 0)
                isFocusable = true
                setOnClickListener { category = name; draw() }
            }
            tabs.addView(tab, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(2), dp(8), dp(2), dp(8)) })
        }
        page.addView(tabs)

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

        page.addView(button("Add food or meal") {
            startActivity(Intent(this, FoodActivity::class.java).putExtra("category", category))
        })

        val state = if (!backup.on) "Set up backup"
            else if (backup.failed) "Backup failed. Choose folder again"
            else "Backup on. Change folder"
        page.addView(button(state) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 1)
        })

        setContentView(ScrollView(this).apply {
            setBackgroundColor(BACKGROUND)
            fitsSystemWindows = true
            addView(page)
        })
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        val restored = backup.choose(uri)
        val message = if (restored == null) "Couldn't use that folder or read its backup"
            else if (restored > 0) "Restored $restored foods"
            else "Backup folder set"
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        draw()
    }

    private fun pick(food: Food) {
        val used = store.eaten().sumOf { it.calories }
        val after = store.target - used - food.calories
        val effect = if (store.target == 0) ""
            else if (after >= 0) "\nThat leaves $after for today."
            else "\nThat puts you ${-after} over today."
        AlertDialog.Builder(this).setTitle(food.name)
            .setMessage("${food.calories} cal$effect")
            .setPositiveButton("I ate this") { _, _ -> log(Eaten(food.name, food.calories)) }
            .setNeutralButton("Edit") { _, _ ->
                startActivity(Intent(this, FoodActivity::class.java).putExtra("id", food.id))
            }
            .setNegativeButton("Other amount") { _, _ -> portion(food) }.show()
    }

    private fun log(item: Eaten) {
        store.eat(item)
        draw()
        Toast.makeText(this, "Logged ${item.calories} cal", Toast.LENGTH_SHORT).show()
    }

    private fun quickLog() {
        val ways = arrayOf("Type it in", "Scan barcode", "Search foods")
        AlertDialog.Builder(this).setTitle("Quick log").setItems(ways) { _, way ->
            when (way) {
                0 -> typeIn("Quick log") { log(it) }
                1 -> lookup.scan()
                else -> lookup.search()
            }
        }.show()
    }

    // How much of the saved food: 0.5 is half, 2 is double. The saved food stays as it is.
    private fun portion(food: Food) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            gravity = Gravity.CENTER
            setText("0.5")
            selectAll()
        }
        AlertDialog.Builder(this).setTitle("How many portions?")
            .setMessage("1 portion of ${food.name} is ${food.calories} cal. 0.5 is half, 2 is double.")
            .setView(input)
            .setPositiveButton("I ate this") { _, _ ->
                val amount = input.text.toString().toDoubleOrNull() ?: return@setPositiveButton
                if (amount > 0) log(Eaten("${food.name} × ${input.text}", (food.calories * amount).roundToInt()))
            }
            .setNegativeButton("Cancel", null).show()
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
                    backup.write()
                    draw()
                }
            }
            .setNegativeButton("Cancel", null).show()
    }
}
