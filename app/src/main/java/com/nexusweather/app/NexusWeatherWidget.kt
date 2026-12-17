package com.nexusweather.app

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.currentState
import androidx.glance.layout.*
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.background
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.util.concurrent.TimeUnit

class NexusWeatherWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<androidx.datastore.preferences.core.Preferences>()
            val temp = prefs[stringPreferencesKey("temp")] ?: "--°"
            val condition = prefs[stringPreferencesKey("condition")] ?: "Загрузка прогноза"
            val city = prefs[stringPreferencesKey("city")] ?: "Казань"
            androidx.glance.layout.Column(
                modifier = GlanceModifier.fillMaxSize().background(androidx.glance.unit.ColorProvider(android.graphics.Color.rgb(9,25,45))).padding(14.dp),
                verticalAlignment = Alignment.Vertical.CenterVertically
            ) {
                Text("NEXUS WEATHER  /  NASA", style=TextStyle(color=ColorProvider(android.graphics.Color.rgb(121,217,255))))
                Spacer(GlanceModifier.height(5.dp))
                Text(city, style=TextStyle(color=ColorProvider(android.graphics.Color.WHITE)))
                Text(temp, style=TextStyle(color=ColorProvider(android.graphics.Color.WHITE),fontSize=32.sp))
                Text(condition, style=TextStyle(color=ColorProvider(android.graphics.Color.LTGRAY)))
                Text("Обновление автоматически", style=TextStyle(color=ColorProvider(android.graphics.Color.GRAY),fontSize=10.sp))
            }
        }
    }
}

class NexusWeatherWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NexusWeatherWidget()
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        val request = PeriodicWorkRequestBuilder<NexusWidgetWorker>(30, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("nexus-weather-widget", ExistingPeriodicWorkPolicy.UPDATE, request)
    }
}

class NexusWidgetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val json = withContext(Dispatchers.IO) {
            URL("https://api.open-meteo.com/v1/forecast?latitude=55.7961&longitude=49.1064&current=temperature_2m,weather_code&timezone=Europe%2FMoscow").readText()
        }
        val current = JSONObject(json).getJSONObject("current")
        val temp = "${current.getDouble("temperature_2m").toInt()}°"
        val code = current.getInt("weather_code")
        val condition = when(code) { 0 -> "Ясно"; 1,2 -> "Переменная облачность"; 3 -> "Пасмурно"; in 51..67 -> "Дождь"; in 71..77,85,86 -> "Снег"; in 95..99 -> "Гроза"; else -> "Погодные условия" }
        val widget = NexusWeatherWidget()
        androidx.glance.appwidget.GlanceAppWidgetManager(applicationContext).getGlanceIds(NexusWeatherWidget::class.java).forEach { id ->
            updateAppWidgetState(applicationContext,id) { prefs ->
                prefs[stringPreferencesKey("temp")] = temp
                prefs[stringPreferencesKey("condition")] = condition
                prefs[stringPreferencesKey("city")] = "Казань"
            }
            widget.update(applicationContext,id)
        }
        Result.success()
    } catch (_: Exception) { Result.retry() }
}
