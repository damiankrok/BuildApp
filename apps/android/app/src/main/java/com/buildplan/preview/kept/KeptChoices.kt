package com.buildplan.preview.kept

import android.content.Context
import android.content.SharedPreferences
import com.buildplan.preview.scene.SceneIndexEntry

/** The remembered choices, out of Android's store and back into it. */
internal object KeptChoices {
    fun read(context: Context): Map<String, Map<String, KeptChoice>> = KeptData.CHOICES.associateWith { name -> of(context.getSharedPreferences(name, Context.MODE_PRIVATE).all) }

    fun of(all: Map<String, *>): Map<String, KeptChoice> = all.mapNotNull { (key, v) ->
        when (v) {
            is Boolean -> KeptChoice("boolean", v.toString())
            is Int -> KeptChoice("int", v.toString())
            is Long -> KeptChoice("long", v.toString())
            is Float -> KeptChoice("float", v.toString())
            is String -> KeptChoice("string", v)
            is Set<*> -> KeptChoice("strings", values = v.filterIsInstance<String>().sorted())
            else -> null
        }?.let { key to it }
    }.toMap()

    /** On the disk when it returns: what follows is a start that reads them. */
    fun write(context: Context, all: Map<String, Map<String, KeptChoice>>) {
        for (name in KeptData.CHOICES) write(context, name, all[name].orEmpty())
    }

    fun write(context: Context, name: String, choices: Map<String, KeptChoice>) {
        val to = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
        for ((key, c) in choices) put(to, key, c)
        to.commit()
    }

    /** What was kept for a shipped house under a name it no longer has. */
    fun moveFormer(context: Context, shipped: List<SceneIndexEntry>) {
        for (e in shipped) {
            val was = e.showcase?.formerly ?: continue
            val move = FormerHouse(context.filesDir, e.key, e.modelId, was)
            move.files()
            for (name in KeptData.CHOICES) move.choices(of(context.getSharedPreferences(name, Context.MODE_PRIVATE).all))?.let { write(context, name, it) }
        }
    }

    private fun put(to: SharedPreferences.Editor, key: String, c: KeptChoice) {
        when (c.type) {
            "boolean" -> c.value.toBooleanStrictOrNull()?.let { to.putBoolean(key, it) }
            "int" -> c.value.toIntOrNull()?.let { to.putInt(key, it) }
            "long" -> c.value.toLongOrNull()?.let { to.putLong(key, it) }
            "float" -> c.value.toFloatOrNull()?.let { to.putFloat(key, it) }
            "string" -> to.putString(key, c.value)
            "strings" -> to.putStringSet(key, c.values.toSet())
        }
    }
}
