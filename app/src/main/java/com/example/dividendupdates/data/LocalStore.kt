package com.example.dividendupdates.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object LocalStore {
    private const val FILE_NAME = "corporate_actions.json"
    private val gson = Gson()

    fun loadAll(context: Context): List<CorporateActionEntity> {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return emptyList()
        return try {
            val type = object : TypeToken<List<CorporateActionEntity>>() {}.type
            gson.fromJson(file.readText(), type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun getById(context: Context, id: String): CorporateActionEntity? {
        return loadAll(context).firstOrNull { it.id == id }
    }

    fun insert(context: Context, entity: CorporateActionEntity): Boolean {
        val list = loadAll(context).toMutableList()
        if (list.any { it.id == entity.id }) return false
        list.add(entity)
        saveAll(context, list)
        return true
    }

    fun pruneExpiredDividends(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        val dayStart = startOfDay(nowMillis)
        val list = loadAll(context)
        val filtered = list.filterNot { item ->
            if (item.type != "DIVIDEND") return@filterNot false
            val exMillis = parseExDateMillis(item.exDate)
            exMillis != null && exMillis < dayStart
        }
        if (filtered.size != list.size) {
            saveAll(context, filtered)
        }
    }

    fun parseExDateMillis(exDate: String): Long? {
        if (exDate.isBlank()) return null
        val candidates = listOf(
            "dd-MMM-yyyy",
            "dd-MMM-yy",
            "dd MMM yyyy",
            "dd MMM yy",
            "dd/MM/yyyy",
            "dd-MM-yyyy",
            "d-MMM-yyyy",
            "d-MMM-yy",
            "d MMM yyyy",
            "d MMM yy",
            "d/MM/yyyy",
            "d-MM-yyyy"
        )
        val trimmed = exDate.trim()
        for (pattern in candidates) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.ENGLISH).apply { isLenient = false }
                return sdf.parse(trimmed)?.time
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun startOfDay(millis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun saveAll(context: Context, items: List<CorporateActionEntity>) {
        val file = File(context.filesDir, FILE_NAME)
        file.writeText(gson.toJson(items))
    }
}
