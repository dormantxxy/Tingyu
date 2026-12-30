package com.lin.xmly.transcript

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

class ReadingOptions(context: Context) {
    private val prefs = context.getSharedPreferences("xmly_settings", Context.MODE_PRIVATE)
    private fun <T> preference(initial: T, persist: (T) -> Unit) =
        object : ReadWriteProperty<Any?, T> {
            val state = mutableStateOf(initial)
            override fun getValue(thisRef: Any?, property: KProperty<*>) = state.value
            override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
                state.value = value
                persist(value)
            }
        }
    private fun flag(key: String, default: Boolean) = preference(prefs.getBoolean(key, default)) {
        prefs.edit().putBoolean(key, it).apply()
    }
    private fun integer(key: String, default: Int, range: IntRange) =
        preference(prefs.getInt(key, default).coerceIn(range)) { prefs.edit().putInt(key, it).apply() }

    var automatic by flag("transcript_auto", true)
    var savePower by flag("transcript_save_power", false)
    var prepareNext by flag("transcript_next", false)
    var wifiOnly by flag("transcript_wifi_only", false)
    var keepText by flag("transcript_keep", true)
    var font by integer("transcript_font", 0, 0..2)
    var spacing by integer("transcript_spacing", 19, 13..25)
    var tracking by integer("transcript_tracking", 1, 0..4)
    var offsetMs by integer("transcript_offset", 0, -5000..5000)
}
