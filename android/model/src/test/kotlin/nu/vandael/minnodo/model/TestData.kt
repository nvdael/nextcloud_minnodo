package nu.vandael.minnodo.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/* The cases the TypeScript tests run too, from the repository's testdata/. */

/** A file of testdata/. */
fun testdata(name: String): JsonObject = MinnodoJson.parseToJsonElement(File(System.getProperty("minnodo.testdata"), name).readText()).jsonObject

/** An array of strings. */
fun JsonElement.strings(): List<String> = jsonArray.map { it.jsonPrimitive.content }

/** The cases under a key, as objects. */
fun JsonObject.cases(key: String): List<JsonObject> = getValue(key).jsonArray.map { it.jsonObject }

/** A string, or null for JSON null. */
fun JsonObject.stringOrNull(key: String): String? = get(key)?.jsonPrimitive?.takeUnless { it is JsonNull }?.content

/** A name as the test data writes it: LATER_THIS_WEEK as laterThisWeek. */
fun camelCase(name: String): String = name.lowercase().split('_').mapIndexed { i, word -> if (i == 0) word else word.replaceFirstChar(Char::uppercase) }.joinToString("")
