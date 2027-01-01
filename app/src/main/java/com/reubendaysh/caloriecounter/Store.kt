package com.reubendaysh.caloriecounter

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

val CATEGORIES = listOf("Breakfast", "Lunch", "Dinner", "Snacks", "Drinks")

// A meal is a food with ingredients; its calories are their total.
data class Food(
    val id: String, val name: String, val calories: Int, val category: String,
    val ingredients: List<Eaten> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name)
        .put("calories", calories).put("category", category).put("ingredients", toJson(ingredients))
}

fun toJson(items: List<Eaten>) = JSONArray(items.map {
    JSONObject().put("name", it.name).put("calories", it.calories)
})

fun eatenFrom(array: JSONArray?) = List(array?.length() ?: 0) {
    val item = array!!.getJSONObject(it)
    Eaten(item.getString("name"), item.getInt("calories"))
}

fun foodFrom(json: JSONObject, id: String = json.getString("id")) = Food(
    id, json.getString("name"), json.getInt("calories"), json.getString("category"),
    eatenFrom(json.optJSONArray("ingredients")))

// A copy of the name and calories, so editing a food later doesn't change what you already ate.
data class Eaten(val name: String, val calories: Int)

// Everything is kept in the app's private storage on the phone.
class Store(private val context: Context) {
    private val prefs = context.getSharedPreferences("food", Context.MODE_PRIVATE)

    fun photo(id: String) = File(context.filesDir, "$id.jpg")

    var target: Int
        get() = prefs.getInt("target", 0) // 0 means not set yet
        set(value) = prefs.edit().putInt("target", value).apply()

    fun foods(): List<Food> = read("foods").map { foodFrom(it) }

    fun save(food: Food) {
        val list = foods().toMutableList()
        val at = list.indexOfFirst { it.id == food.id }
        if (at < 0) list.add(food) else list[at] = food
        writeFoods(list)
    }

    fun delete(id: String) {
        writeFoods(foods().filter { it.id != id })
        photo(id).delete()
    }

    // Stored under today's date, so the total starts again at midnight.
    private fun today() = "eaten-" + LocalDate.now()

    fun eaten(): List<Eaten> = read(today()).map { Eaten(it.getString("name"), it.getInt("calories")) }

    fun eat(food: Food) = writeEaten(eaten() + Eaten(food.name, food.calories))

    fun removeEaten(index: Int) = writeEaten(eaten().filterIndexed { i, _ -> i != index })

    private fun read(key: String): List<JSONObject> {
        val array = JSONArray(prefs.getString(key, "[]"))
        return List(array.length()) { array.getJSONObject(it) }
    }

    private fun writeFoods(list: List<Food>) = write("foods", list.map { it.toJson() })

    private fun writeEaten(list: List<Eaten>) = write(today(), list.map {
        JSONObject().put("name", it.name).put("calories", it.calories)
    })

    private fun write(key: String, items: List<JSONObject>) =
        prefs.edit().putString(key, JSONArray(items).toString()).apply()
}
