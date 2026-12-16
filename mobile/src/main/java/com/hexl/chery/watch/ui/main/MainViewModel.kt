package com.hexl.chery.watch.ui.main

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.hexl.chery.watch.data.AuthSession
import com.hexl.chery.watch.data.TripSegment
import com.hexl.chery.watch.data.TripsData
import com.hexl.chery.watch.data.VehicleOverview
import com.hexl.chery.watch.data.VehicleRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MainUiState(
    val trips: TripsData = TripsData(),
    val tripsLoading: Boolean = false,
    val tripsError: String? = null,
    /** 正在查看的行程详情分段；null 表示停留在行程列表。 */
    val tripDetail: TripSegment? = null,
    /** 最近一次车况快照，用于估算行程耗电比例与耗电量。 */
    val overview: VehicleOverview? = null,
    val isLoading: Boolean = false,
    val error: String? = null
)

sealed interface MainEvent {
    data class TripDateSelected(val date: String) : MainEvent
    data object TripsRefresh : MainEvent
    data class TripDetailOpened(val segment: TripSegment) : MainEvent
    data object TripDetailClosed : MainEvent
    data object Refresh : MainEvent
}

class MainViewModel(private val repository: VehicleRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var selectedVin: String? = null

    init {
        refresh()
    }

    fun onEvent(event: MainEvent) {
        when (event) {
            is MainEvent.TripDateSelected -> {
                // 换日期时退出详情页，避免看到的是上一天的分段。
                _uiState.update { it.copy(tripDetail = null) }
                selectedVin?.let { loadTrips(it, event.date) }
            }

            is MainEvent.TripDetailOpened -> _uiState.update { it.copy(tripDetail = event.segment) }

            MainEvent.TripDetailClosed -> _uiState.update { it.copy(tripDetail = null) }

            MainEvent.TripsRefresh -> {
                val vin = selectedVin
                if (vin != null) {
                    loadOverview(vin)
                    loadTrips(vin, _uiState.value.trips.selectedDate.takeIf { it.isNotEmpty() })
                } else {
                    refresh()
                }
            }

            MainEvent.Refresh -> refresh()
        }
    }

    private fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val list = repository.vehicles()
                val vin = selectedVin?.takeIf { selected -> list.any { it.vin == selected } }
                    ?: list.firstOrNull()?.vin
                selectedVin = vin
                if (vin != null) {
                    loadOverview(vin)
                    loadTrips(vin, _uiState.value.trips.selectedDate.takeIf { it.isNotEmpty() })
                } else {
                    _uiState.update { it.copy(trips = TripsData(), error = "账号下没有绑定车辆") }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = VehicleRepository.friendlyError(e)) }
            } finally {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    /** 单独刷新车况，用于耗电估算；失败保留上次值，不影响行程展示。 */
    private fun loadOverview(vin: String) {
        viewModelScope.launch {
            runCatching { repository.homeData(vin).overview }
                .onSuccess { overview ->
                    _uiState.update { it.copy(overview = overview) }
                }
        }
    }

    private fun loadTrips(vin: String, day: String? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(tripsLoading = true, tripsError = null) }
            try {
                val data = repository.trips(vin, day)
                _uiState.update {
                    it.copy(trips = data, tripsLoading = false, tripsError = data.error)
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(tripsLoading = false, tripsError = VehicleRepository.friendlyError(e))
                }
            }
        }
    }

    companion object {
        fun factory(context: Context, session: AuthSession): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    MainViewModel(VehicleRepository.create(context, session)) as T
            }
    }
}
