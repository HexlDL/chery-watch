package com.hexl.chery.watch.ui.main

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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import com.amap.api.maps2d.model.LatLngBounds
import com.amap.api.maps2d.model.MarkerOptions
import com.amap.api.maps2d.model.PolylineOptions
import com.hexl.chery.watch.data.TripPoint
import com.hexl.chery.watch.ui.map.amapColor
import com.hexl.chery.watch.ui.map.applyAmapMapTheme
import kotlinx.coroutines.delay

/**
 * 行程轨迹高德地图（Android 2D SDK，纯 Java 实现，不携带原生 .so）。
 *
 * - 底图使用高德地图，轨迹/起终点直接叠加在真实路网上；
 * - 深色模式通过滤镜把底图转为暗色，并同步重绘轨迹/标记颜色（见 AmapTheme.kt）；
 * - 超过 [LOAD_TIMEOUT_MS] 仍未加载完成或初始化异常时回调 [onFailed]，由外层回退到本地 Canvas 轨迹。
 */
@Composable
internal fun TripAmapView(
    points: List<TripPoint>,
    accentColor: Int,
    startColor: Int,
    endColor: Int,
    modifier: Modifier = Modifier,
    active: Boolean = true,
    resetKey: Int = 0,
    onFailed: () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val dark = isSystemInDarkTheme()
    val latestOnFailed by rememberUpdatedState(onFailed)
    val latestActive by rememberUpdatedState(active)
    val mapViewRef = remember { mutableStateOf<MapView?>(null) }
    val resetActionRef = remember { mutableStateOf<(() -> Unit)?>(null) }
    val restyleRef = remember { mutableStateOf<TripMapActions?>(null) }
    val watermarkHiderRef = remember { mutableStateOf<ViewTreeObserver.OnPreDrawListener?>(null) }
    var mapReady by remember { mutableStateOf(false) }
    val disposed = remember { java.util.concurrent.atomic.AtomicBoolean(false) }

    LaunchedEffect(mapReady) {
        if (!mapReady) {
            delay(LOAD_TIMEOUT_MS)
            if (!mapReady && !disposed.get()) latestOnFailed()
        }
    }

    // 放大地图弹层打开时暂停被遮挡的后台地图，避免两个地图实例同时占用 GPU。
    LaunchedEffect(active) {
        val mapView = mapViewRef.value ?: return@LaunchedEffect
        runCatching {
            if (active) mapView.onResume() else mapView.onPause()
        }
    }

    // 用户放大/缩小地图后点击「恢复原样」时，把相机重置回轨迹初始视野。
    LaunchedEffect(resetKey) {
        if (resetKey > 0) {
            runCatching { resetActionRef.value?.invoke() }
        }
    }

    // 深浅模式或配色变化时，不重建地图，仅按新配色重绘轨迹与标记（相机位置保持不变）。
    LaunchedEffect(mapReady, dark, accentColor, startColor, endColor) {
        if (mapReady) {
            runCatching { restyleRef.value?.restyle(dark, accentColor, startColor, endColor) }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val mapView = mapViewRef.value ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_RESUME -> if (latestActive) mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_DESTROY -> {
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

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                try {
                    val validPoints = points.filter {
                        it.lat.isFinite() && it.lon.isFinite() &&
                            it.lat in -90.0..90.0 && it.lon in -180.0..180.0 &&
                            !(it.lat == 0.0 && it.lon == 0.0)
                    }
                    if (validPoints.size < 2) {
                        Handler(Looper.getMainLooper()).post { latestOnFailed() }
                        return@AndroidView FrameLayout(ctx)
                    }

                    val mapView = MapView(ctx)
                    mapView.onCreate(Bundle())
                    mapViewRef.value = mapView
                    watermarkHiderRef.value = attachWatermarkHider(mapView)
                    applyAmapMapTheme(mapView, dark)
                    if (latestActive && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        mapView.onResume()
                    }
                    val actions = setupMap(
                        mapView = mapView,
                        points = validPoints,
                        accentColor = accentColor,
                        startColor = startColor,
                        endColor = endColor,
                        dark = dark,
                        onLoaded = { mapReady = true },
                        onError = { latestOnFailed() }
                    )
                    resetActionRef.value = actions?.fitCamera
                    restyleRef.value = actions
                    mapView
                } catch (t: Throwable) {
                    Handler(Looper.getMainLooper()).post { latestOnFailed() }
                    FrameLayout(ctx).apply {
                        visibility = View.GONE
                    }
                }
            },
            update = { mapView ->
                applyAmapMapTheme(mapView, dark)
            }
        )
    }
}

private class TripMapActions(
    val fitCamera: () -> Unit,
    val restyle: (Boolean, Int, Int, Int) -> Unit
)

private fun setupMap(
    mapView: MapView,
    points: List<TripPoint>,
    accentColor: Int,
    startColor: Int,
    endColor: Int,
    dark: Boolean,
    onLoaded: () -> Unit,
    onError: () -> Unit
): TripMapActions? {
    val context = mapView.context
    val density = context.resources.displayMetrics.density
    val latLngs = points.map { LatLng(it.lat, it.lon) }

    try {
        val aMap = mapView.map
        aMap.mapType = AMap.MAP_TYPE_NORMAL
        aMap.uiSettings.apply {
            setZoomControlsEnabled(false)
            setScaleControlsEnabled(false)
            setCompassEnabled(false)
            setMyLocationButtonEnabled(false)
            setScrollGesturesEnabled(true)
            setZoomGesturesEnabled(true)
        }

        val drawTrack: (Boolean, Int, Int, Int) -> Unit = { isDark, accent, start, end ->
            drawTrack(aMap, latLngs, accent, start, end, isDark, density)
        }
        drawTrack(dark, accentColor, startColor, endColor)

        val fitCamera = {
            try {
                val bounds = LatLngBounds.builder().apply { latLngs.forEach { include(it) } }.build()
                val span = (bounds.northeast.latitude - bounds.southwest.latitude) +
                    (bounds.northeast.longitude - bounds.southwest.longitude)
                if (latLngs.size >= 2 && span > 1e-7) {
                    aMap.moveCamera(
                        CameraUpdateFactory.newLatLngBounds(bounds, (36f * density).toInt())
                    )
                } else {
                    aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(latLngs.first(), 16f))
                }
            } catch (_: Throwable) {
                // 忽略单点/异常坐标的视野适配失败，保留默认相机。
            }
        }
        aMap.setOnMapLoadedListener {
            fitCamera()
            onLoaded()
        }
        // 个别机型地图已首帧渲染但未回调 loaded 时，提前适配一次视野。
        mapView.postDelayed({ runCatching { fitCamera() } }, 600)
        return TripMapActions(fitCamera = fitCamera, restyle = drawTrack)
    } catch (t: Throwable) {
        onError()
    }
    return null
}

/** 重绘轨迹与起终点标记；深色模式下颜色经 [amapColor] 反算，保证滤镜后仍为设计色。 */
private fun drawTrack(
    aMap: AMap,
    latLngs: List<LatLng>,
    accentColor: Int,
    startColor: Int,
    endColor: Int,
    dark: Boolean,
    density: Float
) {
    aMap.clear()
    // 先画一层描边做底，再叠主色轨迹，保证在深浅底图上都清晰。
    aMap.addPolyline(
        PolylineOptions()
            .addAll(latLngs)
            .width(18f)
            .color(amapColor(0xFFFFFFFF.toInt(), dark))
            .zIndex(1f)
    )
    aMap.addPolyline(
        PolylineOptions()
            .addAll(latLngs)
            .width(10f)
            .color(amapColor(accentColor, dark))
            .zIndex(2f)
    )

    val ringColor = amapColor(0xFFFFFFFF.toInt(), dark)
    val markerRadiusPx = (7f * density).toInt().coerceAtLeast(18)
    val startIcon = circleMarker(markerRadiusPx, amapColor(startColor, dark), ringColor)
    val endIcon = circleMarker(markerRadiusPx, amapColor(endColor, dark), ringColor)
    aMap.addMarker(
        MarkerOptions()
            .position(latLngs.first())
            .icon(startIcon)
            .anchor(0.5f, 0.5f)
            .zIndex(10f)
    )
    aMap.addMarker(
        MarkerOptions()
            .position(latLngs.last())
            .icon(endIcon)
            .anchor(0.5f, 0.5f)
            .zIndex(10f)
    )
}

private fun circleMarker(radiusPx: Int, fillColor: Int, ringColor: Int): BitmapDescriptor {
    val size = radiusPx * 2
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val center = radiusPx.toFloat()
    val border = (radiusPx / 4f).coerceAtLeast(2f)
    paint.style = Paint.Style.FILL
    paint.color = ringColor
    canvas.drawCircle(center, center, center, paint)
    paint.color = fillColor
    canvas.drawCircle(center, center, (center - border).coerceAtLeast(1f), paint)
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
