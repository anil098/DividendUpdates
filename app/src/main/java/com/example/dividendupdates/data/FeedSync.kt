package com.example.dividendupdates.data

import android.util.Xml
import android.text.Html
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class FeedSource(val name: String, val url: String)

data class FeedItem(
    val title: String,
    val link: String,
    val pubDate: String,
    val description: String
)

private val FEEDS = listOf(
    FeedSource("NSE Corporate Actions", "https://nsearchives.nseindia.com/content/RSS/Corporate_action.xml"),
    FeedSource("NSE Corporate Announcements", "https://nsearchives.nseindia.com/content/RSS/Online_announcements.xml"),
    FeedSource("BSE Corporate Announcements", "https://www.bseindia.com/data/xml/announcements.xml")
)

suspend fun syncFeeds(context: Context): Int = withContext(Dispatchers.IO) {
    var inserted = 0
    for (feed in FEEDS) {
        try {
            val xml = fetchXml(feed.url) ?: continue
            val items = parseRss(xml)
            for (item in items) {
            val type = inferType(item.title, item.description)
            if (type == "OTHER") continue
            val id = stableId(feed.name, item)
            val combinedText = "${item.title} ${item.description}"
            val exDate = extractExDate(combinedText)
            val recordDate = extractRecordDate(combinedText)
            val dividendPerShare = extractDividendPerShare(combinedText)
            val faceValue = extractFaceValue(combinedText)
            val dividendCategory = if (type == "DIVIDEND") {
                if (exDate.isNotBlank() || recordDate.isNotBlank() || dividendPerShare.isNotBlank()) {
                    "DIVIDEND_DETAILED"
                } else {
                    "DIVIDEND_NEWS"
                }
            } else {
                ""
            }
            val entity = CorporateActionEntity(
                id = id,
                title = item.title.ifBlank { "Corporate Action" },
                source = feed.name,
                link = item.link,
                publishedAtText = item.pubDate,
                type = type,
                dividendCategory = dividendCategory,
                exDate = exDate,
                recordDate = recordDate,
                dividendPerShare = dividendPerShare,
                faceValue = faceValue,
                description = item.description,
                receivedAt = System.currentTimeMillis()
            )
                val added = LocalStore.insert(context, entity)
                if (added) inserted += 1
            }
        } catch (e: Exception) {
            // Ignore feed failures to keep sync stable.
        }
    }
    inserted
}

private fun fetchXml(url: String): String? {
    return try {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
            )
            setRequestProperty("Accept", "application/rss+xml, application/xml;q=0.9, text/xml;q=0.8, */*;q=0.5")
        }
        connection.inputStream.bufferedReader().use { it.readText() }
    } catch (e: Exception) {
        null
    }
}

private fun parseRss(xml: String): List<FeedItem> {
    val items = mutableListOf<FeedItem>()
    val parser = Xml.newPullParser()
    parser.setInput(xml.reader())
    var eventType = parser.eventType
    var inItem = false
    var title = ""
    var link = ""
    var pubDate = ""
    var description = ""

    while (eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
        when (eventType) {
            org.xmlpull.v1.XmlPullParser.START_TAG -> {
                if (parser.name.equals("item", ignoreCase = true)) {
                    inItem = true
                    title = ""
                    link = ""
                    pubDate = ""
                    description = ""
                } else if (inItem) {
                    when (parser.name.lowercase()) {
                        "title" -> title = parser.nextText()
                        "link" -> link = parser.nextText()
                        "pubdate" -> pubDate = parser.nextText()
                        "description" -> description = parser.nextText()
                    }
                }
            }
            org.xmlpull.v1.XmlPullParser.END_TAG -> {
                if (parser.name.equals("item", ignoreCase = true)) {
                    if (title.isNotBlank() || description.isNotBlank()) {
                        val cleanDescription = cleanHtml(description.trim())
                        items.add(FeedItem(title.trim(), link.trim(), pubDate.trim(), cleanDescription))
                    }
                    inItem = false
                }
            }
        }
        eventType = parser.next()
    }
    return items
}

private fun inferType(title: String, description: String): String {
    val text = "${title.lowercase()} ${description.lowercase()}"
    return when {
        text.contains("dividend") -> "DIVIDEND"
        text.contains("bonus") -> "BONUS"
        text.contains("split") -> "SPLIT"
        else -> "OTHER"
    }
}

private fun extractExDate(text: String): String {
    val regex = Regex("(?i)(ex[-\\s]*date|x[-\\s]*date|xd)\\s*[:\\-]?\\s*([0-9]{1,2}[-/][0-9]{1,2}[-/][0-9]{2,4}|[0-9]{1,2}\\s+[A-Za-z]{3,9}\\s+[0-9]{2,4})")
    val match = regex.find(text)
    return match?.groupValues?.getOrNull(2)?.trim() ?: ""
}

private fun extractRecordDate(text: String): String {
    val regex = Regex("(?i)record\\s*date\\s*[:\\-]?\\s*([0-9]{1,2}[-/][0-9]{1,2}[-/][0-9]{2,4}|[0-9]{1,2}\\s+[A-Za-z]{3,9}\\s+[0-9]{2,4})")
    val match = regex.find(text)
    return match?.groupValues?.getOrNull(1)?.trim() ?: ""
}

private fun extractDividendPerShare(text: String): String {
    val regex = Regex("(?i)dividend\\s*[-:]?\\s*(rs\\.?\\s*[0-9]+(?:\\.[0-9]+)?\\s*(?:per\\s*share)?)")
    val match = regex.find(text)
    return match?.groupValues?.getOrNull(1)?.replace("\\s+".toRegex(), " ")?.trim() ?: ""
}

private fun extractFaceValue(text: String): String {
    val regex = Regex("(?i)face\\s*value\\s*[:\\-]?\\s*([0-9]+)")
    val match = regex.find(text)
    return match?.groupValues?.getOrNull(1)?.trim() ?: ""
}

private fun cleanHtml(input: String): String {
    return Html.fromHtml(input, Html.FROM_HTML_MODE_LEGACY).toString().trim()
}

private fun stableId(feedName: String, item: FeedItem): String {
    val key = listOf(feedName, item.title, item.link, item.pubDate, item.description).joinToString("|")
    val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
    return digest.joinToString("") { "%02x".format(it) }
}
