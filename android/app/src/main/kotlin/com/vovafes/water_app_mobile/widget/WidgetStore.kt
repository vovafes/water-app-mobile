package com.vovafes.water_app_mobile.widget

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What the home-screen widget knows, kept in its own preferences file.
 *
 * The app writes it (through the `water_app/home_widget` channel) every time
 * the dashboard loads, and the widget's own "+" button keeps it current
 * between app launches. It never holds the sign-in token: that stays in the
 * app's storage and is read only at the moment a tap needs it.
 *
 * All the text the widget shows comes from here, already translated into the
 * language the app is showing. Android would pick it from the *system* locale
 * otherwise, which disagrees with the app whenever the two differ.
 */
object WidgetStore {
    private const val FILE = "water_widget"
    private val LOCK = Any()

    data class State(
        /** False until the app has written once, and again after sign-out. */
        val signedIn: Boolean,
        val consumedMl: Double,
        val targetMl: Double,
        val day: String,
        val drinkId: Int,
        val volumeMl: Int,
        val baseUrl: String?,
        val lang: String,
        val title: String,
        val goalTemplate: String,
        val unit: String,
        val signInText: String,
        val errorText: String,
        val status: String?,
    )

    private fun prefs(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Today on the phone's own clock: the day the totals belong to. */
    fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun read(c: Context): State = synchronized(LOCK) {
        val p = prefs(c)
        val day = p.getString("day", "") ?: ""
        // A total saved yesterday is not today's: show an empty day until the
        // app or a tap brings real numbers.
        val consumed = if (day == today()) Double.fromBits(p.getLong("consumed", 0L)) else 0.0
        State(
            signedIn = p.getBoolean("signedIn", false),
            consumedMl = consumed,
            targetMl = Double.fromBits(p.getLong("target", 0L)),
            day = day,
            drinkId = p.getInt("drinkId", 0),
            volumeMl = p.getInt("volumeMl", 250),
            baseUrl = p.getString("baseUrl", null),
            lang = p.getString("lang", "en") ?: "en",
            title = p.getString("title", "Today") ?: "Today",
            goalTemplate = p.getString("goalTemplate", "of {n} ml") ?: "of {n} ml",
            unit = p.getString("unit", "ml") ?: "ml",
            signInText = p.getString("signInText", "Open Water App to sign in") ?: "",
            errorText = p.getString("errorText", "Couldn't add. Open the app.") ?: "",
            status = p.getString("status", null),
        )
    }

    /** Called by the channel: the app's view of today. */
    fun save(c: Context, m: Map<*, *>) = synchronized(LOCK) {
        fun num(k: String) = (m[k] as? Number)?.toDouble() ?: 0.0
        prefs(c).edit()
            .putBoolean("signedIn", true)
            .putLong("consumed", num("consumedMl").toRawBits())
            .putLong("target", num("targetMl").toRawBits())
            .putString("day", (m["day"] as? String) ?: today())
            .putInt("drinkId", num("drinkId").toInt())
            .putInt("volumeMl", num("volumeMl").toInt().coerceAtLeast(10))
            .putString("baseUrl", m["baseUrl"] as? String)
            .putString("lang", (m["lang"] as? String) ?: "en")
            .putString("title", m["title"] as? String ?: "Today")
            .putString("goalTemplate", m["goalTemplate"] as? String ?: "of {n} ml")
            .putString("unit", m["unit"] as? String ?: "ml")
            .putString("signInText", m["signInText"] as? String ?: "")
            .putString("errorText", m["errorText"] as? String ?: "")
            .remove("status")
            .apply()
    }

    /**
     * Moves today's total by [deltaMl]. Used for the optimistic add on a tap and
     * to take it back if the server refuses, as a delta rather than a snapshot
     * so two quick taps do not undo each other.
     */
    fun addConsumed(c: Context, deltaMl: Double) = synchronized(LOCK) {
        val p = prefs(c)
        val sameDay = p.getString("day", "") == today()
        val base = if (sameDay) Double.fromBits(p.getLong("consumed", 0L)) else 0.0
        p.edit()
            .putString("day", today())
            .putLong("consumed", (base + deltaMl).coerceAtLeast(0.0).toRawBits())
            .apply()
    }

    /** The server's own numbers, after a log has gone through. */
    fun applyServer(c: Context, consumedMl: Double, targetMl: Double) = synchronized(LOCK) {
        prefs(c).edit()
            .putString("day", today())
            .putLong("consumed", consumedMl.toRawBits())
            .apply {
                if (targetMl > 0) putLong("target", targetMl.toRawBits())
            }
            .apply()
    }

    fun setStatus(c: Context, status: String?) = synchronized(LOCK) {
        prefs(c).edit().apply {
            if (status == null) remove("status") else putString("status", status)
        }.apply()
    }

    /** Sign-out or account deletion: forget everything. */
    fun clear(c: Context) = synchronized(LOCK) {
        prefs(c).edit().clear().apply()
    }

    /** The bearer token the app signed in with. Read when a tap needs it, never copied. */
    fun token(c: Context): String? = c
        .getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
        .getString("flutter.auth_token", null)
}
