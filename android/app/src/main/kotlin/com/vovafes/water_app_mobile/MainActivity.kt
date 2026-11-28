package com.vovafes.water_app_mobile

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Build
import com.vovafes.water_app_mobile.widget.WaterWidgetProvider
import com.vovafes.water_app_mobile.widget.WidgetStore
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {

    /**
     * The bridge to the home-screen widget. The app pushes today's numbers
     * (`update`), forgets them on sign-out (`clear`), and can ask the launcher
     * to pin the widget (`requestPin`), which is how most people discover it.
     */
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "water_app/home_widget")
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "update" -> {
                        WidgetStore.save(applicationContext, call.arguments as? Map<*, *> ?: emptyMap<Any, Any>())
                        WaterWidgetProvider.refreshAll(applicationContext)
                        result.success(null)
                    }
                    "clear" -> {
                        WidgetStore.clear(applicationContext)
                        WaterWidgetProvider.refreshAll(applicationContext)
                        result.success(null)
                    }
                    "canPin" -> result.success(canPin())
                    "isInstalled" -> {
                        result.success(WaterWidgetProvider.isInstalled(applicationContext))
                    }
                    "requestPin" -> {
                        result.success(
                            canPin() &&
                                AppWidgetManager.getInstance(this).requestPinAppWidget(
                                    ComponentName(this, WaterWidgetProvider::class.java),
                                    null,
                                    null,
                                ),
                        )
                    }
                    else -> result.notImplemented()
                }
            }
    }

    /** Pinning from inside an app needs Android 8 and a launcher that allows it. */
    private fun canPin(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            AppWidgetManager.getInstance(this).isRequestPinAppWidgetSupported
}
