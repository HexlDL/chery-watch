package com.hexl.chery.watch.data

import android.content.Context
import android.provider.Settings
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONObject
import java.util.UUID

/**
 * 手表端会话：由手机 App 通过 Wear Data Layer 同步，使用 Android Keystore 加密保存。
 * 字段与手机端 AuthSession.toJson() 保持一致，便于直接解析。
 */
data class WatchSession(
    val phone: String,
    val deviceId: String,
    val accessToken: String,
    val sdkToken: String = "",
    val loginAtMillis: Long = System.currentTimeMillis(),
    val appJson: String = "",
    val sdkJson: String = ""
) {
    fun toJson(): String = JSONObject()
        .put("phone", phone)
        .put("deviceId", deviceId)
        .put("accessToken", accessToken)
        .put("sdkToken", sdkToken)
        .put("loginMode", "SMS")
        .put("loginAtMillis", loginAtMillis)
        .put("appJson", appJson)
        .put("sdkJson", sdkJson)
        .toString()

    /** 交给 cherysdk 的 CheryClient.importSession 恢复奇瑞账号会话。 */
    fun toCherySessionJson(): String {
        val app = parse(appJson) ?: JSONObject()
        if (!app.has("accessToken") && accessToken.isNotEmpty()) app.put("accessToken", accessToken)
        return JSONObject()
            .put("version", 1)
            .put("phone", phone)
            .put("device_id", deviceId)
            .put("app", app)
            .put("sdk", parse(sdkJson) ?: JSONObject())
            .toString()
    }

    private fun parse(value: String): JSONObject? =
        if (value.isBlank()) null else runCatching { JSONObject(value) }.getOrNull()

    companion object {
        fun fromJson(value: String): WatchSession? = runCatching {
            val json = JSONObject(value)
            val phone = json.optString("phone")
            val accessToken = json.optString("accessToken")
            if (phone.isEmpty() || accessToken.isEmpty()) {
                null
            } else {
                WatchSession(
                    phone = phone,
                    deviceId = json.optString("deviceId"),
                    accessToken = accessToken,
                    sdkToken = json.optString("sdkToken"),
                    loginAtMillis = json.optLong("loginAtMillis"),
                    appJson = json.optString("appJson"),
                    sdkJson = json.optString("sdkJson")
                )
            }
        }.getOrNull()
    }
}

/** 与手机端 EncryptedSharedPreferences 同名、同格式，便于后续迁移与排查。 */
class WatchSessionStore(context: Context) {
    private val appContext = context.applicationContext
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "chery_secure_prefs",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun currentSession(): WatchSession? =
        prefs.getString(KEY_SESSION, null)?.let(WatchSession::fromJson)

    fun saveSession(session: WatchSession) {
        prefs.edit().putString(KEY_SESSION, session.toJson()).apply()
    }

    fun clearSession() {
        prefs.edit().remove(KEY_SESSION).apply()
    }

    /** 手机端 DataItem 的更新时间；用于避免旧会话覆盖手表刚刷新过的令牌。 */
    var lastSyncedAt: Long
        get() = prefs.getLong(KEY_SYNCED_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_SYNCED_AT, value).apply()

    val deviceId: String
        get() {
            val stored = prefs.getString(KEY_DEVICE_ID, null).orEmpty()
            val androidId = runCatching {
                Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
            }.getOrNull().orEmpty()
            if (stored.isNotBlank()) return stored
            val value = androidId.takeIf { it.isNotBlank() && it.none { c -> c.code < 33 || c.code == 127 } }
                ?: UUID.randomUUID().toString()
            prefs.edit().putString(KEY_DEVICE_ID, value).apply()
            return value
        }

    private companion object {
        const val KEY_SESSION = "session_json"
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_SYNCED_AT = "watch_session_synced_at"
    }
}
