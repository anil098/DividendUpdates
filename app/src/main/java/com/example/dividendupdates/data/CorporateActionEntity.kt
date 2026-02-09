package com.example.dividendupdates.data

data class CorporateActionEntity(
    val id: String = "",
    val title: String = "",
    val source: String = "",
    val link: String = "",
    val publishedAtText: String = "",
    val type: String = "OTHER",
    val dividendCategory: String = "",
    val exDate: String = "",
    val recordDate: String = "",
    val dividendPerShare: String = "",
    val faceValue: String = "",
    val description: String = "",
    val receivedAt: Long = 0L
)
