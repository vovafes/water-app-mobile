package com.vovafes.water_app_mobile.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.vovafes.water_app_mobile.R
import java.text.NumberFormat
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Today's total on the home screen, with a one-tap "+250 ml".
 *
 * The tap does not open the app: it logs the drink straight from here, with the
 * same token the app holds. The total moves at once and is corrected from the
 * server's own numbers afterwards; if the server refuses, the total goes back
 * and a short message replaces it for a few seconds.
 *
 * Android refreshes a widget at most every 30 minutes by itself. That is enough
 * because the app pushes new numbers whenever it loads, and a total saved
 * yesterday is shown as an empty day (see [WidgetStore.read]).
 */
class WaterWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = build(context)
        for (id in ids) manager.updateAppWidget(id, views)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_ADD) {
            add(context)
        } else {
            super.onReceive(context, intent)
        }
    }

    private fun add(context: Context) {
        val state = WidgetStore.read(context)
        val token = WidgetStore.token(context)
        val base = state.baseUrl

        if (!state.signedIn || token == null || base == null || state.drinkId <= 0) {
            flash(context, state.errorText.ifEmpty { state.signInText })
            return
        }

        // Moves at once; the server confirms it below.
        val volume = state.volumeMl
        WidgetStore.addConsumed(context, volume.toDouble())
        refreshAll(context)

        val pending = goAsync()
        worker.execute {
            try {
                if (WidgetApi.logDrink(base, token, state.lang, state.drinkId, volume)) {
                    val today = WidgetApi.today(base, token, state.lang)
                    if (today != null) {
                        WidgetStore.applyServer(
                            context,
                            today.optDouble("consumed_ml", Double.NaN).takeUnless { it.isNaN() }
                                ?: WidgetStore.read(context).consumedMl,
                            today.optDouble("target_ml", 0.0),
                        )
                    }
                    refreshAll(context)
                } else {
                    WidgetStore.addConsumed(context, -volume.toDouble())
                    flashBlocking(context, state.errorText)
                }
            } finally {
                pending.finish()
            }
        }
    }

    /** Shows [text] where the total is for a moment, then the total again. */
    private fun flash(context: Context, text: String) {
        if (text.isEmpty()) return
        val pending = goAsync()
        worker.execute {
            try {
                flashBlocking(context, text)
            } finally {
                pending.finish()
            }
        }
    }

    private fun flashBlocking(context: Context, text: String) {
        WidgetStore.setStatus(context, text)
        refreshAll(context)
        Thread.sleep(4_000)
        WidgetStore.setStatus(context, null)
        refreshAll(context)
    }

    companion object {
        const val ACTION_ADD = "com.vovafes.water_app_mobile.widget.ADD"

        /** One tap at a time, in order, so quick taps cannot interleave their requests. */
        private val worker = Executors.newSingleThreadExecutor()

        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, WaterWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val views = build(context)
            for (id in ids) manager.updateAppWidget(id, views)
        }

        fun isInstalled(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            return manager.getAppWidgetIds(ComponentName(context, WaterWidgetProvider::class.java)).isNotEmpty()
        }

        fun build(context: Context): RemoteViews {
            val state = WidgetStore.read(context)
            val views = RemoteViews(context.packageName, R.layout.widget_water)

            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launch ->
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getActivity(
                        context,
                        0,
                        launch,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
            }

            // Not signed in (or signed out since): say so and offer nothing else.
            if (!state.signedIn) {
                views.setTextViewText(R.id.widget_title, "Water App")
                views.setTextViewText(R.id.widget_value, state.signInText.ifEmpty { "Open Water App" })
                views.setViewVisibility(R.id.widget_ring, View.GONE)
                views.setViewVisibility(R.id.widget_goal, View.GONE)
                views.setViewVisibility(R.id.widget_add, View.GONE)
                return views
            }

            views.setViewVisibility(R.id.widget_ring, View.VISIBLE)
            views.setViewVisibility(R.id.widget_goal, View.VISIBLE)

            val locale = Locale.forLanguageTag(state.lang)
            val ints = NumberFormat.getIntegerInstance(locale)
            val percent = if (state.targetMl > 0) {
                (state.consumedMl / state.targetMl * 100).toInt().coerceIn(0, 100)
            } else {
                0
            }

            views.setImageViewBitmap(R.id.widget_ring_img, RingBitmap.draw(context, percent))
            views.setTextViewText(R.id.widget_percent, "$percent%")
            views.setTextViewText(R.id.widget_title, state.title)

            if (state.status != null) {
                views.setTextViewText(R.id.widget_value, state.status)
                views.setViewVisibility(R.id.widget_goal, View.GONE)
            } else {
                views.setTextViewText(R.id.widget_value, "${ints.format(state.consumedMl.toLong())} ${state.unit}")
                views.setTextViewText(
                    R.id.widget_goal,
                    state.goalTemplate.replace("{n}", ints.format(state.targetMl.toLong())),
                )
            }

            // Without a water drink to log (not loaded yet) there is nothing to tap.
            if (state.drinkId > 0) {
                val label = "+${ints.format(state.volumeMl.toLong())} ${state.unit}"
                views.setViewVisibility(R.id.widget_add, View.VISIBLE)
                views.setTextViewText(R.id.widget_add, label)
                views.setContentDescription(R.id.widget_add, label)
                val add = PendingIntent.getBroadcast(
                    context,
                    1,
                    Intent(context, WaterWidgetProvider::class.java).setAction(ACTION_ADD),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                views.setOnClickPendingIntent(R.id.widget_add, add)
            } else {
                views.setViewVisibility(R.id.widget_add, View.GONE)
            }
            return views
        }
    }
}
