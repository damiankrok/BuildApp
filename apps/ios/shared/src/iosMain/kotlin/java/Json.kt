package org.json
import kotlinx.serialization.json.*
class JSONException(m: String?) : Exception(m)
class JSONObject internal constructor(private val o: JsonObject) { fun optString(k: String, or: String = ""): String = (o[k] as? JsonPrimitive)?.contentOrNull ?: if (o.containsKey(k)) "null" else or; fun isNull(k: String) = o[k].let { it == null || it is JsonNull }; fun has(k: String) = o.containsKey(k) }
class JSONArray(text: String) {
    private val a = try { Json.parseToJsonElement(text).jsonArray } catch (e: IllegalArgumentException) { throw JSONException(e.message) }
    fun length() = a.size
    fun optJSONObject(i: Int): JSONObject? = (a.getOrNull(i) as? JsonObject)?.let(::JSONObject)
}
