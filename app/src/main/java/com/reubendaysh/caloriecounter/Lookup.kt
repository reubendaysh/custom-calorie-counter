package com.reubendaysh.caloriecounter

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileNotFoundException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

const val KJ_PER_CALORIE = 4.184

// A product from Open Food Facts. Calories are per 100 g (or 100 mL).
class Product(val name: String, val per100: Double, val serving: Double?, val image: String?)

// What you end up with after saying how much of it you have.
class Picked(val name: String, val calories: Int, val image: String?)

private const val FIELDS = "product_name,brands,nutriments,serving_quantity,image_front_small_url"

// Scanning and searching. Only the barcode or your search words are sent.
class Lookup(private val activity: Activity, private val done: (Picked) -> Unit) {

    fun scan() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E)
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(activity, options).startScan()
            .addOnSuccessListener { code -> code.rawValue?.let { barcode(it) } }
            .addOnFailureListener { toast("Scanner isn't ready yet. Check your internet and try again.") }
    }

    private fun barcode(code: String) = load({
        try {
            val reply = get("https://world.openfoodfacts.org/api/v2/product/" +
                URLEncoder.encode(code, "UTF-8") + ".json?fields=$FIELDS")
            listOfNotNull(reply.optJSONObject("product")?.let { product(it) })
        } catch (e: FileNotFoundException) {
            emptyList()
        }
    }) { found ->
        if (found.isEmpty()) toast("Not found, or it has no calories listed. Try Search.")
        else amount(found.first())
    }

    fun search() {
        val input = EditText(activity).apply {
            hint = "e.g. baked beans"
            inputType = InputType.TYPE_CLASS_TEXT
        }
        AlertDialog.Builder(activity).setTitle("Search foods").setView(input)
            .setPositiveButton("Search") { _, _ -> query(input.text.toString().trim()) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun query(words: String) {
        if (words.isEmpty()) return
        val q = URLEncoder.encode(words, "UTF-8")
        load({
            val items = try {
                get("https://search.openfoodfacts.org/search?q=$q&page_size=30&langs=en&fields=$FIELDS")
                    .getJSONArray("hits")
            } catch (e: Exception) {
                // The older search, in case the newer one is down or has changed.
                get("https://world.openfoodfacts.org/cgi/search.pl?search_terms=$q" +
                    "&search_simple=1&action=process&json=1&page_size=30&fields=$FIELDS")
                    .getJSONArray("products")
            }
            (0 until items.length()).mapNotNull { product(items.getJSONObject(it)) }
        }) { found ->
            if (found.isEmpty()) toast("Nothing found. Try fewer or different words.")
            else AlertDialog.Builder(activity).setTitle("Pick the closest")
                .setItems(found.map { "${it.name}\n${it.per100.roundToInt()} cal per 100 g" }.toTypedArray()) { _, i ->
                    amount(found[i])
                }
                .setNegativeButton("Cancel", null).show()
        }
    }

    // Results without calories are left out.
    private fun product(json: JSONObject): Product? {
        val values = json.optJSONObject("nutriments") ?: return null
        fun number(key: String) = values.optDouble(key).takeIf { !it.isNaN() }
        val per100 = number("energy-kcal_100g")
            ?: (number("energy-kj_100g") ?: number("energy_100g"))?.let { it / KJ_PER_CALORIE }
            ?: return null
        val brands = json.opt("brands")
        val brand = (if (brands is JSONArray) brands.optString(0) else json.optString("brands"))
            .substringBefore(",").substringAfter(":").trim()
        val name = json.optString("product_name").trim()
        if (name.isEmpty()) return null
        return Product(
            if (brand.isEmpty()) name else "$name ($brand)",
            per100,
            json.optDouble("serving_quantity").takeIf { it > 0 },
            json.optString("image_front_small_url").takeIf { it.startsWith("https://") })
    }

    private fun amount(product: Product) {
        val input = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText((product.serving ?: 100.0).roundToInt().toString())
            selectAll()
        }
        AlertDialog.Builder(activity).setTitle("How many grams or mL?")
            .setMessage("${product.name}\n${product.per100.roundToInt()} cal per 100 g")
            .setView(input)
            .setPositiveButton("Use") { _, _ ->
                val grams = input.text.toString().toIntOrNull() ?: return@setPositiveButton
                done(Picked(product.name, (product.per100 * grams / 100).roundToInt(), product.image))
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun get(address: String): JSONObject {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.setRequestProperty("User-Agent",
            "CalorieCounter/1.0 (https://github.com/reubendaysh/custom-calorie-counter)")
        try {
            return JSONObject(connection.inputStream.use { it.readBytes() }.decodeToString())
        } finally {
            connection.disconnect()
        }
    }

    // The internet can't be used on the screen's own thread.
    private fun load(work: () -> List<Product>, show: (List<Product>) -> Unit) {
        toast("Looking it up...")
        Thread {
            val result = runCatching(work)
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                result.onSuccess(show).onFailure { toast("Couldn't reach Open Food Facts. Try again shortly.") }
            }
        }.start()
    }

    private fun toast(message: String) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
}
