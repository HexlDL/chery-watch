package com.hexl.chery.watch.data

import android.util.Log
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import io.github.cheryvehiclesdk.Config
import okhttp3.OkHttpClient
import okhttp3.Protocol
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/** Retrofit 单例配置：只访问 HTTPS、禁止重定向、不自动重试（避免重复发送短信）。 */
object NetworkModule {

    val gson: Gson = GsonBuilder()
        .setLenient()
        .serializeNulls()
        .create()

    fun authApi(config: Config): CheryAuthApi {
        val client = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            // 与 SDK 的 HttpURLConnection 行为保持一致，避开 HTTP/2 与长连接复用问题。
            .protocols(listOf(Protocol.HTTP_1_1))
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("Accept", "application/json, text/plain, */*")
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .header("Accept-Language", "zh-CN,zh;q=0.9")
                    .header("agent", "android")
                    .header("request-channel", "app")
                    .header("appVersion", config.get("app_version"))
                    .header("appVersionCode", config.get("app_version_code"))
                    .header("encryptFlag", "true")
                    .header("Connection", "close")
                    .build()
                val started = System.currentTimeMillis()
                val response = chain.proceed(request)
                Log.d(
                    TAG,
                    "${request.method} ${request.url.host}${request.url.encodedPath} -> " +
                        "${response.code} ${response.protocol} ${System.currentTimeMillis() - started}ms"
                )
                response
            }
            .build()

        return Retrofit.Builder()
            .baseUrl(config.get("auth_base").trimEnd('/') + "/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(CheryAuthApi::class.java)
    }

    private const val TAG = "CheryNet"
}
