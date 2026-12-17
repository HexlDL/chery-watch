package com.hexl.chery.watch.ui.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.hexl.chery.watch.data.AuthSession
import com.hexl.chery.watch.data.CommandLogEntry
import com.hexl.chery.watch.data.CommandLogStore
import com.hexl.chery.watch.data.CommandUiResult
import com.hexl.chery.watch.data.ControlAction
import com.hexl.chery.watch.data.HomeData
import com.hexl.chery.watch.data.RangeMode
import com.hexl.chery.watch.data.RangeModeStore
import com.hexl.chery.watch.data.SeatMode
import com.hexl.chery.watch.data.TravelReservation
import com.hexl.chery.watch.data.TravelReservationStore
import com.hexl.chery.watch.data.VehicleInfo
import com.hexl.chery.watch.data.VehicleOverview
import com.hexl.chery.watch.data.VehicleNameStore
import com.hexl.chery.watch.data.VehicleRepository
import com.hexl.chery.watch.data.WeatherInfo
import com.hexl.chery.watch.data.WeatherRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val vehicles: List<VehicleInfo> = emptyList(),
    val selectedVin: String? = null,
    val homeData: HomeData? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val showTyreDetails: Boolean = false,
    /** 车辆功能弹层：空调、座椅需要选参数，天窗与哨兵直接切换。 */
    val openFunction: VehicleFunction? = null,
    val functionBusy: Boolean = false,
    val airDraftTemp: Int = VehicleRepository.DEFAULT_AIR_TEMP,
    /** 座椅弹层当前编辑的是加热还是通风。 */
    val seatDraftMode: SeatMode = SeatMode.HEAT,
    val seatDraftLevel: Int = 2,
    val error: String? = null,
    val commandResult: CommandUiResult? = null,
    val pendingConfirm: ControlAction? = null,
    /** 消息中心：最近的车控操作记录。 */
    val commandLog: List<CommandLogEntry> = emptyList(),
    val showCommandLog: Boolean = false,
    /** 消息中心是否已读：有新指令时置 false，打开后置 true，用于铃铛红点。 */
    val commandLogRead: Boolean = true,
    /** 按 VIN 保存的车辆自定义名称。 */
    val customNames: Map<String, String> = emptyMap(),
    /** 车辆所在位置的当天天气；加载失败或未定位时为 null。 */
    val weather: WeatherInfo? = null,
    /** 续航显示口径：综合剩余续航 / CLTC 标称续航。 */
    val rangeMode: RangeMode = RangeMode.DYNAMIC,
    /** 预约出行弹层、草稿与已保存的预约列表。 */
    val showTravelReservation: Boolean = false,
    val travelDraft: TravelReservation = TravelReservation(),
    val lastTravel: TravelReservation? = null,
    val travelPlans: List<TravelReservation> = emptyList(),
    /** 正在编辑列表中的第几条；null 表示新建。 */
    val travelEditingIndex: Int? = null,
    val travelBusy: Boolean = false,
    /** 保存预约失败的提示，显示在弹层内（弹层会挡住底部提示条）。 */
    val travelError: String? = null,
    /** 车辆位置弹层、逆地理地址与定位刷新状态。 */
    val showVehicleLocation: Boolean = false,
    val vehicleAddress: String? = null,
    val locationBusy: Boolean = false,
    val locationError: String? = null,
    /** 充电状态页面（仅充电中点击车辆状态卡进入）与刷新状态。 */
    val showChargingDetails: Boolean = false,
    val chargingRefreshing: Boolean = false,
    /** 我的页：行程控制（车辆行驶记录开关）。 */
    val tripRecordEnabled: Boolean? = null,
    val tripRecordLoading: Boolean = false,
    val tripRecordBusy: Boolean = false,
    val tripRecordError: String? = null
) {
    val selectedVehicle: VehicleInfo? get() = vehicles.firstOrNull { it.vin == selectedVin }
    val overview get() = homeData?.overview
    /** 按当前口径取续航；CLTC 字段缺失时回退综合续航。 */
    val selectedRangeKm: Double?
        get() = if (rangeMode == RangeMode.CLTC) {
            overview?.rangeCltcKm ?: overview?.rangeKm
        } else {
            overview?.rangeKm
        }
    val customName: String? get() = selectedVin?.let { customNames[it] }
    val displayName: String get() = customName ?: selectedVehicle?.name ?: "未选择车辆"
    val headerTitle: String get() = customName ?: "我的爱车"
}

/** 首页“车辆功能”四宫格，对应车控里的空调 / 座椅加热 / 天窗 / 哨兵。 */
enum class VehicleFunction(val title: String, val subtitle: String, val icon: String) {
    AIR("空调", "远程空调", "ac"),
    SEAT("座椅", "座椅加热", "seat"),
    SUNROOF("天窗", "天窗开合", "sunroof"),
    SENTINEL("哨兵", "安防模式", "sentinel")
}

sealed interface HomeEvent {
    data object Refresh : HomeEvent
    data class VehicleSelected(val vin: String) : HomeEvent
    data class ControlRequested(val action: ControlAction) : HomeEvent
    data object ConfirmControl : HomeEvent
    data object DismissConfirm : HomeEvent
    data object DismissError : HomeEvent
    data object OpenTyreDetails : HomeEvent
    data object CloseTyreDetails : HomeEvent

    /** 右上角铃铛：打开 / 关闭消息中心，清空历史记录。 */
    data object OpenCommandLog : HomeEvent
    data object CloseCommandLog : HomeEvent
    data object ClearCommandLog : HomeEvent

    /** 保存车辆自定义名称；传空字符串恢复默认名称。 */
    data class RenameVehicle(val name: String) : HomeEvent

    /** 切换续航显示口径（综合 / CLTC）。 */
    data class RangeModeChanged(val mode: RangeMode) : HomeEvent

    /** 点击四宫格：空调/座椅打开弹层，天窗/哨兵按当前状态取反。 */
    data class FunctionClicked(val function: VehicleFunction) : HomeEvent
    data object DismissFunction : HomeEvent
    data class AirRequested(val on: Boolean, val temperature: Int) : HomeEvent
    data class SeatRequested(val mode: SeatMode, val level: Int) : HomeEvent
    data class AirTempChanged(val temperature: Int) : HomeEvent
    data class SeatModeChanged(val mode: SeatMode) : HomeEvent
    data class SeatLevelChanged(val level: Int) : HomeEvent

    /** 快捷控制「预约出行」：打开弹层、修改草稿、保存预约。 */
    data object OpenTravelReservation : HomeEvent
    data object DismissTravelReservation : HomeEvent
    data class TravelDraftChanged(val draft: TravelReservation) : HomeEvent
    data object SubmitTravelReservation : HomeEvent
    data object NewTravelReservation : HomeEvent
    data class EditTravelPlan(val index: Int) : HomeEvent
    data class DeleteTravelPlan(val index: Int) : HomeEvent

    /** 当前车辆位置：打开地图弹层、关闭、调用车端定位刷新。 */
    data object OpenVehicleLocation : HomeEvent
    data object DismissVehicleLocation : HomeEvent
    data object RefreshVehicleLocation : HomeEvent

    /** 充电状态页面：仅充电中可打开，支持手动刷新一次实时车况。 */
    data object OpenChargingDetails : HomeEvent
    data object DismissChargingDetails : HomeEvent
    data object RefreshChargingStatus : HomeEvent

    /** 我的页：读取车云行程记录开关、切换是否记录当前行程。 */
    data object LoadTripRecordState : HomeEvent
    data class ToggleTripRecord(val enabled: Boolean) : HomeEvent
}

sealed interface HomeEffect {
    data class Message(val text: String) : HomeEffect
}

/** 首页：只做概览展示与常用车控，沿用协程 + MVVM。 */
class HomeViewModel(
    private val repository: VehicleRepository,
    private val logStore: CommandLogStore,
    private val nameStore: VehicleNameStore,
    private val weatherRepository: WeatherRepository,
    private val rangeStore: RangeModeStore,
    private val travelStore: TravelReservationStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<HomeEffect>(extraBufferCapacity = 4)
    val effects: SharedFlow<HomeEffect> = _effects.asSharedFlow()

    /** 最近一次指令成功的时间戳：这段时间内刷新以本地状态为准，避免车况滞后回弹。 */
    private var lastControlAt = 0L

    init {
        val lastTravel = travelStore.load()
        _uiState.update {
            it.copy(
                commandLog = logStore.load(),
                customNames = nameStore.all(),
                rangeMode = rangeStore.load(),
                lastTravel = lastTravel,
                travelDraft = lastTravel ?: TravelReservation()
            )
        }
        refresh()
    }

    fun onEvent(event: HomeEvent) {
        when (event) {
            HomeEvent.Refresh -> refresh()
            is HomeEvent.VehicleSelected -> {
                val plans = travelStore.plans(event.vin)
                _uiState.update {
                    it.copy(
                        selectedVin = event.vin,
                        homeData = null,
                        error = null,
                        commandResult = null,
                        travelPlans = plans,
                        travelEditingIndex = null,
                        showVehicleLocation = false,
                        vehicleAddress = null,
                        locationError = null,
                        showChargingDetails = false,
                        chargingRefreshing = false,
                        tripRecordEnabled = null,
                        tripRecordLoading = false,
                        tripRecordBusy = false,
                        tripRecordError = null
                    )
                }
                loadHomeData(event.vin)
            }

            is HomeEvent.ControlRequested -> {
                val vin = _uiState.value.selectedVin
                if (vin == null) {
                    _effects.tryEmit(HomeEffect.Message("请先选择车辆"))
                } else if (event.action.confirm) {
                    _uiState.update { it.copy(pendingConfirm = event.action) }
                } else {
                    executeControl(event.action, vin)
                }
            }

            HomeEvent.ConfirmControl -> {
                val action = _uiState.value.pendingConfirm
                val vin = _uiState.value.selectedVin
                _uiState.update { it.copy(pendingConfirm = null) }
                if (action != null && vin != null) executeControl(action, vin)
            }

            HomeEvent.DismissConfirm -> _uiState.update { it.copy(pendingConfirm = null) }
            HomeEvent.DismissError -> _uiState.update { it.copy(error = null) }
            HomeEvent.OpenTyreDetails -> _uiState.update { it.copy(showTyreDetails = true) }
            HomeEvent.CloseTyreDetails -> _uiState.update { it.copy(showTyreDetails = false) }

            HomeEvent.OpenCommandLog -> _uiState.update {
                it.copy(showCommandLog = true, commandLog = logStore.load(), commandLogRead = true)
            }

            HomeEvent.CloseCommandLog -> _uiState.update { it.copy(showCommandLog = false) }

            HomeEvent.ClearCommandLog -> _uiState.update { it.copy(commandLog = logStore.clear()) }

            is HomeEvent.RenameVehicle -> {
                val vin = _uiState.value.selectedVin
                if (vin == null) {
                    _effects.tryEmit(HomeEffect.Message("请先选择车辆"))
                } else {
                    nameStore.save(vin, event.name)
                    _uiState.update { it.copy(customNames = nameStore.all()) }
                    _effects.tryEmit(
                        HomeEffect.Message(
                            if (event.name.isBlank()) "已恢复默认车辆名称" else "车辆名称已更新"
                        )
                    )
                }
            }

            is HomeEvent.RangeModeChanged -> {
                rangeStore.save(event.mode)
                _uiState.update { it.copy(rangeMode = event.mode) }
            }

            is HomeEvent.FunctionClicked -> onFunctionClicked(event.function)
            HomeEvent.DismissFunction -> _uiState.update { it.copy(openFunction = null) }
            is HomeEvent.AirTempChanged -> _uiState.update {
                it.copy(airDraftTemp = event.temperature.coerceIn(16, 32))
            }

            is HomeEvent.SeatModeChanged -> _uiState.update {
                // 切换加热 / 通风时，档位跟随该模式当前的真实档位（未知则保持默认 2 档）。
                val current = if (event.mode == SeatMode.HEAT) it.overview?.seatHeatLevel
                else it.overview?.seatAiryLevel
                it.copy(seatDraftMode = event.mode, seatDraftLevel = current ?: it.seatDraftLevel)
            }

            is HomeEvent.SeatLevelChanged -> _uiState.update {
                it.copy(seatDraftLevel = event.level.coerceIn(0, 3))
            }

            is HomeEvent.AirRequested -> submitFunction(
                label = if (event.on) "打开空调" else "关闭空调",
                action = if (event.on) ControlAction.AIR_ON else ControlAction.AIR_OFF,
                call = { vin -> repository.controlAir(vin, event.on, event.temperature) },
                apply = { data ->
                    data.copy(
                        overview = data.overview.copy(
                            airOn = event.on,
                            airTargetTemp = if (event.on) event.temperature.toDouble() else data.overview.airTargetTemp
                        )
                    )
                }
            )

            HomeEvent.OpenTravelReservation -> _uiState.update {
                it.copy(
                    showTravelReservation = true,
                    travelEditingIndex = null,
                    travelError = null,
                    travelDraft = it.travelPlans.lastOrNull() ?: it.lastTravel ?: TravelReservation()
                )
            }

            HomeEvent.DismissTravelReservation -> _uiState.update {
                if (it.travelBusy) it else it.copy(showTravelReservation = false)
            }

            is HomeEvent.TravelDraftChanged -> _uiState.update {
                if (it.travelBusy) it
                else it.copy(travelDraft = event.draft.normalized(), travelError = null)
            }

            HomeEvent.SubmitTravelReservation -> submitTravel()

            HomeEvent.NewTravelReservation -> _uiState.update {
                if (it.travelBusy) it
                else it.copy(
                    travelEditingIndex = null,
                    travelDraft = TravelReservation(),
                    travelError = null
                )
            }

            is HomeEvent.EditTravelPlan -> _uiState.update {
                val plan = it.travelPlans.getOrNull(event.index)
                if (it.travelBusy || plan == null) it
                else it.copy(
                    travelEditingIndex = event.index,
                    travelDraft = plan,
                    travelError = null
                )
            }

            is HomeEvent.DeleteTravelPlan -> deleteTravelPlan(event.index)

            HomeEvent.OpenVehicleLocation -> {
                _uiState.update { it.copy(showVehicleLocation = true, locationError = null) }
                loadVehicleAddress()
            }

            HomeEvent.DismissVehicleLocation -> _uiState.update {
                it.copy(showVehicleLocation = false, locationError = null)
            }

            HomeEvent.RefreshVehicleLocation -> refreshVehicleLocation()

            HomeEvent.OpenChargingDetails -> {
                if (_uiState.value.overview?.charging == true) {
                    _uiState.update { it.copy(showChargingDetails = true) }
                }
            }

            HomeEvent.DismissChargingDetails -> _uiState.update {
                it.copy(showChargingDetails = false)
            }

            HomeEvent.RefreshChargingStatus -> refreshChargingStatus()

            HomeEvent.LoadTripRecordState -> loadTripRecordState()

            is HomeEvent.ToggleTripRecord -> toggleTripRecord(event.enabled)

            is HomeEvent.SeatRequested -> {
                val on = event.level > 0
                val heat = event.mode == SeatMode.HEAT
                submitFunction(
                    label = if (on) "座椅${event.mode.label} ${event.level} 档" else "关闭座椅${event.mode.label}",
                    action = when {
                        heat && on -> ControlAction.SEAT_HEAT
                        heat -> ControlAction.SEAT_HEAT_OFF
                        on -> ControlAction.SEAT_AIRY
                        else -> ControlAction.SEAT_AIRY_OFF
                    },
                    call = { vin -> repository.controlSeat(vin, event.mode, event.level) },
                    apply = { data ->
                        val overview = data.overview
                        // 开启一侧时另一侧归零（null 表示不改动），与下发指令的互斥语义一致。
                        val other = if (on) 0 else null
                        data.copy(
                            overview = if (heat) overview.copy(seatHeatLevel = event.level, seatAiryLevel = other)
                            else overview.copy(seatAiryLevel = event.level, seatHeatLevel = other)
                        )
                    }
                )
            }
        }
    }

    /** 从本地预约列表移除一条记录（仅影响本机列表）。 */
    private fun deleteTravelPlan(index: Int) {
        val state = _uiState.value
        if (state.travelBusy) return
        if (index !in state.travelPlans.indices) return
        val next = state.travelPlans.toMutableList().apply { removeAt(index) }
        travelStore.savePlans(state.selectedVin, next)
        val editing = state.travelEditingIndex
        val nextEditing = when {
            editing == null -> null
            editing == index -> null
            editing > index -> editing - 1
            else -> editing
        }
        _uiState.update {
            it.copy(
                travelPlans = next,
                travelEditingIndex = nextEditing,
                lastTravel = next.lastOrNull() ?: it.lastTravel,
                travelDraft = if (editing == index) TravelReservation() else it.travelDraft
            )
        }
        _effects.tryEmit(HomeEffect.Message("已从预约列表删除"))
    }

    /** 保存预约出行设定：提交到车端并记录操作日志，成功后更新本地预约列表。 */
    private fun submitTravel() {
        val vin = _uiState.value.selectedVin
        if (vin == null) {
            _effects.tryEmit(HomeEffect.Message("请先选择车辆"))
            return
        }
        val reservation = _uiState.value.travelDraft.normalized()
        viewModelScope.launch {
            _uiState.update { it.copy(travelBusy = true, travelError = null, error = null) }
            try {
                val result = repository.scheduleTravel(vin, reservation)
                val logged = log("预约出行", result.status, result.detail, result.ticket)
                if (result.status == "success") {
                    val current = _uiState.value
                    val plans = current.travelPlans.toMutableList()
                    val editing = current.travelEditingIndex
                    if (editing != null && editing in plans.indices) {
                        plans[editing] = reservation
                    } else {
                        val same = plans.indexOfFirst {
                            it.timeLabel == reservation.timeLabel && it.cycle == reservation.cycle
                        }
                        if (same >= 0) plans[same] = reservation else plans.add(reservation)
                    }
                    travelStore.savePlans(vin, plans)
                    travelStore.save(reservation)
                    _uiState.update {
                        it.copy(
                            travelBusy = false,
                            showTravelReservation = false,
                            travelEditingIndex = null,
                            travelError = null,
                            travelDraft = reservation,
                            lastTravel = reservation,
                            travelPlans = plans,
                            commandResult = result,
                            commandLog = logged,
                            commandLogRead = false
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            travelBusy = false,
                            travelError = "保存失败：${result.detail.ifBlank { result.statusLabel }}",
                            commandResult = result,
                            commandLog = logged,
                            commandLogRead = false
                        )
                    }
                }
                _effects.emit(HomeEffect.Message("预约出行：${result.statusLabel}"))
            } catch (e: Exception) {
                val reason = VehicleRepository.friendlyError(e)
                val logged = log("预约出行", "failed", reason)
                _uiState.update {
                    it.copy(
                        travelBusy = false,
                        travelError = "保存失败：$reason",
                        error = "预约出行失败：$reason",
                        commandLog = logged,
                        commandLogRead = false
                    )
                }
                _effects.emit(HomeEffect.Message("预约出行失败：$reason"))
            }
        }
    }

    private fun onFunctionClicked(function: VehicleFunction) {
        val overview = _uiState.value.overview
        when (function) {
            VehicleFunction.AIR -> _uiState.update {
                it.copy(
                    openFunction = function,
                    airDraftTemp = overview?.airTargetTemp?.toInt()?.coerceIn(16, 32)
                        ?: VehicleRepository.DEFAULT_AIR_TEMP
                )
            }

            VehicleFunction.SEAT -> _uiState.update {
                // 进弹层时定位到当前正在工作的模式，都没开就默认加热。
                val mode = if ((overview?.seatAiryLevel ?: 0) > 0) SeatMode.AIRY else SeatMode.HEAT
                val level = if (mode == SeatMode.HEAT) overview?.seatHeatLevel else overview?.seatAiryLevel
                it.copy(openFunction = function, seatDraftMode = mode, seatDraftLevel = level ?: 2)
            }

            // 天窗、哨兵是开 / 关两态，点击即按当前状态取反，并走安全确认。
            VehicleFunction.SUNROOF -> onEvent(
                HomeEvent.ControlRequested(
                    if (overview?.sunroofOpen == true) ControlAction.SUNROOF_CLOSE else ControlAction.SUNROOF_OPEN
                )
            )

            VehicleFunction.SENTINEL -> onEvent(
                HomeEvent.ControlRequested(
                    if (overview?.sentinelOn == true) ControlAction.SENTINEL_OFF else ControlAction.SENTINEL_ON
                )
            )
        }
    }

    /** 车辆功能统一执行：加忙碌标记、成功后本地翻转状态并关闭弹层。 */
    private fun submitFunction(
        label: String,
        action: ControlAction,
        call: suspend (vin: String) -> CommandUiResult,
        apply: (HomeData) -> HomeData
    ) {
        val vin = _uiState.value.selectedVin
        if (vin == null) {
            _effects.tryEmit(HomeEffect.Message("请先选择车辆"))
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(functionBusy = true, error = null) }
            try {
                val result = call(vin)
                val current = _uiState.value
                if (result.status == "success") lastControlAt = System.currentTimeMillis()
                val home = if (result.status == "success") current.homeData?.let(apply) else current.homeData
                val logged = log(label, result.status, result.detail, result.ticket)
                _uiState.update {
                    it.copy(
                        functionBusy = false,
                        openFunction = null,
                        homeData = home,
                        commandResult = result,
                        commandLog = logged, commandLogRead = false
                    )
                }
                _effects.emit(HomeEffect.Message("$label：${result.statusLabel}"))
            } catch (e: Exception) {
                val reason = VehicleRepository.friendlyError(e)
                val logged = log(label, "failed", reason)
                _uiState.update {
                    it.copy(
                        functionBusy = false,
                        error = "$label 失败：$reason",
                        commandLog = logged, commandLogRead = false
                    )
                }
                _effects.emit(HomeEffect.Message("$label 失败：$reason"))
            }
        }
    }

    private fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, isRefreshing = true, error = null) }
            try {
                val list = repository.vehicles()
                val vin = _uiState.value.selectedVin?.takeIf { selected -> list.any { it.vin == selected } }
                    ?: list.firstOrNull()?.vin
                val plans = if (vin == null) emptyList() else travelStore.plans(vin)
                _uiState.update {
                    it.copy(vehicles = list, selectedVin = vin, travelPlans = plans)
                }
                if (vin != null) {
                    loadHomeData(vin, refreshing = true)
                } else {
                    _uiState.update { it.copy(homeData = null, isLoading = false, isRefreshing = false) }
                    _effects.emit(HomeEffect.Message("账号下没有绑定车辆"))
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, isRefreshing = false, error = VehicleRepository.friendlyError(e))
                }
            }
        }
    }

    private fun loadHomeData(vin: String, refreshing: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val data = repository.homeData(vin)
                val previous = _uiState.value.homeData?.takeIf { _uiState.value.selectedVin == vin }
                val preferLocal = System.currentTimeMillis() - lastControlAt < LOCAL_STATE_GRACE_MS
                val merged = data.copy(
                    overview = mergeOverview(data.overview, previous?.overview, preferLocal)
                )
                _uiState.update {
                    it.copy(homeData = merged, isLoading = false, isRefreshing = false)
                }
                loadWeather(merged.overview)
                if (_uiState.value.showVehicleLocation) loadVehicleAddress()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = "车况加载失败：${VehicleRepository.friendlyError(e)}"
                    )
                }
            }
        }
    }

    /** 车辆坐标变化或打开位置弹层时，异步解析可读地址；失败时界面回退显示坐标。 */
    private fun loadVehicleAddress() {
        val overview = _uiState.value.overview
        val lat = overview?.latitude
        val lon = overview?.longitude
        if (lat == null || lon == null) {
            _uiState.update { it.copy(vehicleAddress = null) }
            return
        }
        viewModelScope.launch {
            val address = repository.reverseAddress(lat, lon)
            _uiState.update { it.copy(vehicleAddress = address) }
        }
    }

    /** 请求车端刷新定位：成功回执后稍等再拉一次车况，拿到最新坐标与地址。 */
    private fun refreshVehicleLocation() {
        val state = _uiState.value
        val vin = state.selectedVin
        if (vin == null) {
            _effects.tryEmit(HomeEffect.Message("请先选择车辆"))
            return
        }
        if (state.locationBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(locationBusy = true, locationError = null) }
            try {
                val result = repository.refreshVehicleLocation(vin)
                val logged = log("车辆定位", result.status, result.detail, result.ticket)
                if (result.status == "success") {
                    delay(1500)
                    val data = repository.homeData(vin)
                    val previous = _uiState.value.homeData?.takeIf { _uiState.value.selectedVin == vin }
                    val merged = data.copy(
                        overview = mergeOverview(data.overview, previous?.overview, false)
                    )
                    _uiState.update {
                        it.copy(
                            homeData = merged,
                            locationBusy = false,
                            commandResult = result,
                            commandLog = logged,
                            commandLogRead = false
                        )
                    }
                    loadWeather(merged.overview)
                    if (_uiState.value.showVehicleLocation) loadVehicleAddress()
                } else {
                    _uiState.update {
                        it.copy(
                            locationBusy = false,
                            locationError = "刷新失败：${result.detail.ifBlank { result.statusLabel }}",
                            commandResult = result,
                            commandLog = logged,
                            commandLogRead = false
                        )
                    }
                }
                _effects.emit(HomeEffect.Message("车辆定位：${result.statusLabel}"))
            } catch (e: Exception) {
                val reason = VehicleRepository.friendlyError(e)
                val logged = log("车辆定位", "failed", reason)
                _uiState.update {
                    it.copy(
                        locationBusy = false,
                        locationError = "刷新失败：$reason",
                        commandLog = logged,
                        commandLogRead = false
                    )
                }
                _effects.emit(HomeEffect.Message("车辆定位失败：$reason"))
            }
        }
    }

    /** 充电状态页手动刷新：只拉一次车况，不触发表层下拉刷新与车控指令。 */
    private fun refreshChargingStatus() {
        val state = _uiState.value
        val vin = state.selectedVin ?: return
        if (state.chargingRefreshing) return
        viewModelScope.launch {
            _uiState.update { it.copy(chargingRefreshing = true) }
            try {
                val data = repository.homeData(vin)
                val previous = _uiState.value.homeData?.takeIf { _uiState.value.selectedVin == vin }
                val merged = data.copy(
                    overview = mergeOverview(data.overview, previous?.overview, false)
                )
                _uiState.update {
                    it.copy(
                        homeData = merged,
                        chargingRefreshing = false
                    )
                }
                loadWeather(merged.overview)
            } catch (e: Exception) {
                _uiState.update { it.copy(chargingRefreshing = false) }
                _effects.emit(HomeEffect.Message("充电状态刷新失败：${VehicleRepository.friendlyError(e)}"))
            }
        }
    }

    /** 我的页：每次进入时读取一次行程记录开关，避免展示过期状态。 */
    private fun loadTripRecordState() {
        val state = _uiState.value
        val vin = state.selectedVin ?: return
        if (state.tripRecordLoading || state.tripRecordBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(tripRecordLoading = true, tripRecordError = null) }
            try {
                val enabled = repository.tripRecordState(vin)
                _uiState.update {
                    if (it.selectedVin == vin) {
                        it.copy(tripRecordEnabled = enabled, tripRecordLoading = false)
                    } else {
                        it
                    }
                }
            } catch (e: Exception) {
                val reason = VehicleRepository.friendlyError(e)
                _uiState.update {
                    if (it.selectedVin == vin) {
                        it.copy(tripRecordLoading = false, tripRecordError = "读取开关失败：$reason")
                    } else {
                        it
                    }
                }
            }
        }
    }

    /** 我的页：切换行程记录开关，成功后再更新界面状态。 */
    private fun toggleTripRecord(enabled: Boolean) {
        val state = _uiState.value
        val vin = state.selectedVin ?: return
        if (state.tripRecordBusy || state.tripRecordEnabled == null) return
        viewModelScope.launch {
            _uiState.update { it.copy(tripRecordBusy = true, tripRecordError = null) }
            try {
                repository.setTripRecordEnabled(vin, enabled)
                _uiState.update {
                    if (it.selectedVin == vin) {
                        it.copy(tripRecordEnabled = enabled, tripRecordBusy = false)
                    } else {
                        it
                    }
                }
                _effects.emit(HomeEffect.Message(if (enabled) "行程记录已开启" else "行程记录已关闭"))
            } catch (e: Exception) {
                val reason = VehicleRepository.friendlyError(e)
                _uiState.update {
                    if (it.selectedVin == vin) it.copy(tripRecordBusy = false) else it
                }
                _effects.emit(HomeEffect.Message("行程控制设置失败：$reason"))
            }
        }
    }

    /** 按车辆定位拉当天天气；失败保持旧数据，不影响车况展示。 */
    private fun loadWeather(overview: VehicleOverview?) {
        val lat = overview?.latitude ?: return
        val lon = overview?.longitude ?: return
        viewModelScope.launch {
            val weather = weatherRepository.load(lat, lon) ?: return@launch
            _uiState.update { it.copy(weather = weather) }
        }
    }

    /** 指令成功后先本地切换状态，避免界面继续显示旧车况（车况接口有延迟）。 */
    private fun HomeData.withControlState(action: ControlAction): HomeData = when (action) {
        ControlAction.LOCK -> copy(overview = overview.copy(doorLocked = true))
        ControlAction.UNLOCK -> copy(overview = overview.copy(doorLocked = false))
        ControlAction.WINDOW_CLOSE -> copy(overview = overview.copy(windowsClosed = true))
        ControlAction.WINDOW_OPEN -> copy(overview = overview.copy(windowsClosed = false))
        ControlAction.TAILGATE_OPEN -> copy(overview = overview.copy(tailgateClosed = false))
        ControlAction.TAILGATE_CLOSE -> copy(overview = overview.copy(tailgateClosed = true))
        ControlAction.AIR_ON -> copy(overview = overview.copy(airOn = true))
        ControlAction.AIR_OFF -> copy(overview = overview.copy(airOn = false))
        ControlAction.SEAT_HEAT -> copy(overview = overview.copy(seatHeatLevel = 1, seatAiryLevel = 0))
        ControlAction.SEAT_HEAT_OFF -> copy(overview = overview.copy(seatHeatLevel = 0))
        ControlAction.SEAT_AIRY -> copy(overview = overview.copy(seatAiryLevel = 1, seatHeatLevel = 0))
        ControlAction.SEAT_AIRY_OFF -> copy(overview = overview.copy(seatAiryLevel = 0))
        ControlAction.SUNROOF_OPEN -> copy(overview = overview.copy(sunroofOpen = true))
        ControlAction.SUNROOF_CLOSE -> copy(overview = overview.copy(sunroofOpen = false))
        ControlAction.SENTINEL_ON -> copy(overview = overview.copy(sentinelOn = true))
        ControlAction.SENTINEL_OFF -> copy(overview = overview.copy(sentinelOn = false))
        else -> this
    }

    /**
     * 车况接口对新字段可能还没回传（或平台不给），刷新时仅用旧值补 null；
     * 刚下发过指令的一段时间内以本地状态为准，避免车况滞后把界面“弹回”旧值。
     */
    private fun mergeOverview(
        fresh: VehicleOverview,
        previous: VehicleOverview?,
        preferLocal: Boolean
    ): VehicleOverview {
        if (previous == null) return fresh
        fun keep(freshValue: Boolean?, localValue: Boolean?): Boolean? =
            if (preferLocal) localValue ?: freshValue else freshValue ?: localValue

        return fresh.copy(
            airOn = keep(fresh.airOn, previous.airOn),
            airTargetTemp = if (preferLocal) previous.airTargetTemp ?: fresh.airTargetTemp
            else fresh.airTargetTemp ?: previous.airTargetTemp,
            seatHeatLevel = if (preferLocal) previous.seatHeatLevel ?: fresh.seatHeatLevel
            else fresh.seatHeatLevel ?: previous.seatHeatLevel,
            seatAiryLevel = if (preferLocal) previous.seatAiryLevel ?: fresh.seatAiryLevel
            else fresh.seatAiryLevel ?: previous.seatAiryLevel,
            sunroofOpen = keep(fresh.sunroofOpen, previous.sunroofOpen),
            sentinelOn = keep(fresh.sentinelOn, previous.sentinelOn),
            windowsClosed = keep(fresh.windowsClosed, previous.windowsClosed),
            tailgateClosed = keep(fresh.tailgateClosed, previous.tailgateClosed),
            doorLocked = keep(fresh.doorLocked, previous.doorLocked)
        )
    }

    private fun executeControl(action: ControlAction, vin: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val result = repository.control(action, vin)
                val current = _uiState.value
                val updatedHome = if (result.status == "success") {
                    lastControlAt = System.currentTimeMillis()
                    current.homeData?.withControlState(action)
                } else {
                    current.homeData
                }
                val logged = log(action.label, result.status, result.detail, result.ticket)
                _uiState.update {
                    it.copy(
                        commandResult = result,
                        homeData = updatedHome,
                        isLoading = false,
                        commandLog = logged, commandLogRead = false
                    )
                }
                _effects.emit(HomeEffect.Message("${action.label}：${result.statusLabel}"))
            } catch (e: Exception) {
                val reason = VehicleRepository.friendlyError(e)
                val logged = log(action.label, "failed", reason)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = "${action.label}失败：$reason",
                        commandLog = logged, commandLogRead = false
                    )
                }
                _effects.emit(HomeEffect.Message("${action.label}失败：$reason"))
            }
        }
    }

    /** 记录一条车控操作，返回最新列表供界面直接刷新。 */
    private fun log(
        action: String,
        status: String,
        detail: String = "",
        ticket: String = ""
    ): List<CommandLogEntry> =
        logStore.append(CommandLogEntry(System.currentTimeMillis(), action, status, detail, ticket))

    companion object {
        /** 指令成功后 2 分钟内刷新，以本地状态为准（车况接口存在延迟）。 */
        private const val LOCAL_STATE_GRACE_MS = 120_000L

        fun factory(context: Context, session: AuthSession): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    HomeViewModel(
                        VehicleRepository.create(context, session),
                        CommandLogStore(context),
                        VehicleNameStore(context),
                        WeatherRepository(context),
                        RangeModeStore(context),
                        TravelReservationStore(context)
                    ) as T
            }
    }
}
