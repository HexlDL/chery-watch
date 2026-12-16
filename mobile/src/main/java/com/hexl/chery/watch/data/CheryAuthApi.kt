package com.hexl.chery.watch.data

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Query
import retrofit2.http.Url

/**
 * 奇瑞账号服务的加密请求通道。
 * Retrofit 负责网络与 JSON 反序列化；请求参数与 body 使用 cherysdk 的协议加密。
 */
interface CheryAuthApi {

    @POST
    suspend fun post(
        @Url url: String,
        @Query("encryptParam", encoded = true) encryptParam: String,
        @Body encryptedBody: RequestBody
    ): ApiEnvelope<JsonElement>
}

data class SmsCodeRequest(
    val mobile: String,
    val template: String = "register_verification_code",
    val slideVerifyParam: JsonObject? = null,
    val version: String
)

data class SmsLoginRequest(
    val mobile: String,
    val verificationCode: String,
    val source: Int = 20,
    val deviceModel: String = "Google",
    val deviceType: String = "android",
    val deviceId: String
)

/** 服务端以 status=200 / SUCCEED 表示成功；错误文本可能在 error / message / msg 中。 */
data class ApiEnvelope<T>(
    val status: String? = null,
    val error: String? = null,
    val message: String? = null,
    val msg: String? = null,
    val data: T? = null
)

