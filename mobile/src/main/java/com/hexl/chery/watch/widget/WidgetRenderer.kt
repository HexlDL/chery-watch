package com.hexl.chery.watch.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.hexl.chery.watch.MainActivity
import com.hexl.chery.watch.R
import java.util.Locale

/** 用 RemoteViews 渲染各尺寸小组件。布局里预置固定数量的动作按钮，按配置显示 / 隐藏。 */
object WidgetRenderer {

    private const val COLOR_LIGHT_PRIMARY = 0xFF1F2328.toInt()
    private const val COLOR_LIGHT_MUTED = 0xFF7A808A.toInt()
    private const val COLOR_LIGHT_ACCENT = 0xFF2E5BFF.toInt()
    private const val COLOR_LIGHT_ACTION = 0xFF2B4A8B.toInt()
    private const val COLOR_DARK_PRIMARY = 0xFFF3F5F9.toInt()
    private const val COLOR_DARK_MUTED = 0xFF9BA3B4.toInt()
    private const val COLOR_DARK_ACCENT = 0xFF8AB4FF.toInt()
    private const val COLOR_DARK_ACTION = 0xFFBDD0FF.toInt()
    private const val COLOR_ON_ACCENT = 0xFFFFFFFF.toInt()

    fun build(context: Context, config: WidgetConfig, snapshot: WidgetSnapshot?): RemoteViews {
        val dark = config.style == WidgetStyle.INK_DARK
        val rv = RemoteViews(context.packageName, config.kind.layoutRes)
        rv.setInt(
            R.id.widget_root,
            "setBackgroundResource",
            if (dark) R.drawable.widget_bg_dark else R.drawable.widget_bg_light
        )
        rv.setOnClickPendingIntent(R.id.widget_root, openAppIntent(context, config.appWidgetId))

        val primary = if (dark) COLOR_DARK_PRIMARY else COLOR_LIGHT_PRIMARY
        val muted = if (dark) COLOR_DARK_MUTED else COLOR_LIGHT_MUTED
        val accent = if (dark) COLOR_DARK_ACCENT else COLOR_LIGHT_ACCENT
        val actionColor = if (dark) COLOR_DARK_ACTION else COLOR_LIGHT_ACTION
        val pillBg = if (dark) R.drawable.widget_pill_dark else R.drawable.widget_pill_light

        when (config.kind) {
            WidgetKind.CONDITION_4X2 -> {
                rv.setInt(
                    R.id.widget_header,
                    "setBackgroundResource",
                    if (dark) R.drawable.widget_header_blue_dark else R.drawable.widget_header_blue_light
                )
                rv.setInt(
                    R.id.widget_metric_divider,
                    "setBackgroundResource",
                    if (dark) R.drawable.widget_divider_dark else R.drawable.widget_divider_light
                )
                rv.setTextViewText(R.id.widget_name, snapshot?.displayName ?: "我的爱车")
                rv.setTextViewText(R.id.widget_status, snapshot?.statusText ?: "点击打开应用")
                rv.setTextViewText(R.id.widget_range_label, rangeLabel(snapshot))
                rv.setTextViewText(R.id.widget_range, rangeValue(snapshot))
                rv.setTextViewText(R.id.widget_energy_label, energyLabel(snapshot))
                rv.setTextViewText(R.id.widget_energy, energyValue(snapshot))
                rv.setTextColor(R.id.widget_name, COLOR_ON_ACCENT)
                rv.setTextColor(R.id.widget_status, COLOR_ON_ACCENT)
                rv.setTextColor(R.id.widget_range_label, muted)
                rv.setTextColor(R.id.widget_energy_label, muted)
                rv.setTextColor(R.id.widget_range, primary)
                rv.setTextColor(R.id.widget_energy, primary)
                bindActions(context, rv, config, snapshot, listOf(
                    R.id.widget_action_1, R.id.widget_action_2, R.id.widget_action_3, R.id.widget_action_4
                ), actionColor, dark, highlightFirst = true)
            }

            WidgetKind.STATUS_4X1 -> {
                rv.setTextViewText(R.id.widget_name, snapshot?.displayName ?: "我的爱车")
                rv.setTextViewText(
                    R.id.widget_metrics,
                    listOf(rangeText(snapshot), energyText(snapshot)).joinToString(" · ")
                )
                rv.setTextViewText(R.id.widget_status, snapshot?.statusText ?: "未同步")
                rv.setTextColor(R.id.widget_name, primary)
                rv.setTextColor(R.id.widget_metrics, muted)
                rv.setTextColor(R.id.widget_status, accent)
                rv.setInt(R.id.widget_status, "setBackgroundResource", pillBg)
                rv.setInt(
                    R.id.widget_accent_bar,
                    "setBackgroundResource",
                    if (dark) R.drawable.widget_accent_bar_dark else R.drawable.widget_accent_bar_light
                )
            }

            WidgetKind.GRID_2X2 -> {
                rv.setTextViewText(R.id.widget_status, snapshot?.statusText ?: "点击打开应用")
                rv.setTextColor(R.id.widget_status, accent)
                rv.setInt(R.id.widget_status, "setBackgroundResource", pillBg)
                bindActions(context, rv, config, snapshot, listOf(
                    R.id.widget_action_1, R.id.widget_action_2, R.id.widget_action_3, R.id.widget_action_4
                ), actionColor, dark)
            }

            WidgetKind.ACTIONS_2X1 -> {
                bindActions(context, rv, config, snapshot, listOf(
                    R.id.widget_action_1, R.id.widget_action_2, R.id.widget_action_3
                ), actionColor, dark)
            }

            WidgetKind.QUICK_1X1 -> {
                bindActions(context, rv, config, snapshot, listOf(
                    R.id.widget_action_1
                ), COLOR_ON_ACCENT, dark, filled = true)
            }
        }
        return rv
    }

    private fun bindActions(
        context: Context,
        rv: RemoteViews,
        config: WidgetConfig,
        snapshot: WidgetSnapshot?,
        viewIds: List<Int>,
        textColor: Int,
        dark: Boolean,
        filled: Boolean = false,
        highlightFirst: Boolean = false
    ) {
        val actions = config.actions.take(viewIds.size)
        viewIds.forEachIndexed { index, viewId ->
            val action = actions.getOrNull(index)
            if (action == null) {
                rv.setViewVisibility(viewId, View.GONE)
            } else {
                rv.setViewVisibility(viewId, View.VISIBLE)
                rv.setTextViewText(viewId, action.label)
                val primaryButton = filled || (highlightFirst && index == 0)
                rv.setTextColor(viewId, if (primaryButton) COLOR_ON_ACCENT else textColor)
                val bg = when {
                    primaryButton && dark -> R.drawable.widget_btn_primary_dark
                    primaryButton -> R.drawable.widget_btn_primary_light
                    dark -> R.drawable.widget_btn_dark
                    else -> R.drawable.widget_btn_light
                }
                rv.setInt(viewId, "setBackgroundResource", bg)
                rv.setOnClickPendingIntent(
                    viewId,
                    actionIntent(context, config.appWidgetId, action)
                )
            }
        }
        // 快捷 1×1 只有一个按钮；其它尺寸若动作不足，空位已隐藏。
        if (config.kind == WidgetKind.QUICK_1X1 && actions.isEmpty()) {
            rv.setTextViewText(R.id.widget_action_1, "打开")
            rv.setViewVisibility(R.id.widget_action_1, View.VISIBLE)
            rv.setTextColor(R.id.widget_action_1, COLOR_ON_ACCENT)
            rv.setInt(
                R.id.widget_action_1,
                "setBackgroundResource",
                if (dark) R.drawable.widget_btn_primary_dark else R.drawable.widget_btn_primary_light
            )
            rv.setOnClickPendingIntent(R.id.widget_action_1, openAppIntent(context, config.appWidgetId))
        }
    }

    private fun openAppIntent(context: Context, appWidgetId: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            10_000 + appWidgetId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun actionIntent(context: Context, appWidgetId: Int, action: WidgetAction): PendingIntent {
        val intent = Intent(context, WidgetActionReceiver::class.java).apply {
            this.action = WidgetActionReceiver.ACTION_CONTROL
            putExtra(WidgetActionReceiver.EXTRA_WIDGET_ID, appWidgetId)
            putExtra(WidgetActionReceiver.EXTRA_ACTION, action.key)
        }
        return PendingIntent.getBroadcast(
            context,
            appWidgetId * 100 + action.ordinal,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun rangeLabel(snapshot: WidgetSnapshot?): String =
        if (snapshot?.rangeIsCltc == true) "CLTC 续航" else "续航里程"

    private fun rangeValue(snapshot: WidgetSnapshot?): String =
        snapshot?.rangeKm?.let { "${formatNumber(it)} km" } ?: "--"

    private fun energyLabel(snapshot: WidgetSnapshot?): String =
        if (snapshot?.isEnergyBattery == false) "剩余油量" else "剩余电量"

    private fun energyValue(snapshot: WidgetSnapshot?): String =
        snapshot?.energyPercent?.let { "${formatNumber(it)}%" } ?: "--"

    private fun rangeText(snapshot: WidgetSnapshot?): String {
        val prefix = if (snapshot?.rangeIsCltc == true) "CLTC" else "续航"
        return snapshot?.rangeKm?.let { "$prefix ${formatNumber(it)} km" } ?: "$prefix --"
    }

    private fun energyText(snapshot: WidgetSnapshot?): String {
        val label = if (snapshot?.isEnergyBattery == false) "油量" else "电量"
        return snapshot?.energyPercent?.let { "$label ${formatNumber(it)}%" } ?: "$label --"
    }

    private fun formatNumber(value: Double): String =
        if (value % 1.0 == 0.0) value.toLong().toString()
        else String.format(Locale.ROOT, "%.1f", value)
}
