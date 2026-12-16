package com.hexl.chery.watch.data

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import io.github.cheryvehiclesdk.Config
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import io.github.cheryvehiclesdk.ProtocolCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.EOFException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.util.Base64
import javax.net.ssl.SSLException

/**
 * 奇瑞账号仓库。请求体与 encryptParam 使用 cherysdk 的协议加密，
 * 网络由 Retrofit 发起，全部操作在 Dispatchers.IO 上执行。
 */
class AuthRepository(
    private val api: CheryAuthApi,
    private val store: SessionStore,
    private val config: Config,
    private val gson: Gson,
    private val appContext: Context? = null
) {

    private val key: ByteArray = Base64.getDecoder().decode(config.get("app_body_key_base64"))
    private val authBase: String = config.get("auth_base").trimEnd('/') + "/"

    val deviceId: String get() = store.deviceId

    fun currentSession(): AuthSession? = store.currentSession()

    /** proofJson 来自 SliderSession.consume()，一次请求只能使用一次。 */
    suspend fun requestSmsCode(phone: String, proofJson: String? = null) =
        withContext(Dispatchers.IO) {
            requireValidPhone(phone)
            if (proofJson != null && proofJson.toByteArray().size > 32 * 1024) {
                throw AuthException("validation", "验证结果过大")
            }
            val proof = proofJson?.let { gson.fromJson(it, JsonObject::class.java) }
            val body = SmsCodeRequest(
                mobile = phone,
                slideVerifyParam = proof,
                version = config.get("app_version")
            )
            execute("验证码发送失败") {
                api.post(
                    url("api/v1/common/mobile/sms"),
                    encryptParam(),
                    encryptBody(gson.toJson(body))
                )
            }
            Unit
        }

    suspend fun loginWithSms(phone: String, code: String): AuthSession =
        withContext(Dispatchers.IO) {
            requireValidPhone(phone)
            if (!Regex("[0-9]{4,8}").matches(code)) {
                throw AuthException("validation", "请输入 4-8 位数字验证码")
            }
            val body = SmsLoginRequest(mobile = phone, verificationCode = code, deviceId = deviceId)
            val response = execute("验证码登录失败") {
                api.post(
                    url("api/v1/uaa/mobile/mobile-code-login"),
                    encryptParam(),
                    encryptBody(gson.toJson(body))
                )
            }
            val accessToken = extractAccessToken(response.data)
            if (accessToken.isEmpty() || accessToken.toByteArray().size > 8192) {
                throw AuthException("protocol", "登录响应缺少有效令牌")
            }
            toSession(phone, LoginMode.SMS, accessToken, extractAppJson(response.data))
        }

    fun logout() {
        store.clearSession()
        VehicleRepository.releaseSharedClient()
        appContext?.let { com.hexl.chery.watch.wearsync.WearSessionBridge.clear(it) }
    }

    /** 冷启动已有会话时补推一次给手表，避免手表端一直停留在引导页。 */
    fun syncCurrentToWatch() {
        appContext?.let { com.hexl.chery.watch.wearsync.WearSessionBridge.syncCurrent(it) }
    }

    private fun url(path: String): String = authBase + path.trimStart('/')

    /** 与 SDK app() 一致：未鉴权请求只带 terminal=3，并做 URL 编码。 */
    private fun encryptParam(): String =
        URLEncoder.encode(ProtocolCrypto.appEncrypt("terminal=3", key), "UTF-8")

    /** 密文必须作为纯文本原样写出，不能经 Gson 转成带引号的 JSON 字符串。 */
    private fun encryptBody(body: String): RequestBody =
        ProtocolCrypto.appEncrypt(body, key)
            .toRequestBody("application/json; charset=UTF-8".toMediaType())

    private fun requireValidPhone(phone: String) {
        if (!Regex("1[3-9][0-9]{9}").matches(phone)) {
            throw AuthException("validation", "请输入 11 位有效手机号")
        }
    }

    private suspend fun <T> execute(
        fallbackMessage: String,
        call: suspend () -> ApiEnvelope<T>
    ): ApiEnvelope<T> {
        val response = try {
            call()
        } catch (e: IOException) {
            Log.e(TAG, "network failure: ${e.javaClass.simpleName}: ${e.message}", e)
            throw AuthException("network", networkMessage(e), e)
        } catch (e: AuthException) {
            throw e
        } catch (e: HttpException) {
            val raw = try {
                e.response()?.errorBody()?.string()
            } catch (_: Exception) {
                null
            }
            Log.w(TAG, "http failure ${e.code()}: ${e.message()}, body=${raw?.take(300)}")
            val detail = extractServerMessage(raw) ?: "HTTP ${e.code()}"
            throw AuthException("http_${e.code()}", "$detail（HTTP ${e.code()}）", e)
        } catch (e: Exception) {
            Log.e(TAG, "protocol failure: ${e.javaClass.simpleName}: ${e.message}", e)
            throw AuthException("protocol", "$fallbackMessage：${e.message ?: e.javaClass.simpleName}", e)
        }
        val status = response.status.orEmpty()
        if (status !in setOf("200", "SUCCEED")) {
            val message = listOf(response.message, response.msg, response.error)
                .firstOrNull { !it.isNullOrBlank() }
            val detail = message?.let { "$it（状态码 $status）" }
                ?: "$fallbackMessage（状态码 ${status.ifBlank { "未知" }}）"
            throw AuthException(status.ifBlank { "business" }, detail)
        }
        return response
    }

    private fun networkMessage(e: IOException): String = when (e) {
        is SocketTimeoutException -> "连接服务器超时，请稍后重试"
        is SSLException -> "安全连接失败，请检查网络后重试"
        is EOFException -> "服务器连接中断，请稍后重试"
        else -> "网络异常，请检查连接后重试（${e.javaClass.simpleName}）"
    }

    /** 服务端错误体可能是明文 JSON；提取可读文本，失败时回退为原文片段。 */
    private fun extractServerMessage(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return try {
            val obj = gson.fromJson(raw, JsonObject::class.java)
            listOf("message", "msg", "error", "error_description")
                .mapNotNull { obj?.get(it)?.takeUnless { el -> el.isJsonNull }?.asString }
                .firstOrNull { it.isNotBlank() }
                ?: raw.take(300)
        } catch (_: Exception) {
            raw.take(300)
        }
    }

    /** 登录响应 data 可能是对象，也可能是 JSON 字符串，这里都兼容。 */
    private fun extractAccessToken(data: JsonElement?): String {
        fun fromObject(obj: JsonObject?): String =
            listOf("accessToken", "token")
                .mapNotNull { key -> obj?.get(key)?.takeUnless { it.isJsonNull }?.asString }
                .firstOrNull { it.isNotBlank() }
                .orEmpty()

        return when (data) {
            is JsonObject -> fromObject(data)
            is JsonPrimitive -> runCatching {
                fromObject(gson.fromJson(data.asString, JsonObject::class.java))
            }.getOrDefault("")
            else -> ""
        }
    }

    /**
     * 登录响应 data 里除 accessToken 还有 refreshToken / expireAt，
     * 只保留 SDK 白名单字段后整体存起来，供 token 到期时静默续期。
     */
    private fun extractAppJson(data: JsonElement?): String {
        val obj = when (data) {
            is JsonObject -> data
            is JsonPrimitive -> runCatching {
                gson.fromJson(data.asString, JsonObject::class.java)
            }.getOrNull()
            else -> null
        } ?: return ""
        val kept = JsonObject()
        listOf("accessToken", "refreshToken", "expireAt", "refreshExpireAt").forEach { key ->
            obj.get(key)?.takeUnless { it.isJsonNull }?.let { kept.add(key, it) }
        }
        // 只记录字段名，用于确认登录是否下发 refreshToken（不打印任何令牌内容）。
        Log.d(TAG, "login session fields: ${kept.keySet().toList()}")
        return if (kept.size() == 0) "" else gson.toJson(kept)
    }

    private fun toSession(phone: String, mode: LoginMode, accessToken: String, appJson: String): AuthSession {
        // 保存完整 app 会话（含 refreshToken），后续 token 过期由 SDK 自动续期，无需重新收验证码。
        val session = AuthSession(phone, deviceId, accessToken, "", mode, appJson = appJson)
        store.saveSession(session)
        // 账号切换后旧的内存客户端必须丢弃，否则仍带着上一个账号的令牌。
        VehicleRepository.releaseSharedClient()
        appContext?.let { com.hexl.chery.watch.wearsync.WearSessionBridge.push(it, session) }
        return session
    }

    companion object {
        private const val TAG = "CheryAuth"

        fun create(context: Context): AuthRepository {
            val appContext = context.applicationContext
            val config = Config.bundled(appContext)
            val gson = NetworkModule.gson
            return AuthRepository(NetworkModule.authApi(config), SessionStore(appContext), config, gson, appContext)
        }
    }
}

class AuthException(val code: String, message: String, cause: Throwable? = null) : Exception(message, cause)
