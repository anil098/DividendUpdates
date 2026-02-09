package com.example.dividendupdates

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class Dividend(
    val company: String,
    val exDividendDate: String,
    val paymentDate: String,
    val amount: Double
) : Parcelable