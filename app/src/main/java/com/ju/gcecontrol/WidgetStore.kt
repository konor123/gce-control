package com.ju.gcecontrol

import android.content.Context

/**
 * 위젯별 바인딩 정보 저장 (위젯 1개 = 인스턴스 1개).
 * SharedPreferences에 위젯 ID를 키 접두사로 저장한다.
 */
object WidgetStore {
    private const val PREFS = "gcecontrol_widgets"
    const val TYPE_WIDE = "wide"
    const val TYPE_SMALL = "small"

    data class Binding(
        val project: String,
        val zone: String,
        val name: String,
        val hasLocalSsd: Boolean,
        val type: String, // wide | small
    )

    fun save(context: Context, appWidgetId: Int, b: Binding) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(key(appWidgetId, "project"), b.project)
            .putString(key(appWidgetId, "zone"), b.zone)
            .putString(key(appWidgetId, "name"), b.name)
            .putBoolean(key(appWidgetId, "ssd"), b.hasLocalSsd)
            .putString(key(appWidgetId, "type"), b.type)
            .apply()
    }

    fun load(context: Context, appWidgetId: Int): Binding? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val project = p.getString(key(appWidgetId, "project"), null) ?: return null
        val zone = p.getString(key(appWidgetId, "zone"), null) ?: return null
        val name = p.getString(key(appWidgetId, "name"), null) ?: return null
        return Binding(
            project = project,
            zone = zone,
            name = name,
            hasLocalSsd = p.getBoolean(key(appWidgetId, "ssd"), false),
            type = p.getString(key(appWidgetId, "type"), TYPE_WIDE) ?: TYPE_WIDE,
        )
    }

    fun updateSsd(context: Context, appWidgetId: Int, hasLocalSsd: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(key(appWidgetId, "ssd"), hasLocalSsd)
            .apply()
    }

    fun delete(context: Context, appWidgetId: Int) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit()
            .remove(key(appWidgetId, "project"))
            .remove(key(appWidgetId, "zone"))
            .remove(key(appWidgetId, "name"))
            .remove(key(appWidgetId, "ssd"))
            .remove(key(appWidgetId, "type"))
            .apply()
    }

    private fun key(appWidgetId: Int, field: String) = "w${appWidgetId}_$field"
}
