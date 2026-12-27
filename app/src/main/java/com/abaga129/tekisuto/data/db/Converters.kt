package com.abaga129.tekisuto.data.db

import androidx.room.TypeConverter
import org.json.JSONArray
import org.json.JSONException
import java.util.Date

class Converters {
    @TypeConverter
    fun fromStringList(value: List<String>): String = JSONArray(value).toString()

    @TypeConverter
    fun toStringList(value: String): List<String> = try {
        val array = JSONArray(value)
        List(array.length()) { array.getString(it) }
    } catch (e: JSONException) {
        emptyList()
    }

    @TypeConverter
    fun fromTimestamp(value: Long?): Date? = value?.let(::Date)

    @TypeConverter
    fun dateToTimestamp(date: Date?): Long? = date?.time
}
