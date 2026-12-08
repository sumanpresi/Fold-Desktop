package com.folddesk.os.weather

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Current weather for the taskbar chip. */
data class WeatherInfo(val city: String, val temperatureC: Int, val code: Int) {
    val description: String get() = WeatherCodes.describe(code)
}

/** WMO weather codes used by Open-Meteo, as short words like the Windows taskbar. */
object WeatherCodes {
    fun describe(code: Int): String = when (code) {
        0 -> "Clear"
        1 -> "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        51, 53, 55, 56, 57 -> "Drizzle"
        61, 63, 65, 66, 67, 80, 81, 82 -> "Rain"
        71, 73, 75, 77, 85, 86 -> "Snow"
        95, 96, 99 -> "Storm"
        else -> "—"
    }
}

/**
 * Fetches weather from Open-Meteo (free, no account or API key). Only the city name the user typed is sent:
 * FoldDesk does not use the phone's location.
 */
object WeatherRepository {
    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "FoldDesk")
        return try {
            c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    suspend fun fetch(city: String): Result<WeatherInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val q = URLEncoder.encode(city.trim(), "UTF-8")
            val geo = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=1&language=en&format=json"))
            val results = geo.optJSONArray("results") ?: error("City not found")
            val place = results.getJSONObject(0)
            val lat = place.getDouble("latitude")
            val lon = place.getDouble("longitude")
            val name = place.optString("name", city)
            val wx = JSONObject(get("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code"))
            val cur = wx.getJSONObject("current")
            WeatherInfo(name, Math.round(cur.getDouble("temperature_2m")).toInt(), cur.getInt("weather_code"))
        }
    }
}
