package com.hexl.chery.watch.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** 行程页根内容：只保留行程，不再有车辆 / 控制顶部标签。 */
@Composable
fun MainContent(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Box(modifier = modifier.fillMaxSize().background(TripPageBg)) {
        when {
            state.isLoading && state.trips.days.isEmpty() && state.trips.segments.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = TripAccentText, strokeWidth = 2.dp)
                }
            }

            state.tripDetail == null && state.error != null &&
                state.trips.days.isEmpty() && state.trips.segments.isEmpty() -> {
                TripErrorState(
                    message = state.error ?: "加载失败",
                    onRetry = { viewModel.onEvent(MainEvent.Refresh) }
                )
            }

            else -> TripsTab(state, viewModel::onEvent)
        }
    }
}

@Composable
private fun TripErrorState(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(TripAccentSoft),
            contentAlignment = Alignment.Center
        ) {
            Text("!", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = TripAccentText)
        }
        Spacer(Modifier.height(14.dp))
        Text("行程加载失败", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TripTitle)
        Spacer(Modifier.height(6.dp))
        Text(
            message,
            fontSize = 12.sp,
            color = TripSub,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(TripAccent)
                .clickable(onClick = onRetry)
                .padding(horizontal = 26.dp, vertical = 11.dp)
        ) {
            Text("重新加载", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White)
        }
    }
}
