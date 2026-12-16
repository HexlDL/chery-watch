package com.hexl.chery.watch.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/** 当天天气：最高 / 最低气温、当前气温与 WMO 天气码。 */
data class WeatherInfo(
    val minTempC: Double? = null,
    val maxTempC: Double? = null,
    val currentTempC: Double? = null,
    val code: Int? = null,
    val updatedAt: Long = 0L
) {
    val text: String get() = weatherText(code)

    val rangeText: String
        get() {
            val min = minTempC?.let { Math.round(it).toString() }
            val max = maxTempC?.let { Math.round(it).toString() }
            return when {
                min != null && max != null && min != max -> "${min}~${max}℃"
                max != null -> "${max}℃"
                min != null -> "${min}℃"
                else -> ""
            }
        }

    fun summary(): String = listOf("今日$text", rangeText)
        .filter { it.isNotBlank() }
        .joinToString(" ")
}

/** WMO 天气码 -> 中文简述。 */
fun weatherText(code: Int?): String = when (code) {
    0 -> "晴"
    1 -> "晴间多云"
    2 -> "多云"
    3 -> "阴"
    45, 48 -> "雾"
    51, 53, 55, 56, 57 -> "毛毛雨"
    61, 63, 65, 66, 67 -> "雨"
    71, 73, 75, 77 -> "雪"
    80, 81, 82 -> "阵雨"
    85, 86 -> "阵雪"
    95, 96, 99 -> "雷阵雨"
    else -> ""
}

/**
 * 当天天气查询：按车辆定位（车况里的 lat/lon）调用 Open-Meteo 免密钥接口，
 * 结果缓存 30 分钟；网络失败时退回上次缓存，不阻塞首页刷新。
 */
class WeatherRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .protocols(listOf(Protocol.HTTP_1_1))
        .build()

    suspend fun load(lat: Double, lon: Double): WeatherInfo? = withContext(Dispatchers.IO) {
        val key = String.format(Locale.ROOT, "%.2f,%.2f", lat, lon)
        val cached = readCache(key)
        val fresh = cached != null && System.currentTimeMillis() - cached.updatedAt < CACHE_MS
        if (fresh) return@withContext cached
        val fetched = runCatching { fetch(lat, lon) }
            .onFailure { Log.d(TAG, "weather fetch failed: ${it.javaClass.simpleName}: ${it.message}") }
            .getOrNull()
        if (fetched != null) {
            writeCache(key, fetched)
            fetched
        } else {
            cached
        }
    }

    private fun fetch(lat: Double, lon: Double): WeatherInfo? {
        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=" + String.format(Locale.ROOT, "%.4f", lat) +
            "&longitude=" + String.format(Locale.ROOT, "%.4f", lon) +
            "&current=temperature_2m,weather_code" +
            "&daily=temperature_2m_max,temperature_2m_min,weather_code" +
            "&timezone=auto&forecast_days=1"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Connection", "close")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string()?.takeIf { it.isNotBlank() } ?: return null
            val json = JSONObject(body)
            val daily = json.optJSONObject("daily") ?: return null
            val current = json.optJSONObject("current")
            val max = daily.optJSONArray("temperature_2m_max")?.optDoubleOrNull(0)
            val min = daily.optJSONArray("temperature_2m_min")?.optDoubleOrNull(0)
            val code = daily.optJSONArray("weather_code")?.optIntOrNull(0)
                ?: current?.optIntOrNull("weather_code")
            val currentTemp = current?.optDoubleOrNull("temperature_2m")
            if (min == null && max == null && currentTemp == null) return null
            return WeatherInfo(
                minTempC = min,
                maxTempC = max,
                currentTempC = currentTemp,
                code = code,
                updatedAt = System.currentTimeMillis()
            )
        }
    }

    private fun readCache(key: String): WeatherInfo? {
        val raw = prefs.getString(key, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            WeatherInfo(
                minTempC = obj.optDoubleOrNull("min"),
                maxTempC = obj.optDoubleOrNull("max"),
                currentTempC = obj.optDoubleOrNull("current"),
                code = obj.optIntOrNull("code"),
                updatedAt = obj.optLong("updatedAt")
            )
        }.getOrNull()
    }

    private fun writeCache(key: String, info: WeatherInfo) {
        val obj = JSONObject()
            .put("updatedAt", info.updatedAt)
        info.minTempC?.let { obj.put("min", it) }
        info.maxTempC?.let { obj.put("max", it) }
        info.currentTempC?.let { obj.put("current", it) }
        info.code?.let { obj.put("code", it) }
        prefs.edit().putString(key, obj.toString()).apply()
    }

    private companion object {
        const val TAG = "WeatherRepo"
        const val PREFS_NAME = "weather_cache"
        const val CACHE_MS = 30 * 60 * 1000L
    }
}

private fun org.json.JSONArray.optDoubleOrNull(index: Int): Double? {
    if (index < 0 || index >= length()) return null
    val value = optDouble(index, Double.NaN)
    return value.takeIf { it.isFinite() }
}

private fun org.json.JSONArray.optIntOrNull(index: Int): Int? {
    if (index < 0 || index >= length() || isNull(index)) return null
    val value = optInt(index, Int.MIN_VALUE)
    return value.takeIf { it != Int.MIN_VALUE }
}

private fun JSONObject.optDoubleOrNull(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    val value = optDouble(key, Double.NaN)
    return value.takeIf { it.isFinite() }
}

private fun JSONObject.optIntOrNull(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    val value = optInt(key, Int.MIN_VALUE)
    return value.takeIf { it != Int.MIN_VALUE }
}
