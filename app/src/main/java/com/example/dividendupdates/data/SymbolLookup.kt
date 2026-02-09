package com.example.dividendupdates.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.InputStreamReader
import java.util.Locale

data class SymbolEntry(
    val symbol: String,
    val name: String,
    val exchange: String,
    val norm: String
)

object SymbolLookup {
    private var cache: List<SymbolEntry>? = null

    fun findSymbol(context: Context, companyName: String): String? {
        val norm = normalize(companyName)
        if (norm.isBlank()) return null
        val entries = load(context)

        // Exact match
        val exact = entries.firstOrNull { it.norm == norm }
        if (exact != null) return formatSymbol(exact)

        // Starts with match
        val starts = entries.firstOrNull { it.norm.startsWith(norm) || norm.startsWith(it.norm) }
        if (starts != null) return formatSymbol(starts)

        // Fuzzy contains
        val fuzzy = entries.firstOrNull { it.norm.contains(norm) || norm.contains(it.norm) }
        return fuzzy?.let { formatSymbol(it) }
    }

    private fun load(context: Context): List<SymbolEntry> {
        cache?.let { return it }
        val input = context.assets.open("symbols.json")
        val reader = InputStreamReader(input)
        val type = object : TypeToken<List<SymbolEntry>>() {}.type
        val data: List<SymbolEntry> = Gson().fromJson(reader, type) ?: emptyList()
        cache = data
        return data
    }

    private fun formatSymbol(entry: SymbolEntry): String {
        return if (entry.exchange == "NSE") {
            "${entry.symbol}.NS"
        } else {
            "${entry.symbol}.BO"
        }
    }

    private fun normalize(name: String): String {
        return name.lowercase(Locale.ENGLISH)
            .replace("&", "and")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\b(limited|ltd|ltd\\.|private|pvt|pvt\\.|india|industries|industry|co|company|corp|corporation|plc)\\b"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
