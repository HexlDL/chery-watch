package com.hexl.chery.watch.ui.home

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.amap.api.maps.AMap
import com.amap.api.maps.AmapLogoHelper
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.MapsInitializer
import com.amap.api.maps.TextureMapView
import com.amap.api.maps.model.BitmapDescriptor
import com.amap.api.maps.model.BitmapDescriptorFactory
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.MarkerOptions
import kotlinx.coroutines.delay

/**
 * 当前车辆位置地图：高德底图上用圆点标出车辆坐标，支持拖动与双指缩放。
 * 初始化异常或超时回调 [onFailed]，由外层回退为坐标文本展示。
 */
@Composable
internal fun VehicleLocationMap(
    lat: Double,
    lon: Double,
    accentColor: Int,
    modifier: Modifier = Modifier,
    onFailed: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val dark = isSystemInDarkTheme()
    val latestOnFailed by rememberUpdatedState(onFailed)
    val latestLat by rememberUpdatedState(lat)
    val latestLon by rememberUpdatedState(lon)
    val latestAccent by rememberUpdatedState(accentColor)
    val latestDark by rememberUpdatedState(dark)
    val mapViewRef = remember { mutableStateOf<TextureMapView?>(null) }
    val mapRef = remember { mutableStateOf<AMap?>(null) }
    var mapReady by remember { mutableStateOf(false) }
    val disposed = remember { java.util.concurrent.atomic.AtomicBoolean(false) }

    LaunchedEffect(mapReady) {
        if (!mapReady) {
            delay(LOAD_TIMEOUT_MS)
            if (!mapReady && !disposed.get()) latestOnFailed()
        }
    }

    // 刷新定位后坐标变化时，更新标记并重新居中。
    LaunchedEffect(mapReady, lat, lon) {
        if (!mapReady) return@LaunchedEffect
        val aMap = mapRef.value ?: return@LaunchedEffect
        val density = context.resources.displayMetrics.density
        runCatching {
            applyLocation(aMap, lat, lon, latestAccent, density)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val mapView = mapViewRef.value ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_DESTROY -> {
                    mapRef.value = null
                    mapViewRef.value = null
                    mapView.onDestroy()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            disposed.set(true)
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapRef.value = null
            mapViewRef.value?.let {
                mapViewRef.value = null
                runCatching { it.onDestroy() }
            }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            try {
                MapsInitializer.updatePrivacyShow(ctx.applicationContext, true, true)
                MapsInitializer.updatePrivacyAgree(ctx.applicationContext, true)

                val mapView = TextureMapView(ctx)
                mapView.onCreate(Bundle())
                mapViewRef.value = mapView
                if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    mapView.onResume()
                }
                setupVehicleMap(
                    mapView = mapView,
                    lat = latestLat,
                    lon = latestLon,
                    accentColor = latestAccent,
                    dark = latestDark,
                    onReady = { aMap ->
                        mapRef.value = aMap
                        mapReady = true
                    },
                    onError = { latestOnFailed() }
                )
                mapView
            } catch (t: Throwable) {
                Handler(Looper.getMainLooper()).post { latestOnFailed() }
                FrameLayout(ctx).apply { visibility = View.GONE }
            }
        }
    )
}

private fun setupVehicleMap(
    mapView: TextureMapView,
    lat: Double,
    lon: Double,
    accentColor: Int,
    dark: Boolean,
    onReady: (AMap) -> Unit,
    onError: () -> Unit
) {
    try {
        val aMap = mapView.map
        val density = mapView.context.resources.displayMetrics.density
        aMap.mapType = if (dark) AMap.MAP_TYPE_NIGHT else AMap.MAP_TYPE_NORMAL
        AmapLogoHelper.hideLogo(aMap.uiSettings)
        aMap.uiSettings.apply {
            setZoomControlsEnabled(false)
            setScaleControlsEnabled(false)
            setCompassEnabled(false)
            setMyLocationButtonEnabled(false)
            setTiltGesturesEnabled(false)
            setRotateGesturesEnabled(false)
            setScrollGesturesEnabled(true)
            setZoomGesturesEnabled(true)
        }
        applyLocation(aMap, lat, lon, accentColor, density)
        aMap.setOnMapLoadedListener {
            applyLocation(aMap, lat, lon, accentColor, density)
            onReady(aMap)
        }
    } catch (t: Throwable) {
        onError()
    }
}

private fun applyLocation(
    aMap: AMap,
    lat: Double,
    lon: Double,
    accentColor: Int,
    density: Float
) {
    if (!lat.isFinite() || !lon.isFinite()) return
    val point = LatLng(lat, lon)
    aMap.clear()
    val radiusPx = (9f * density).toInt().coerceAtLeast(24)
    val icon = vehicleMarker(radiusPx, accentColor)
    aMap.addMarker(
        MarkerOptions()
            .position(point)
            .icon(icon)
            .anchor(0.5f, 0.5f)
            .zIndex(10f)
    )
    aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(point, 16f))
}

private fun vehicleMarker(radiusPx: Int, fillColor: Int): BitmapDescriptor {
    val size = radiusPx * 2
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val center = radiusPx.toFloat()
    val border = (radiusPx / 4f).coerceAtLeast(3f)
    paint.style = Paint.Style.FILL
    paint.color = 0xFFFFFFFF.toInt()
    canvas.drawCircle(center, center, center, paint)
    paint.color = fillColor
    canvas.drawCircle(center, center, (center - border).coerceAtLeast(1f), paint)
    paint.color = 0xFFFFFFFF.toInt()
    canvas.drawCircle(center, center, center * 0.28f, paint)
    return BitmapDescriptorFactory.fromBitmap(bitmap)
}

private const val LOAD_TIMEOUT_MS = 12_000L
