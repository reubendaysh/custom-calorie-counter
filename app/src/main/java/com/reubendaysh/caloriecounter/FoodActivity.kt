package com.reubendaysh.caloriecounter

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Toast
import org.json.JSONArray
import java.io.File
import java.net.URL
import java.util.UUID
import kotlin.math.roundToInt

private const val CAMERA = 1
private const val GALLERY = 2

// Add a new food, or edit one if we're given its id.
class FoodActivity : Activity() {
    private val store by lazy { Store(this) }
    private val draft by lazy { File(cacheDir, "draft.jpg") } // the new photo, until you press Save
    private lateinit var image: ImageView
    private var cameraUri: Uri? = null
    private val ingredients = mutableListOf<Eaten>()
    private lateinit var name: EditText
    private lateinit var calories: EditText
    private lateinit var list: LinearLayout
    private lateinit var kj: Button

    // Remembers whether a scan or search was for an ingredient or the whole food.
    private val forFood = Lookup(this) { picked ->
        name.setText(picked.name)
        calories.setText(picked.calories.toString())
        picked.image?.let { download(it) }
    }
    private val forIngredient = Lookup(this) { add(Eaten(it.name, it.calories)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraUri = savedInstanceState?.getString("camera")?.let(Uri::parse)
        if (savedInstanceState == null) draft.delete()

        val old = store.foods().find { it.id == intent.getStringExtra("id") }
        val id = old?.id ?: UUID.randomUUID().toString()

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(CARD)
            contentDescription = "Food photo"
        }
        ingredients.addAll(savedInstanceState?.getString("ingredients")
            ?.let { eatenFrom(JSONArray(it)) } ?: old?.ingredients ?: emptyList())
        page.addView(button("Scan barcode") { forFood.scan() })
        page.addView(button("Search foods") { forFood.search() })
        showPhoto(if (draft.exists()) draft else store.photo(id))
        page.addView(image, LinearLayout.LayoutParams(-1, dp(220)))
        page.addView(button("Take photo") { takePhoto() })
        page.addView(button("Choose photo") {
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), GALLERY)
        })

        // The ids let Android keep what you've typed if it restarts this screen.
        name = EditText(this).apply {
            this.id = 1
            hint = "Name"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setText(old?.name ?: "")
        }
        calories = EditText(this).apply {
            this.id = 2
            hint = "Calories"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(old?.calories?.toString() ?: "")
        }
        val category = Spinner(this).apply {
            this.id = 3
            adapter = ArrayAdapter(this@FoodActivity, android.R.layout.simple_spinner_dropdown_item, CATEGORIES)
            setSelection(CATEGORIES.indexOf(old?.category ?: intent.getStringExtra("category")).coerceAtLeast(0))
        }
        page.addView(name)
        page.addView(calories)
        kj = button("That number is kJ, convert it") {
            calories.text.toString().toIntOrNull()?.let {
                calories.setText((it / KJ_PER_CALORIE).roundToInt().toString())
            }
        }
        page.addView(kj)
        page.addView(category)

        page.addView(label("Ingredients (for a meal)", 18f).apply { setPadding(0, dp(24), 0, dp(8)) })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(list)
        page.addView(button("Add ingredient") { addIngredient() })
        showIngredients()

        page.addView(button("Save") {
            val title = name.text.toString().trim()
            val count = calories.text.toString().toIntOrNull()
            if (title.isEmpty() || count == null) {
                Toast.makeText(this, "Add a name and calories", Toast.LENGTH_SHORT).show()
            } else {
                if (draft.exists()) draft.copyTo(store.photo(id), overwrite = true)
                store.save(Food(id, title, count, category.selectedItem as String, ingredients.toList()))
                Backup(this, store).write()
                finish()
            }
        })
        if (old != null) page.addView(button("Delete") {
            AlertDialog.Builder(this).setTitle("Delete ${old.name}?")
                .setPositiveButton("Delete") { _, _ -> store.delete(old.id); Backup(this, store).write(); finish() }
                .setNegativeButton("Cancel", null).show()
        })

        setContentView(ScrollView(this).apply {
            setBackgroundColor(BACKGROUND)
            fitsSystemWindows = true
            addView(page)
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("camera", cameraUri?.toString())
        outState.putString("ingredients", toJson(ingredients).toString())
    }

    private fun add(item: Eaten) {
        ingredients.add(item)
        showIngredients()
    }

    // With ingredients, the calories are added up for you.
    private fun showIngredients() {
        list.removeAllViews()
        ingredients.forEachIndexed { i, item ->
            list.addView(label("${item.name}: ${item.calories} cal   ✕", 16f).apply {
                setPadding(0, dp(12), 0, dp(12))
                isFocusable = true
                setOnClickListener {
                    AlertDialog.Builder(this@FoodActivity).setTitle("Remove ${item.name}?")
                        .setPositiveButton("Remove") { _, _ ->
                            ingredients.removeAt(i)
                            if (ingredients.isEmpty()) calories.setText("")
                            showIngredients()
                        }
                        .setNegativeButton("Cancel", null).show()
                }
            })
        }
        val meal = ingredients.isNotEmpty()
        calories.isEnabled = !meal
        kj.isEnabled = !meal
        if (meal) calories.setText(ingredients.sumOf { it.calories }.toString())
    }

    private fun addIngredient() {
        val ways = arrayOf("Type it in", "Scan barcode", "Search foods", "One of my foods")
        AlertDialog.Builder(this).setTitle("Add ingredient").setItems(ways) { _, way ->
            when (way) {
                0 -> typeIngredient()
                1 -> forIngredient.scan()
                2 -> forIngredient.search()
                else -> savedIngredient()
            }
        }.show()
    }

    private fun typeIngredient() {
        val what = EditText(this).apply {
            hint = "Name"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val energy = EditText(this).apply {
            hint = "Energy"
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val inKj = CheckBox(this).apply { text = "That number is kJ" }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
            addView(what); addView(energy); addView(inKj)
        }
        AlertDialog.Builder(this).setTitle("Ingredient").setView(form)
            .setPositiveButton("Add") { _, _ ->
                val title = what.text.toString().trim()
                val value = energy.text.toString().toIntOrNull()
                if (title.isEmpty() || value == null) {
                    Toast.makeText(this, "Add a name and a number", Toast.LENGTH_SHORT).show()
                } else {
                    add(Eaten(title, if (inKj.isChecked) (value / KJ_PER_CALORIE).roundToInt() else value))
                }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun savedIngredient() {
        val foods = store.foods().filter { it.id != intent.getStringExtra("id") }.sortedBy { it.name.lowercase() }
        if (foods.isEmpty()) {
            Toast.makeText(this, "No saved foods yet", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this).setTitle("My foods")
            .setItems(foods.map { "${it.name}: ${it.calories} cal" }.toTypedArray()) { _, i ->
                add(Eaten(foods[i].name, foods[i].calories))
            }.show()
    }

    // The product photo, if there is one. No photo is fine.
    private fun download(address: String) = Thread {
        val bytes = runCatching { URL(address).openStream().use { it.readBytes() } }.getOrNull()
        runOnUiThread {
            if (bytes != null && !isDestroyed) {
                draft.writeBytes(bytes)
                showPhoto(draft)
            }
        }
    }.start()

    // The camera app needs somewhere to put the picture. We use a temporary gallery
    // entry and delete it straight after copying it into the app.
    private fun takePhoto() {
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        }) ?: return
        cameraUri = uri
        try {
            startActivityForResult(Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, uri)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION), CAMERA)
        } catch (e: ActivityNotFoundException) {
            contentResolver.delete(uri, null, null)
            Toast.makeText(this, "No camera app found", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = if (requestCode == CAMERA) cameraUri else data?.data
        if (uri != null && resultCode == RESULT_OK) keep(uri)
        if (requestCode == CAMERA) cameraUri?.let { contentResolver.delete(it, null, null) }
    }

    // Shrinks the photo (and turns it the right way up) so the list stays quick.
    private fun keep(uri: Uri) {
        try {
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { decoder, info, _ ->
                val scale = minOf(1f, 600f / maxOf(info.size.width, info.size.height))
                decoder.setTargetSize(
                    maxOf(1, (info.size.width * scale).toInt()), maxOf(1, (info.size.height * scale).toInt()))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            draft.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            showPhoto(draft)
        } catch (e: Exception) {
            Toast.makeText(this, "Couldn't open that photo", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showPhoto(file: File) {
        if (file.exists()) image.setImageBitmap(BitmapFactory.decodeFile(file.path))
    }
}
