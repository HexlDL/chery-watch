package com.hexl.chery.watch.widget

import android.content.Context

/** 小组件配置与车况快照存储（普通 SharedPreferences，不含令牌）。 */
class WidgetStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun config(appWidgetId: Int, kind: WidgetKind): WidgetConfig {
        val raw = prefs.getString(configKey(appWidgetId), null)
        val saved = raw?.let { WidgetConfig.fromJson(it, kind) }
        if (saved != null && saved.kind == kind && saved.appWidgetId == appWidgetId) {
            return saved.normalized()
        }
        // 新添加的小组件沿用该尺寸在管理页预先配置好的动作；没有预配置则用默认动作。
        val template = templateConfig(kind)
        return if (template != null) {
            template.copy(appWidgetId = appWidgetId, kind = kind).normalized()
        } else {
            WidgetConfig.default(appWidgetId, kind)
        }
    }

    /** 管理页里给尚未添加到桌面的尺寸预设的配置。 */
    fun templateConfig(kind: WidgetKind): WidgetConfig? {
        val raw = prefs.getString(templateKey(kind), null) ?: return null
        val parsed = WidgetConfig.fromJson(raw, kind) ?: return null
        return parsed.copy(appWidgetId = -1, kind = kind).normalized()
    }

    fun saveTemplate(kind: WidgetKind, actions: List<WidgetAction>, style: WidgetStyle? = null) {
        val currentStyle = style ?: templateConfig(kind)?.style ?: WidgetStyle.PORCELAIN_LIGHT
        val config = WidgetConfig(-1, kind, actions, currentStyle).normalized()
        prefs.edit().putString(templateKey(kind), config.toJson()).apply()
    }

    fun saveConfig(config: WidgetConfig) {
        val normalized = config.normalized()
        prefs.edit().putString(configKey(normalized.appWidgetId), normalized.toJson()).apply()
    }

    fun updateStyle(appWidgetId: Int, kind: WidgetKind, style: WidgetStyle) {
        saveConfig(config(appWidgetId, kind).copy(style = style))
    }

    fun deleteConfig(appWidgetId: Int) {
        prefs.edit().remove(configKey(appWidgetId)).apply()
    }

    fun savedConfigs(): List<WidgetConfig> = prefs.all
        .filterKeys { it.startsWith(CONFIG_PREFIX) }
        .mapNotNull { (_, value) -> (value as? String)?.let { WidgetConfig.fromJson(it) } }

    fun snapshot(): WidgetSnapshot? = WidgetSnapshot.fromJson(prefs.getString(KEY_SNAPSHOT, null))

    fun saveSnapshot(snapshot: WidgetSnapshot) {
        prefs.edit().putString(KEY_SNAPSHOT, snapshot.toJson()).apply()
    }

    private fun configKey(appWidgetId: Int) = "$CONFIG_PREFIX$appWidgetId"

    private fun templateKey(kind: WidgetKind) = "$TEMPLATE_PREFIX${kind.key}"

    private companion object {
        const val PREFS_NAME = "chery_widgets"
        const val CONFIG_PREFIX = "widget_"
        const val TEMPLATE_PREFIX = "template_"
        const val KEY_SNAPSHOT = "snapshot"
    }
}
