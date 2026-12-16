package com.hexl.chery.watch.data

import android.content.Context
import android.provider.Settings
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.util.UUID

/** 使用 Android Keystore 加密保存登录会话和设备 ID。 */
class SessionStore(context: Context) {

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

    val deviceId: String
        get() {
            val stored = prefs.getString(KEY_DEVICE_ID, null).orEmpty()
            if (stored.isNotBlank() && validDeviceId(stored)) return stored
            val androidId = runCatching {
                Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
            }.getOrNull().orEmpty()
            val value = if (validDeviceId(androidId)) androidId else UUID.randomUUID().toString()
            prefs.edit().putString(KEY_DEVICE_ID, value).apply()
            return value
        }

    fun currentSession(): AuthSession? = prefs.getString(KEY_SESSION, null)?.let(AuthSession::fromJson)

    fun saveSession(session: AuthSession) {
        prefs.edit().putString(KEY_SESSION, session.toJson()).apply()
    }

    fun clearSession() {
        prefs.edit().remove(KEY_SESSION).apply()
    }

    private fun validDeviceId(value: String) =
        value.isNotBlank() && value.toByteArray().size <= 256 && value.none { it.code < 33 || it.code == 127 }

    private companion object {
        const val KEY_SESSION = "session_json"
        const val KEY_DEVICE_ID = "device_id"
    }
}
