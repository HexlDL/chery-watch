package com.hexl.chery.watch.widget

import android.content.Context
import com.hexl.chery.watch.data.CommandUiResult
import com.hexl.chery.watch.data.ControlAction
import com.hexl.chery.watch.data.RangeModeStore
import com.hexl.chery.watch.data.SeatMode
import com.hexl.chery.watch.data.SessionStore
import com.hexl.chery.watch.data.VehicleRepository

/** 桌面动作的完整流程：读取登录态 → 下发指令并等待回执 → 刷新快照。 */
object WidgetActionRunner {

    suspend fun run(app: Context, action: WidgetAction): String {
        val session = SessionStore(app).currentSession()
            ?: return "请先打开应用登录"
        val store = WidgetStore(app)
        val snapshot = store.snapshot()
        val repository = VehicleRepository.create(app, session)
        val vin = snapshot?.vin?.takeIf { it.isNotBlank() }
            ?: repository.vehicles().firstOrNull()?.vin
            ?: return "账号下没有绑定车辆"
        val result = executeWidgetAction(repository, vin, action, snapshot)
        runCatching { repository.homeData(vin) }.onSuccess { data ->
            val info = runCatching {
                if (snapshot?.vin != vin || snapshot.vehicleName.isBlank()) {
                    repository.vehicles().firstOrNull { it.vin == vin }
                } else {
                    null
                }
            }.getOrNull()
            store.saveSnapshot(
                WidgetSnapshot.fromOverview(
                    vin = vin,
                    vehicleName = info?.name ?: snapshot?.vehicleName.orEmpty(),
                    plate = info?.plate ?: snapshot?.plate.orEmpty(),
                    overview = data.overview,
                    rangeMode = RangeModeStore(app).load()
                )
            )
        }
        return "${action.label}：${result.statusLabel}"
    }
}

/**
 * 桌面直控的动作下发：显式动作直接发；空调 / 尾门 / 座椅 / 天窗 / 哨兵
 * 依据最近一次缓存快照切换开关，快照未知时默认执行「打开」。
 */
suspend fun executeWidgetAction(
    repository: VehicleRepository,
    vin: String,
    action: WidgetAction,
    snapshot: WidgetSnapshot?
): CommandUiResult = when (action) {
    WidgetAction.LOCK -> repository.control(ControlAction.LOCK, vin)
    WidgetAction.UNLOCK -> repository.control(ControlAction.UNLOCK, vin)
    WidgetAction.AIR -> repository.controlAir(
        vin,
        on = snapshot?.airOn != true,
        temperature = VehicleRepository.DEFAULT_AIR_TEMP
    )

    WidgetAction.TAILGATE -> if (snapshot?.tailgateClosed == false) {
        repository.control(ControlAction.TAILGATE_CLOSE, vin)
    } else {
        repository.control(ControlAction.TAILGATE_OPEN, vin)
    }

    WidgetAction.WINDOW_CLOSE -> repository.control(ControlAction.WINDOW_CLOSE, vin)
    WidgetAction.WINDOW_OPEN -> repository.control(ControlAction.WINDOW_OPEN, vin)
    WidgetAction.FIND_CAR -> repository.control(ControlAction.FLASH_HORN, vin)
    WidgetAction.DEFROST -> repository.control(ControlAction.FRONT_DEFROST, vin)
    WidgetAction.SEAT_HEAT -> repository.controlSeat(
        vin,
        SeatMode.HEAT,
        if ((snapshot?.seatHeatLevel ?: 0) > 0) 0 else 1
    )

    WidgetAction.SEAT_AIRY -> repository.controlSeat(
        vin,
        SeatMode.AIRY,
        if ((snapshot?.seatAiryLevel ?: 0) > 0) 0 else 1
    )

    WidgetAction.SENTINEL -> repository.controlSentinel(vin, snapshot?.sentinelOn != true)
    WidgetAction.SUNROOF -> repository.controlSunroof(vin, snapshot?.sunroofOpen != true)
}
