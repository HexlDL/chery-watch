package com.hexl.chery.watch.presentation

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.hexl.chery.watch.BuildConfig
import com.hexl.chery.watch.data.CommandOutcome
import com.hexl.chery.watch.data.DemoWatchGateway
import com.hexl.chery.watch.data.SessionPayload
import com.hexl.chery.watch.data.WatchAction
import com.hexl.chery.watch.data.WatchCacheStore
import com.hexl.chery.watch.data.WatchDemoPrefs
import com.hexl.chery.watch.data.WatchGateway
import com.hexl.chery.watch.data.WatchGatewayImpl
import com.hexl.chery.watch.data.WatchOverview
import com.hexl.chery.watch.data.WatchSession
import com.hexl.chery.watch.data.WatchSessionStore
import com.hexl.chery.watch.data.WatchText
import com.hexl.chery.watch.data.WatchVehicle
import com.hexl.chery.watch.data.WearSessionSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class WatchStage { BOOT, ONBOARDING, LOADING, READY, EMPTY, ERROR }

sealed interface WatchSheet {
    data object None : WatchSheet
    data object Air : WatchSheet
    data class Confirm(val action: WatchAction) : WatchSheet
}

enum class BannerKind { SUCCESS, INFO, WARN, ERROR }

data class WatchBanner(val id: Long, val text: String, val kind: BannerKind)

data class WatchUiState(
    val stage: WatchStage = WatchStage.BOOT,
    val sessionPresent: Boolean = false,
    val vehicle: WatchVehicle? = null,
    val overview: WatchOverview? = null,
    /** 正在展示的是缓存/上次车况（本次刷新尚未成功）。 */
    val stale: Boolean = false,
    val refreshing: Boolean = false,
    val sheet: WatchSheet = WatchSheet.None,
    val airDraftTemp: Int = 25,
    val busy: Boolean = false,
    val banner: WatchBanner? = null,
    val errorMessage: String? = null,
    val authExpired: Boolean = false,
    val syncBusy: Boolean = false,
    val syncHint: String? = null,
    val lastUpdatedAt: Long = 0L,
    /** 当前展示的是本地演示数据（仅 debug 构建可切换）。 */
    val demoMode: Boolean = false
)

/**
 * 手表端唯一的状态机：会话同步 → 车况加载 → 两个主页面 + 三个动作页（空调/确认/结果提示）。
 * 不包含行程、胎压、天气、座椅、天窗、哨兵、指令记录等手机端功能。
 */
class WatchViewModel(
    application: Application,
    demoMode: Boolean
) : AndroidViewModel(application) {

    private val appContext: Context = application.applicationContext
    private val store = WatchSessionStore(appContext)
    private val cache = WatchCacheStore(appContext)
    private val sync = WearSessionSync(appContext)
    private val demoPrefs = WatchDemoPrefs(appContext)
    private val realGateway = WatchGatewayImpl(appContext, store)
    private var demoGateway: WatchGateway = DemoWatchGateway()

    /** 仅 debug 构建允许演示模式，开启后会持久化，重启应用仍保持。 */
    private var demoMode: Boolean = demoMode && BuildConfig.DEBUG
    private val gateway: WatchGateway get() = if (demoMode) demoGateway else realGateway

    private var session: WatchSession? = null
    private var syncStarted = false
    private var loadGeneration = 0
    private var refreshJob: Job? = null
    private var bannerJob: Job? = null
    private var bannerSeq = 0L
    private var lastControlAt = 0L
    private var lastRefreshAttemptAt = 0L
    private var lastRefreshFailed = false

    private val _uiState = kotlinx.coroutines.flow.MutableStateFlow(WatchUiState())
    val uiState: kotlinx.coroutines.flow.StateFlow<WatchUiState> = _uiState

    init {
        demoPrefs.enabled = demoMode
        if (demoMode) startDemo() else startReal()
    }

    /** 应用内演示开关：切换后立即换成模拟车况或恢复手机同步的真实会话。 */
    fun setDemoMode(enabled: Boolean) {
        if (!BuildConfig.DEBUG) return
        if (_uiState.value.busy || enabled == demoMode) return
        demoMode = enabled
        demoPrefs.enabled = enabled
        refreshJob?.cancel()
        bannerJob?.cancel()
        loadGeneration++
        session = null
        realGateway.reset()
        demoGateway = DemoWatchGateway()
        _uiState.value = WatchUiState(demoMode = enabled)
        if (enabled) startDemo() else startReal()
    }

    private fun startDemo() {
        session = DemoWatchGateway.SESSION
        viewModelScope.launch {
            _uiState.value = WatchUiState(
                stage = WatchStage.READY,
                sessionPresent = true,
                refreshing = true,
                demoMode = true,
                vehicle = WatchVehicle("LDEMO000000000001", "我的爱车", "辽A·D12345")
            )
            refresh(manual = false)
        }
    }

    private fun startReal() {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { store.currentSession() }
            if (saved != null) {
                session = saved
                loadForCurrentSession()
            } else {
                _uiState.value = WatchUiState(stage = WatchStage.ONBOARDING)
            }

            // 持续监听手机推送的会话（登录 / 刷新令牌 / 退出），只订阅一次。
            if (!syncStarted) {
                syncStarted = true
                launch {
                    sync.sessionFlow().collect { payload -> handlePayload(payload) }
                }
            }

            // 冷启动主动读一次 Data Layer，手机可能在手表 App 安装前就已同步。
            val pulled = sync.pullLatest()
            if (pulled != null) {
                handlePayload(pulled)
            } else if (session == null) {
                val sent = sync.requestFromPhone()
                if (!sent) {
                    _uiState.value = _uiState.value.copy(
                        syncHint = "未检测到已配对的手机，请确认手表与手机已通过手表 App 配对"
                    )
                }
            }
        }
    }

    private fun handlePayload(payload: SessionPayload) {
        viewModelScope.launch {
            if (demoMode) {
                // 演示期间只把真实会话落盘，退出演示后可直接恢复，不打断当前界面。
                withContext(Dispatchers.IO) {
                    when (payload) {
                        SessionPayload.LoggedOut -> {
                            store.clearSession()
                            store.lastSyncedAt = System.currentTimeMillis()
                            cache.clear()
                        }

                        is SessionPayload.LoggedIn -> {
                            store.saveSession(payload.session)
                            store.lastSyncedAt = payload.updatedAt.coerceAtLeast(System.currentTimeMillis())
                        }
                    }
                }
                return@launch
            }
            when (payload) {
                SessionPayload.LoggedOut -> {
                    withContext(Dispatchers.IO) {
                        store.clearSession()
                        store.lastSyncedAt = System.currentTimeMillis()
                        cache.clear()
                    }
                    loadGeneration++
                    refreshJob?.cancel()
                    session = null
                    gateway.reset()
                    _uiState.value = WatchUiState(stage = WatchStage.ONBOARDING)
                }

                is SessionPayload.LoggedIn -> {
                    val localSyncedAt = withContext(Dispatchers.IO) { store.lastSyncedAt }
                    val current = session
                    // 手机写的是旧会话（手表已自行刷新过令牌）时不回退。
                    if (current != null && payload.updatedAt in 1..localSyncedAt) return@launch
                    val same = current != null &&
                        current.accessToken == payload.session.accessToken &&
                        current.appJson == payload.session.appJson &&
                        current.sdkJson == payload.session.sdkJson
                    withContext(Dispatchers.IO) {
                        store.saveSession(payload.session)
                        store.lastSyncedAt = payload.updatedAt.coerceAtLeast(System.currentTimeMillis())
                    }
                    if (same && _uiState.value.stage == WatchStage.READY) {
                        _uiState.value = _uiState.value.copy(
                            sessionPresent = true,
                            syncBusy = false,
                            syncHint = null
                        )
                        return@launch
                    }
                    session = payload.session
                    gateway.reset()
                    _uiState.value = _uiState.value.copy(
                        sessionPresent = true,
                        syncBusy = false,
                        syncHint = null
                    )
                    loadForCurrentSession()
                }
            }
        }
    }

    private suspend fun loadForCurrentSession() {
        loadGeneration++
        val generation = loadGeneration
        refreshJob?.cancel()
        val cached = withContext(Dispatchers.IO) { cache.load() }
        if (generation != loadGeneration) return
        if (cached != null) {
            _uiState.value = WatchUiState(
                stage = WatchStage.READY,
                sessionPresent = true,
                vehicle = cached.vehicle,
                overview = cached.overview,
                stale = true,
                refreshing = true,
                lastUpdatedAt = cached.savedAt
            )
        } else {
            _uiState.value = WatchUiState(
                stage = WatchStage.LOADING,
                sessionPresent = true,
                refreshing = true
            )
        }
        refresh(manual = false)
    }

    /** 下拉/进入前台/操作后的车况刷新。失败时保留旧数据并标记“上次车况”。 */
    fun refresh(manual: Boolean = false) {
        val active = session ?: return
        if (demoMode && active.accessToken == "demo" && _uiState.value.stage == WatchStage.READY && manual) {
            viewModelScope.launch {
                _uiState.value = _uiState.value.copy(refreshing = true)
                delay(450)
                val current = _uiState.value
                gateway.overview(active, current.vehicle?.vin.orEmpty())
                _uiState.value = _uiState.value.copy(refreshing = false, stale = false, lastUpdatedAt = System.currentTimeMillis())
                showBanner("车况已更新", BannerKind.INFO)
            }
            return
        }
        if (_uiState.value.busy) return
        refreshJob?.cancel()
        val generation = loadGeneration
        lastRefreshAttemptAt = System.currentTimeMillis()
        refreshJob = viewModelScope.launch {
            val stateBefore = _uiState.value
            if (stateBefore.stage != WatchStage.READY) {
                _uiState.value = stateBefore.copy(stage = WatchStage.LOADING, refreshing = true, errorMessage = null)
            } else {
                _uiState.value = stateBefore.copy(refreshing = true, errorMessage = null)
            }
            try {
                val vehicles = gateway.vehicles(active)
                if (generation != loadGeneration) return@launch
                if (vehicles.isEmpty()) {
                    lastRefreshFailed = false
                    _uiState.value = _uiState.value.copy(
                        stage = WatchStage.EMPTY,
                        refreshing = false,
                        vehicle = null,
                        overview = null,
                        stale = false,
                        errorMessage = null
                    )
                    return@launch
                }
                val vehicle = vehicles.firstOrNull { it.vin == _uiState.value.vehicle?.vin } ?: vehicles.first()
                val fresh = gateway.overview(active, vehicle.vin)
                if (generation != loadGeneration) return@launch
                val previous = _uiState.value.overview?.takeIf { _uiState.value.vehicle?.vin == vehicle.vin }
                val merged = mergeOverview(
                    fresh = fresh,
                    previous = previous,
                    preferLocal = System.currentTimeMillis() - lastControlAt < LOCAL_STATE_GRACE_MS
                )
                val now = System.currentTimeMillis()
                if (!demoMode) withContext(Dispatchers.IO) { cache.save(vehicle, merged, now) }
                lastRefreshFailed = false
                _uiState.value = _uiState.value.copy(
                    stage = WatchStage.READY,
                    sessionPresent = true,
                    vehicle = vehicle,
                    overview = merged,
                    stale = false,
                    refreshing = false,
                    errorMessage = null,
                    authExpired = false,
                    lastUpdatedAt = now
                )
                if (manual) showBanner("车况已更新", BannerKind.INFO)
            } catch (e: Exception) {
                if (generation != loadGeneration) return@launch
                val message = WatchGatewayImpl.friendlyError(e)
                val authExpired = message.contains("登录已失效")
                lastRefreshFailed = true
                val current = _uiState.value
                if (current.overview != null) {
                    _uiState.value = current.copy(
                        refreshing = false,
                        stale = true,
                        errorMessage = message,
                        authExpired = authExpired
                    )
                    if (manual) showBanner(message, BannerKind.ERROR)
                } else {
                    _uiState.value = current.copy(
                        stage = if (current.stage == WatchStage.EMPTY) WatchStage.EMPTY else WatchStage.ERROR,
                        refreshing = false,
                        errorMessage = message,
                        authExpired = authExpired
                    )
                }
            }
        }
    }

    /** 回到前台时按需静默刷新，避免频繁打接口。 */
    fun onForeground() {
        if (demoMode) return
        val state = _uiState.value
        if (state.stage != WatchStage.READY || state.sessionPresent.not()) return
        val elapsed = System.currentTimeMillis() - lastRefreshAttemptAt
        if (elapsed >= FOREGROUND_REFRESH_INTERVAL_MS || lastRefreshFailed) refresh(manual = false)
    }

    fun retryLoad() {
        if (_uiState.value.sessionPresent && !_uiState.value.authExpired) {
            refresh(manual = false)
        } else {
            retrySync()
        }
    }

    /** 手表没有会话（或令牌失效）时请手机重新推送会话。 */
    fun retrySync() {
        if (demoMode) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(syncBusy = true, syncHint = null)
            val sent = sync.requestFromPhone()
            if (!sent) {
                _uiState.value = _uiState.value.copy(
                    syncBusy = false,
                    syncHint = "未检测到已配对的手机，请确认手表已与手机连接"
                )
                return@launch
            }
            delay(SYNC_WAIT_MS)
            if (session == null) {
                _uiState.value = _uiState.value.copy(
                    syncBusy = false,
                    syncHint = "已向手机发出同步请求，请打开手机 App 并靠近手表"
                )
            } else {
                _uiState.value = _uiState.value.copy(syncBusy = false)
            }
        }
    }

    fun openAir() {
        val state = _uiState.value
        if (state.busy || state.overview == null) return
        _uiState.value = state.copy(
            sheet = WatchSheet.Air,
            airDraftTemp = (state.overview.airTempInt ?: DEFAULT_AIR_TEMP).coerceIn(16, 32)
        )
    }

    fun changeAirTemp(delta: Int) {
        val state = _uiState.value
        if (state.busy || state.sheet != WatchSheet.Air) return
        _uiState.value = state.copy(airDraftTemp = (state.airDraftTemp + delta).coerceIn(16, 32))
    }

    /** 已开启且调过温度时，次级入口：不按新温度下发，直接关闭空调。 */
    fun turnOffAirDirect() {
        val state = _uiState.value
        if (state.busy || state.sheet != WatchSheet.Air) return
        val current = state.overview?.airTempInt ?: DEFAULT_AIR_TEMP
        _uiState.value = state.copy(airDraftTemp = current)
        submitAir()
    }

    fun submitAir() {
        val state = _uiState.value
        val active = session ?: return
        val vehicle = state.vehicle ?: return
        if (state.busy || state.sheet != WatchSheet.Air) return
        val draft = state.airDraftTemp
        val before = state.overview
        val turnOn = WatchText.airShouldTurnOn(before, draft)
        val successText = WatchText.airSuccessText(before, draft)
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(busy = true)
            try {
                val outcome = gateway.controlAir(active, vehicle.vin, turnOn, draft)
                if (outcome.succeeded) {
                    lastControlAt = System.currentTimeMillis()
                    val updated = before?.copy(
                        airOn = turnOn,
                        airTargetTemp = if (turnOn) draft.toDouble() else before.airTargetTemp
                    )
                    persistState(vehicle, updated)
                    _uiState.value = _uiState.value.copy(
                        busy = false,
                        sheet = WatchSheet.None,
                        overview = updated,
                        stale = false
                    )
                    showBanner(successText, BannerKind.SUCCESS)
                } else {
                    _uiState.value = _uiState.value.copy(busy = false)
                    showOutcomeFailure("空调", outcome)
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(busy = false)
                showBanner(WatchGatewayImpl.friendlyError(e), BannerKind.ERROR)
            }
        }
    }

    /** 车控按钮入口：需要确认的动作先进入确认页，其余直接下发。 */
    fun requestAction(action: WatchAction) {
        val state = _uiState.value
        if (state.busy || state.overview == null) return
        if (action.requiresConfirm) {
            _uiState.value = state.copy(sheet = WatchSheet.Confirm(action))
        } else {
            execute(action)
        }
    }

    fun confirmPending() {
        val action = (_uiState.value.sheet as? WatchSheet.Confirm)?.action ?: return
        execute(action)
    }

    fun cancelSheet() {
        if (_uiState.value.busy) return
        _uiState.value = _uiState.value.copy(sheet = WatchSheet.None)
    }

    private fun execute(action: WatchAction) {
        val state = _uiState.value
        val active = session ?: return
        val vehicle = state.vehicle ?: return
        if (state.busy) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(busy = true)
            try {
                val outcome = gateway.control(active, vehicle.vin, action)
                if (outcome.succeeded) {
                    lastControlAt = System.currentTimeMillis()
                    val updated = state.overview?.withAction(action)
                    persistState(vehicle, updated)
                    _uiState.value = _uiState.value.copy(
                        busy = false,
                        sheet = WatchSheet.None,
                        overview = updated,
                        stale = false
                    )
                    showBanner(action.successText, BannerKind.SUCCESS)
                } else {
                    _uiState.value = _uiState.value.copy(busy = false)
                    showOutcomeFailure(action.label, outcome)
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(busy = false)
                showBanner(WatchGatewayImpl.friendlyError(e), BannerKind.ERROR)
            }
        }
    }

    fun dismissBanner() {
        bannerJob?.cancel()
        _uiState.value = _uiState.value.copy(banner = null)
    }

    private fun showOutcomeFailure(label: String, outcome: CommandOutcome) {
        if (outcome.uncertain) {
            showBanner(outcome.detail.ifBlank { "指令未确认，请核对车况" }, BannerKind.WARN)
        } else {
            val detail = outcome.detail.takeIf { it.isNotBlank() }?.let { "：$it" }.orEmpty()
            showBanner("$label${outcome.statusLabel}$detail", BannerKind.ERROR)
        }
    }

    private fun showBanner(text: String, kind: BannerKind) {
        bannerJob?.cancel()
        val id = ++bannerSeq
        _uiState.value = _uiState.value.copy(banner = WatchBanner(id, text, kind))
        bannerJob = viewModelScope.launch {
            delay(if (kind == BannerKind.SUCCESS || kind == BannerKind.INFO) 2200L else 4200L)
            if (_uiState.value.banner?.id == id) {
                _uiState.value = _uiState.value.copy(banner = null)
            }
        }
    }

    private suspend fun persistState(vehicle: WatchVehicle, overview: WatchOverview?) {
        if (overview == null || demoMode) return
        withContext(Dispatchers.IO) { cache.save(vehicle, overview) }
    }

    private fun WatchOverview.withAction(action: WatchAction): WatchOverview = when (action) {
        WatchAction.LOCK -> copy(doorLocked = true)
        WatchAction.UNLOCK -> copy(doorLocked = false)
        WatchAction.TAILGATE_OPEN -> copy(tailgateClosed = false)
        WatchAction.TAILGATE_CLOSE -> copy(tailgateClosed = true)
        WatchAction.WINDOW_CLOSE -> copy(windowsClosed = true)
        WatchAction.WINDOW_OPEN -> copy(windowsClosed = false)
        WatchAction.FLASH_HORN -> this
    }

    /**
     * 刚下发过指令的一段时间内以本地状态为准（车况接口有延迟），
     * 电量/续航始终取最新车况。未知字段保留旧值，避免刷新把界面弹回“未知”。
     */
    private fun mergeOverview(
        fresh: WatchOverview,
        previous: WatchOverview?,
        preferLocal: Boolean
    ): WatchOverview {
        if (previous == null) return fresh
        fun keep(freshValue: Boolean?, localValue: Boolean?): Boolean? =
            if (preferLocal) localValue ?: freshValue else freshValue ?: localValue

        val airTemp = if (preferLocal) previous.airTargetTemp ?: fresh.airTargetTemp
        else fresh.airTargetTemp ?: previous.airTargetTemp
        return fresh.copy(
            airOn = keep(fresh.airOn, previous.airOn),
            airTargetTemp = airTemp,
            tailgateClosed = keep(fresh.tailgateClosed, previous.tailgateClosed),
            doorLocked = keep(fresh.doorLocked, previous.doorLocked),
            windowsClosed = keep(fresh.windowsClosed, previous.windowsClosed),
            online = fresh.online ?: previous.online
        )
    }

    override fun onCleared() {
        refreshJob?.cancel()
        bannerJob?.cancel()
        super.onCleared()
    }

    companion object {
        private const val DEFAULT_AIR_TEMP = 25
        private const val LOCAL_STATE_GRACE_MS = 120_000L
        private const val FOREGROUND_REFRESH_INTERVAL_MS = 20_000L
        private const val SYNC_WAIT_MS = 2_600L
        private const val TAG = "WatchViewModel"

        fun factory(application: Application, demoMode: Boolean): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    Log.d(TAG, "create demo=$demoMode debug=${BuildConfig.DEBUG}")
                    return WatchViewModel(application, demoMode && BuildConfig.DEBUG) as T
                }
            }
    }
}
