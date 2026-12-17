package com.hexl.chery.watch.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SensorDoor
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.Window
import androidx.compose.material.icons.filled.EventSeat

private val ICONS: Map<String, ImageVector> = mapOf(
    "lock" to Icons.Filled.Lock,
    "unlock" to Icons.Filled.LockOpen,
    "horn" to Icons.Filled.NotificationsActive,
    "window" to Icons.Filled.Window,
    "tailgate" to Icons.Filled.SensorDoor,
    "defrost" to Icons.Filled.Air,
    "custom" to Icons.Filled.Settings,
    "ac" to Icons.Filled.AcUnit,
    "seat" to Icons.Filled.EventSeat,
    "sunroof" to Icons.Filled.WbSunny,
    "sentinel" to Icons.Filled.Security,
    "bell" to Icons.Filled.NotificationsActive,
    "home" to Icons.Filled.Home,
    "car" to Icons.Filled.DirectionsCar,
    "route" to Icons.Filled.Route,
    "negative" to Icons.Filled.Dashboard,
    "user" to Icons.Filled.Person,
    "camera" to Icons.Filled.PhotoCamera,
    "refresh" to Icons.Filled.Refresh,
    "back" to Icons.AutoMirrored.Filled.ArrowBack,
    "chevron_right" to Icons.Filled.ChevronRight,
    "widget" to Icons.Filled.Widgets,
    "battery" to Icons.Filled.BatteryChargingFull,
    "bolt" to Icons.Filled.Bolt,
    "drag" to Icons.Filled.DragHandle,
    "close" to Icons.Filled.Close,
    "edit" to Icons.Filled.Edit,
    "add" to Icons.Filled.Add,
    "schedule" to Icons.Filled.Schedule,
    "shortcut" to Icons.AutoMirrored.Filled.Launch,
    "expand" to Icons.Filled.OpenInFull,
    "location" to Icons.Filled.LocationOn
)

@Composable
fun LineIcon(key: String, tint: Color, modifier: Modifier) {
    val vector = ICONS[key]
    if (vector != null) {
        Image(
            imageVector = vector,
            contentDescription = null,
            modifier = modifier,
            colorFilter = ColorFilter.tint(tint)
        )
    }
}

/** 胎压卡片中的车身俯视图。 */
@Composable
fun CarTopView(tint: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val bodyW = w * 0.46f
        val left = (w - bodyW) / 2f
        drawRoundRect(
            color = tint,
            topLeft = Offset(left, h * 0.06f),
            size = Size(bodyW, h * 0.88f),
            cornerRadius = CornerRadius(w * 0.16f),
            style = Stroke(width = 2f)
        )
        drawLine(tint, Offset(left + bodyW * 0.1f, h * 0.28f), Offset(left + bodyW * 0.9f, h * 0.28f), 1.5f)
        drawLine(tint, Offset(left + bodyW * 0.1f, h * 0.72f), Offset(left + bodyW * 0.9f, h * 0.72f), 1.5f)
        val tw = w * 0.1f
        val th = h * 0.15f
        listOf(
            Offset(w * 0.02f, h * 0.12f),
            Offset(w * 0.88f, h * 0.12f),
            Offset(w * 0.02f, h * 0.73f),
            Offset(w * 0.88f, h * 0.73f)
        ).forEach {
            drawRoundRect(tint, it, Size(tw, th), CornerRadius(4f), style = Stroke(width = 1.5f))
        }
    }
}
