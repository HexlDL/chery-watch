package com.hexl.chery.watch.data

import org.json.JSONObject

/**
 * 登录成功后的会话。敏感字段只保存在加密存储中，禁止打印日志。
 *
 * 除了 accessToken，还保存 SDK 的完整 app / sdk 会话快照：
 * - appJson 里有 refreshToken 与 expireAt，accessToken 到期时 SDK 能自动续期，不用重新收验证码；
 * - sdkJson 里有 sdk_token 与各平台 userId，冷启动能直接复用，少一次换取。
 * 这两段 JSON 由 cherysdk 的 Session.toJson() 生成，只包含它认可的白名单字段。
 */
data class AuthSession(
    val phone: String,
    val deviceId: String,
    val accessToken: String,
    val sdkToken: String,
    val loginMode: LoginMode,
    val loginAtMillis: Long = System.currentTimeMillis(),
    /** SDK app 会话：accessToken / refreshToken / expireAt / refreshExpireAt。 */
    val appJson: String = "",
    /** SDK sdk 会话：sdk_token / sdk_token_expire / userId / stspUserId …。 */
    val sdkJson: String = ""
) {
    /** 本地加密存储使用的完整会话（不要输出日志）。 */
    fun toJson(): String = JSONObject()
        .put("phone", phone)
        .put("deviceId", deviceId)
        .put("accessToken", accessToken)
        .put("sdkToken", sdkToken)
        .put("loginMode", loginMode.name)
        .put("loginAtMillis", loginAtMillis)
        .put("appJson", appJson)
        .put("sdkJson", sdkJson)
        .toString()

    /** 交给 cherysdk 的 CheryClient.importSession 恢复奇瑞账号会话。 */
    fun toCherySessionJson(): String {
        val app = parse(appJson) ?: JSONObject()
        // 兼容早期只存了 accessToken 的会话。
        if (!app.has("accessToken") && accessToken.isNotEmpty()) app.put("accessToken", accessToken)
        return JSONObject()
            .put("version", 1)
            .put("phone", phone)
            .put("device_id", deviceId)
            .put("app", app)
            .put("sdk", parse(sdkJson) ?: JSONObject())
            .toString()
    }

    /** 兼容此前 JetourSTSPClient 的会话格式（sdkToken 为空时不可用于车控）。 */
    fun toSdkSessionJson(): String = JSONObject()
        .put("version", 1)
        .put("provider", "jetour")
        .put("device_id", deviceId)
        .put("access_token", accessToken)
        .put("sdk_token", sdkToken)
        .toString()

    /** 是否具备自续期能力（有 refreshToken 时 token 过期也能自动换新）。 */
    val canRenew: Boolean get() = parse(appJson)?.optString("refreshToken").orEmpty().isNotEmpty()

    private fun parse(value: String): JSONObject? =
        if (value.isBlank()) null else runCatching { JSONObject(value) }.getOrNull()

    companion object {
        fun fromJson(value: String): AuthSession? = try {
            val json = JSONObject(value)
            val phone = json.optString("phone")
            val accessToken = json.optString("accessToken")
            val sdkToken = json.optString("sdkToken")
            if (phone.isEmpty() || accessToken.isEmpty()) {
                null
            } else {
                AuthSession(
                    phone = phone,
                    deviceId = json.optString("deviceId"),
                    accessToken = accessToken,
                    sdkToken = sdkToken,
                    loginMode = runCatching { LoginMode.valueOf(json.optString("loginMode")) }
                        .getOrDefault(LoginMode.SMS),
                    loginAtMillis = json.optLong("loginAtMillis"),
                    appJson = json.optString("appJson"),
                    sdkJson = json.optString("sdkJson")
                )
            }
        } catch (_: Exception) {
            null
        }
    }
}

enum class LoginMode { PASSWORD, SMS }
