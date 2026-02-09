package com.example.dividendupdates

import android.os.Bundle
import androidx.navigation.NavType
import com.google.gson.Gson

class AssetParamType : NavType<Dividend>(isNullableAllowed = false) {
    override fun get(bundle: Bundle, key: String): Dividend? {
        return bundle.getParcelable(key)
    }

    override fun parseValue(value: String): Dividend {
        return Gson().fromJson(value, Dividend::class.java)
    }

    override fun put(bundle: Bundle, key: String, value: Dividend) {
        bundle.putParcelable(key, value)
    }
}