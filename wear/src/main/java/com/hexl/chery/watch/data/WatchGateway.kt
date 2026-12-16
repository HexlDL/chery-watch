package com.hexl.chery.watch.data

import android.content.Context
import io.github.cheryvehiclesdk.CheryClient
import io.github.cheryvehiclesdk.CheryException
import io.github.cheryvehiclesdk.CommandResult
import io.github.cheryvehiclesdk.CommandTicket
import io.github.cheryvehiclesdk.Config
import io.github.cheryvehiclesdk.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

interface WatchGateway {
    suspend fun vehicles(session: WatchSession): List<WatchVehicle>
    suspend fun overview(session: WatchSession, vin: String): WatchOverview
    suspend fun controlAir(session: WatchSession, vin: String, on: Boolean, temperature: Int): CommandOutcome
    suspend fun control(session: WatchSession, vin: String, action: WatchAction): CommandOutcome

    /** 收到手机新推送的会话时丢弃旧客户端，下一次调用用新令牌重新导入。 */
    fun reset() = Unit
}

/**
 * 真实车控网关：手表独立通过 cherysdk 访问车云。
 * 会话由手机同步，令牌由 SDK 自动续期；刷新后的令牌回写加密存储。
 * 控制指令只提交一次、只等一次回执，不自动重发。
 */
class WatchGatewayImpl(
    context: Context,
    private val store: WatchSessionStore
) : WatchGateway {

    private val appContext = context.applicationContext
    private val clientLock = Any()
    private var client: CheryClient? = null
    private var clientKey: String? = null

    private fun clientFor(session: WatchSession): CheryClient = synchronized(clientLock) {
        val key = "${session.phone}@${session.deviceId}"
        val current = client
        if (current != null && clientKey == key) {
            current
        } else {
            CheryClient(Config.bundled(appContext)).apply {
                importSession(Session.fromJson(session.toCherySessionJson()))
            }.also {
                client = it
                clientKey = key
            }
        }
    }

    override fun reset() {
        synchronized(clientLock) {
            client = null
            clientKey = null
        }
    }

    private suspend fun <T> io(session: WatchSession, block: suspend (CheryClient) -> T): T =
        withContext(Dispatchers.IO) {
            val active = clientFor(session)
            try {
                block(active)
            } finally {
                syncSession(session, active)
            }
        }

    private fun syncSession(session: WatchSession, active: CheryClient) {
        runCatching {
            val exported = JSONObject(active.exportSession().toJson())
            val app = exported.optJSONObject("app") ?: return@runCatching
            val sdk = exported.optJSONObject("sdk") ?: JSONObject()
            val access = app.optString("accessToken")
            if (access.isEmpty()) return@runCatching
            val latest = session.copy(
                accessToken = access,
                sdkToken = sdk.optString("sdk_token"),
                appJson = app.toString(),
                sdkJson = sdk.toString()
            )
            val stored = store.currentSession()
            val changed = stored == null ||
                stored.accessToken != latest.accessToken ||
                stored.sdkToken != latest.sdkToken ||
                stored.appJson != latest.appJson ||
                stored.sdkJson != latest.sdkJson
            if (changed) {
                store.saveSession(latest)
                store.lastSyncedAt = System.currentTimeMillis()
            }
        }
    }

    override suspend fun vehicles(session: WatchSession): List<WatchVehicle> =
        io(session) { client -> WatchParser.parseVehicles(client.vehicles()) }

    override suspend fun overview(session: WatchSession, vin: String): WatchOverview =
        io(session) { client -> WatchParser.parseOverview(client.state(vin)) }

    override suspend fun controlAir(
        session: WatchSession,
        vin: String,
        on: Boolean,
        temperature: Int
    ): CommandOutcome = io(session) { client ->
        val ticket = if (on) {
            client.controls.air(
                JSONObject()
                    .put("airType", "0")
                    .put("airControlType", "1")
                    .put("temperature", temperature.coerceIn(16, 32).toString())
                    .put("times", "5"),
                vin,
                true
            )
        } else {
            client.controls.air(
                JSONObject().put("airType", "0").put("airControlType", "0"),
                vin,
                true
            )
        }
        await(client, ticket)
    }

    override suspend fun control(
        session: WatchSession,
        vin: String,
        action: WatchAction
    ): CommandOutcome = io(session) { client ->
        val ticket = when (action) {
            WatchAction.LOCK -> client.lock(vin)
            WatchAction.UNLOCK -> client.unlock(vin, true)
            WatchAction.WINDOW_CLOSE -> client.controlWindows("close", vin)
            WatchAction.WINDOW_OPEN -> client.controlWindows("open", vin)
            WatchAction.TAILGATE_OPEN -> client.controlTailgate("open", vin, true)
            WatchAction.TAILGATE_CLOSE -> client.controlTailgate("close", vin, true)
            WatchAction.FLASH_HORN -> client.controls.findCar(
                JSONObject().put("controlType", 3), vin, true
            )
        }
        await(client, ticket)
    }

    /** 提交后只等一次回执；超时/未确认按“未确认”返回，绝不自动重发。 */
    private fun await(client: CheryClient, ticket: CommandTicket): CommandOutcome = try {
        val result = client.waitForCommand(ticket, 20_000, 2_000)
        CommandOutcome(result.status, commandDetail(result))
    } catch (e: CheryException) {
        if (e.kind in setOf("uncertain", "timeout")) {
            CommandOutcome(
                "未确认",
                "指令已提交，但未收到明确回执；请勿重复发送，请先核对车况"
            )
        } else {
            throw e
        }
    }

    private fun commandDetail(result: CommandResult): String = listOfNotNull(
        result.result.takeIf { it.isNotEmpty() }?.let { "结果码：$it" },
        result.message.takeIf { it.isNotEmpty() }
    ).joinToString(" ")

    companion object {
        fun friendlyError(error: Throwable): String = when (error) {
            is CheryException -> when (error.kind) {
                "authentication" -> "登录已失效，请在手机 App 重新登录后同步"
                "unsupported" -> "当前车辆不支持该功能"
                "uncertain", "timeout" -> "指令状态未确认，请核对车况后重试"
                "network", "transport" -> "网络异常，请检查手表网络后重试"
                else -> "车云服务异常，请稍后重试"
            }

            else -> error.message?.takeIf { it.isNotBlank() } ?: "操作失败，请稍后重试"
        }
    }
}

/**
 * 仅用于 debug 构建的视觉演示数据（adb extra demo=true 才启用），
 * 不访问网络、不发送真实车控指令。
 */
class DemoWatchGateway : WatchGateway {
    private var overview = WatchOverview(
        batteryPercent = 82.0,
        rangeKm = 402.0,
        isBattery = true,
        airOn = false,
        airTargetTemp = 25.0,
        tailgateClosed = true,
        doorLocked = true,
        windowsClosed = true,
        online = true
    )

    override suspend fun vehicles(session: WatchSession): List<WatchVehicle> {
        delayDemo()
        return listOf(WatchVehicle("LDEMO000000000001", "我的爱车", "辽A·D12345"))
    }

    override suspend fun overview(session: WatchSession, vin: String): WatchOverview {
        delayDemo()
        return overview
    }

    override suspend fun controlAir(
        session: WatchSession,
        vin: String,
        on: Boolean,
        temperature: Int
    ): CommandOutcome {
        delayDemo(700)
        overview = overview.copy(
            airOn = on,
            airTargetTemp = if (on) temperature.toDouble() else overview.airTargetTemp
        )
        return CommandOutcome("success", "演示数据")
    }

    override suspend fun control(
        session: WatchSession,
        vin: String,
        action: WatchAction
    ): CommandOutcome {
        delayDemo(700)
        overview = when (action) {
            WatchAction.LOCK -> overview.copy(doorLocked = true)
            WatchAction.UNLOCK -> overview.copy(doorLocked = false)
            WatchAction.TAILGATE_OPEN -> overview.copy(tailgateClosed = false)
            WatchAction.TAILGATE_CLOSE -> overview.copy(tailgateClosed = true)
            WatchAction.WINDOW_CLOSE -> overview.copy(windowsClosed = true)
            WatchAction.WINDOW_OPEN -> overview.copy(windowsClosed = false)
            WatchAction.FLASH_HORN -> overview
        }
        return CommandOutcome("success", "演示数据")
    }

    private suspend fun delayDemo(ms: Long = 380) {
        kotlinx.coroutines.delay(ms)
    }

    companion object {
        val SESSION = WatchSession(
            phone = "demo",
            deviceId = "watch-demo",
            accessToken = "demo",
            loginAtMillis = 0L
        )
    }
}
