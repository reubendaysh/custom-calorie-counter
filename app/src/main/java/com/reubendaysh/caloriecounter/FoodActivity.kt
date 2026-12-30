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
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Toast
import java.io.File
import java.util.UUID

private const val CAMERA = 1
private const val GALLERY = 2

// Add a new food, or edit one if we're given its id.
class FoodActivity : Activity() {
    private val store by lazy { Store(this) }
    private val draft by lazy { File(cacheDir, "draft.jpg") } // the new photo, until you press Save
    private lateinit var image: ImageView
    private var cameraUri: Uri? = null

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
        showPhoto(if (draft.exists()) draft else store.photo(id))
        page.addView(image, LinearLayout.LayoutParams(-1, dp(220)))
        page.addView(button("Take photo") { takePhoto() })
        page.addView(button("Choose photo") {
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), GALLERY)
        })

        // The ids let Android keep what you've typed if it restarts this screen.
        val name = EditText(this).apply {
            this.id = 1
            hint = "Name"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setText(old?.name ?: "")
        }
        val calories = EditText(this).apply {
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
        page.addView(category)

        page.addView(button("Save") {
            val title = name.text.toString().trim()
            val count = calories.text.toString().toIntOrNull()
            if (title.isEmpty() || count == null) {
                Toast.makeText(this, "Add a name and calories", Toast.LENGTH_SHORT).show()
            } else {
                if (draft.exists()) draft.copyTo(store.photo(id), overwrite = true)
                store.save(Food(id, title, count, category.selectedItem as String))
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
    }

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
