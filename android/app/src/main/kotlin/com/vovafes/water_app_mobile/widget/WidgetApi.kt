package com.vovafes.water_app_mobile.widget

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * The two requests the widget makes on its own, with the same bearer token and
 * language header the app sends. Kept to plain `HttpURLConnection` so the
 * widget adds no dependency.
 */
object WidgetApi {
    private fun open(base: String, path: String, token: String, lang: String, method: String): HttpURLConnection {
        val c = URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 5_000
        c.readTimeout = 8_000
        c.setRequestProperty("Accept", "application/json")
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("Accept-Language", lang)
        c.setRequestProperty("Authorization", "Bearer $token")
        return c
    }

    /** True when the server recorded the drink. */
    fun logDrink(base: String, token: String, lang: String, drinkId: Int, volumeMl: Int): Boolean = try {
        val c = open(base, "/drink-logs", token, lang, "POST")
        c.doOutput = true
        val body = JSONObject()
            .put("drink_id", drinkId)
            .put("volume_ml", volumeMl)
            .put("source", "android")
            .toString()
        c.outputStream.use { it.write(body.toByteArray()) }
        val ok = c.responseCode in 200..299
        c.disconnect()
        ok
    } catch (_: Exception) {
        false
    }

    /** Today's totals as the server counts them, or null if it could not be reached. */
    fun today(base: String, token: String, lang: String): JSONObject? = try {
        val c = open(base, "/dashboard/today", token, lang, "GET")
        val json = if (c.responseCode in 200..299) {
            JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        } else {
            null
        }
        c.disconnect()
        json
    } catch (_: Exception) {
        null
    }
}
