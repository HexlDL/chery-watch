package com.hexl.chery.watch.ui.home

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewTreeObserver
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
import com.amap.api.maps2d.AMap
import com.amap.api.maps2d.CameraUpdateFactory
import com.amap.api.maps2d.MapView
import com.amap.api.maps2d.model.BitmapDescriptor
import com.amap.api.maps2d.model.BitmapDescriptorFactory
import com.amap.api.maps2d.model.LatLng
import com.amap.api.maps2d.model.MarkerOptions
import com.hexl.chery.watch.ui.map.amapColor
import com.hexl.chery.watch.ui.map.applyAmapMapTheme
import kotlinx.coroutines.delay

/**
 * 当前车辆位置地图（高德 2D SDK）：用圆点标出车辆坐标，支持拖动与双指缩放。
 * 深色模式下跟随系统主题切换为暗色地图并同步调整标记颜色（见 AmapTheme.kt）。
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
    val mapViewRef = remember { mutableStateOf<MapView?>(null) }
    val mapRef = remember { mutableStateOf<AMap?>(null) }
    val watermarkHiderRef = remember { mutableStateOf<ViewTreeObserver.OnPreDrawListener?>(null) }
    var mapReady by remember { mutableStateOf(false) }
    val disposed = remember { java.util.concurrent.atomic.AtomicBoolean(false) }

    LaunchedEffect(mapReady) {
        if (!mapReady) {
            delay(LOAD_TIMEOUT_MS)
            if (!mapReady && !disposed.get()) latestOnFailed()
        }
    }

    // 刷新定位后坐标变化、或系统深浅模式切换时，更新标记颜色并重新居中。
    LaunchedEffect(mapReady, lat, lon, accentColor, dark) {
        if (!mapReady) return@LaunchedEffect
        val aMap = mapRef.value ?: return@LaunchedEffect
        val density = context.resources.displayMetrics.density
        runCatching {
            applyLocation(aMap, lat, lon, latestAccent, density, dark)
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
                watermarkHiderRef.value?.let { hider ->
                    runCatching { it.viewTreeObserver.removeOnPreDrawListener(hider) }
                }
                watermarkHiderRef.value = null
                mapViewRef.value = null
                runCatching { it.onDestroy() }
            }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            try {
                val mapView = MapView(ctx)
                mapView.onCreate(Bundle())
                mapViewRef.value = mapView
                watermarkHiderRef.value = attachWatermarkHider(mapView)
                applyAmapMapTheme(mapView, dark)
                if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    mapView.onResume()
                }
                setupVehicleMap(
                    mapView = mapView,
                    lat = latestLat,
                    lon = latestLon,
                    accentColor = latestAccent,
                    dark = dark,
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
        },
        update = { mapView ->
            applyAmapMapTheme(mapView, dark)
        }
    )
}

private fun setupVehicleMap(
    mapView: MapView,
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
        aMap.mapType = AMap.MAP_TYPE_NORMAL
        aMap.uiSettings.apply {
            setZoomControlsEnabled(false)
            setScaleControlsEnabled(false)
            setCompassEnabled(false)
            setMyLocationButtonEnabled(false)
            setScrollGesturesEnabled(true)
            setZoomGesturesEnabled(true)
        }
        applyLocation(aMap, lat, lon, accentColor, density, dark)
        aMap.setOnMapLoadedListener {
            applyLocation(aMap, lat, lon, accentColor, density, dark)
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
    density: Float,
    dark: Boolean
) {
    if (!lat.isFinite() || !lon.isFinite()) return
    val point = LatLng(lat, lon)
    aMap.clear()
    val radiusPx = (9f * density).toInt().coerceAtLeast(24)
    val icon = vehicleMarker(
        radiusPx = radiusPx,
        fillColor = amapColor(accentColor, dark),
        ringColor = amapColor(0xFFFFFFFF.toInt(), dark)
    )
    aMap.addMarker(
        MarkerOptions()
            .position(point)
            .icon(icon)
            .anchor(0.5f, 0.5f)
            .zIndex(10f)
    )
    aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(point, 16f))
}

private fun vehicleMarker(radiusPx: Int, fillColor: Int, ringColor: Int): BitmapDescriptor {
    val size = radiusPx * 2
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val center = radiusPx.toFloat()
    val border = (radiusPx / 4f).coerceAtLeast(3f)
    paint.style = Paint.Style.FILL
    paint.color = ringColor
    canvas.drawCircle(center, center, center, paint)
    paint.color = fillColor
    canvas.drawCircle(center, center, (center - border).coerceAtLeast(1f), paint)
    paint.color = ringColor
    canvas.drawCircle(center, center, center * 0.28f, paint)
    return BitmapDescriptorFactory.fromBitmap(bitmap)
}

/**
 * 隐藏高德 2D SDK 内置的「高德地图」水印控件（com.amap.api.mapcore2d.cd）。
 * 2D SDK 未开放关闭 logo 的公开接口，且 setLogoCenter 会把水印钳制在可视区域内，
 * 因此这里遍历地图视图树，将水印 View 置为 GONE。
 */
private fun attachWatermarkHider(mapView: android.view.View): android.view.ViewTreeObserver.OnPreDrawListener {
    val listener = android.view.ViewTreeObserver.OnPreDrawListener {
        runCatching { hideAmapWatermark(mapView) }
        true
    }
    mapView.viewTreeObserver.addOnPreDrawListener(listener)
    return listener
}

private fun hideAmapWatermark(mapView: android.view.View) {
    fun visit(v: android.view.View) {
        if (v.javaClass.name == "com.amap.api.mapcore2d.cd") {
            v.visibility = android.view.View.GONE
        }
        try {
            for (f in v.javaClass.declaredFields) {
                if (f.type.name == "com.amap.api.mapcore2d.cd") {
                    f.isAccessible = true
                    (f.get(v) as? android.view.View)?.visibility = android.view.View.GONE
                }
            }
        } catch (_: Throwable) {
        }
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) visit(v.getChildAt(i))
        }
    }
    visit(mapView)
}

private const val LOAD_TIMEOUT_MS = 12_000L
