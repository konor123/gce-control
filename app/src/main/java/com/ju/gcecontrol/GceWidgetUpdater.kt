package com.ju.gcecontrol

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import kotlin.concurrent.thread

/**
 * 위젯 상태 갱신. 네트워크 호출은 백그라운드 스레드에서 수행하고,
 * RemoteViews만 AppWidgetManager로 반영한다.
 */
object GceWidgetUpdater {

    const val ACTION_REFRESH_WIDGET = "com.ju.gcecontrol.ACTION_REFRESH_WIDGET"
    const val EXTRA_APPWIDGET_ID = "appWidgetId"

    /** 모든 위젯(1x4 + 1x1) 갱신 — 앱에서 목록 새로고침/동작 완료 후 호출 */
    fun updateAll(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        val ids = mgr.getAppWidgetIds(ComponentName(context, GceWidgetWideProvider::class.java)) +
            mgr.getAppWidgetIds(ComponentName(context, GceWidgetSmallProvider::class.java))
        for (id in ids) updateWidget(context, id)
    }

    /** 위젯 1개의 상태를 새로고침해서 그린다 (바인딩이 없으면 미설정 표시) */
    fun updateWidget(context: Context, appWidgetId: Int) {
        val binding = WidgetStore.load(context, appWidgetId)
        if (binding == null) {
            val views = RemoteViews(context.packageName, R.layout.widget_wide).apply {
                setTextViewText(R.id.widgetName, "위젯 설정 필요")
                setTextViewText(R.id.widgetStatus, "위젯을 길게 눌러 재설정하세요")
            }
            AppWidgetManager.getInstance(context)
                .updateAppWidget(appWidgetId, views)
            return
        }
        thread {
            try {
                val json = CredStore.loadJson(context)
                    ?: throw IllegalStateException("서비스 계정 없음")
                val sa = ServiceAccount(json)
                val api = GceApi(sa, binding.project)
                val inst = api.listInstances()
                    .find { it.zone == binding.zone && it.name == binding.name }
                val views = if (inst == null) {
                    buildViews(context, binding, null, "인스턴스를 찾을 수 없음")
                } else {
                    WidgetStore.updateSsd(context, appWidgetId, inst.hasLocalSsd)
                    buildViews(context, binding, inst, null)
                }
                AppWidgetManager.getInstance(context)
                    .updateAppWidget(appWidgetId, views)
            } catch (e: Exception) {
                val views = buildViews(context, binding, null, "오류: ${e.message}")
                AppWidgetManager.getInstance(context)
                    .updateAppWidget(appWidgetId, views)
            }
        }
    }

    private fun buildViews(
        context: Context,
        binding: WidgetStore.Binding,
        inst: GceInstance?,
        error: String?,
    ): RemoteViews {
        return if (binding.type == WidgetStore.TYPE_SMALL) {
            buildSmallViews(context, binding, inst, error)
        } else {
            buildWideViews(context, binding, inst, error)
        }
    }

    private fun buildWideViews(
        context: Context,
        binding: WidgetStore.Binding,
        inst: GceInstance?,
        error: String?,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_wide)
        views.setTextViewText(R.id.widgetName, "${binding.name} · ${binding.zone}")
        val status = inst?.status ?: error ?: "—"
        views.setTextViewText(R.id.widgetStatus, "● $status")
        views.setTextColor(R.id.widgetStatus, statusColor(inst?.status))

        // 상태별 동작 가능 여부 (오조작 방지: 버튼 자체는 비활성화하고, 탭은 확인 팝업 경유)
        val canResume = inst?.status == "SUSPENDED" || inst?.status == "TERMINATED"
        val canSuspend = inst?.status == "RUNNING"
        views.setBoolean(R.id.widgetBtnResume, "setEnabled", canResume)
        views.setBoolean(R.id.widgetBtnSuspend, "setEnabled", canSuspend)
        views.setTextViewText(
            R.id.widgetBtnResume,
            if (inst?.status == "TERMINATED") "시작" else "재개"
        )
        if (canResume) {
            val action = if (inst?.status == "TERMINATED") GceAction.START else GceAction.RESUME
            views.setOnClickPendingIntent(
                R.id.widgetBtnResume,
                confirmPendingIntent(context, binding, action)
            )
        }
        if (canSuspend) {
            views.setOnClickPendingIntent(
                R.id.widgetBtnSuspend,
                confirmPendingIntent(context, binding, GceAction.SUSPEND)
            )
        }
        // 새로고침 버튼/본문 탭 → 상태 새로고침
        views.setOnClickPendingIntent(R.id.widgetRefresh, refreshPendingIntentFor(context, binding))
        views.setOnClickPendingIntent(R.id.widgetRoot, refreshPendingIntentFor(context, binding))
        return views
    }

    private fun buildSmallViews(
        context: Context,
        binding: WidgetStore.Binding,
        inst: GceInstance?,
        error: String?,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_small)
        val status = inst?.status ?: error ?: "—"
        views.setTextViewText(R.id.widgetSmallStatus, shortStatus(inst?.status))
        views.setTextColor(R.id.widgetSmallStatus, statusColor(inst?.status))

        // 스마트 액션 1개: RUNNING→일시정지, SUSPENDED→재개, TERMINATED→시작
        val action = when (inst?.status) {
            "RUNNING" -> GceAction.SUSPEND
            "SUSPENDED" -> GceAction.RESUME
            "TERMINATED" -> GceAction.START
            else -> null
        }
        val label = when (action) {
            GceAction.SUSPEND -> "⏸"
            GceAction.RESUME, GceAction.START -> "▶"
            GceAction.STOP -> "■" // 1x1에서는 사용하지 않지만 when 완전성용
            null -> "·"
        }
        views.setTextViewText(R.id.widgetSmallAction, label)
        views.setBoolean(R.id.widgetSmallAction, "setEnabled", action != null)
        if (action != null) {
            views.setOnClickPendingIntent(
                R.id.widgetSmallAction,
                confirmPendingIntent(context, binding, action)
            )
        }
        views.setOnClickPendingIntent(R.id.widgetSmallStatus, refreshPendingIntentFor(context, binding))
        return views
    }

    // 1x1 셀 폭에 맞춘 짧은 상태 표기
    private fun shortStatus(status: String?): String = when (status) {
        "RUNNING" -> "실행"
        "SUSPENDED" -> "정지"
        "TERMINATED" -> "종료"
        "PROVISIONING", "STAGING" -> "시작 중"
        "STOPPING", "SUSPENDING" -> "전환 중"
        null -> "오류"
        else -> status
    }

    private fun statusColor(status: String?): Int = when (status) {
        "RUNNING" -> Color.parseColor("#2E7D32")
        "SUSPENDED" -> Color.parseColor("#E65100")
        "TERMINATED" -> Color.parseColor("#757575")
        "PROVISIONING", "STAGING" -> Color.parseColor("#1565C0")
        "STOPPING", "SUSPENDING" -> Color.parseColor("#6A1B9A")
        else -> Color.parseColor("#424242")
    }

    /** 동작 버튼 탭 → 확인 팝업(ConfirmActionActivity)을 여는 PendingIntent */
    fun confirmPendingIntent(
        context: Context,
        binding: WidgetStore.Binding,
        action: GceAction,
    ): PendingIntent {
        val intent = Intent(context, ConfirmActionActivity::class.java).apply {
            putExtra(ConfirmActionActivity.EXTRA_PROJECT, binding.project)
            putExtra(ConfirmActionActivity.EXTRA_ZONE, binding.zone)
            putExtra(ConfirmActionActivity.EXTRA_NAME, binding.name)
            putExtra(ConfirmActionActivity.EXTRA_ACTION, action.name)
            putExtra(ConfirmActionActivity.EXTRA_HAS_LOCAL_SSD, binding.hasLocalSsd)
        }
        val code = (binding.zone + binding.name + action.name).hashCode()
        return PendingIntent.getActivity(
            context, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun refreshPendingIntentFor(context: Context, binding: WidgetStore.Binding): PendingIntent {
        // 위젯 ID를 바인딩만으로 알 수 없으므로, 프로젝트+존+이름으로
        // 일치하는 위젯을 찾아 갱신하는 브로드캐스트를 보낸다
        val intent = Intent(context, GceWidgetWideProvider::class.java).apply {
            action = ACTION_REFRESH_WIDGET
            putExtra("project", binding.project)
            putExtra("zone", binding.zone)
            putExtra("name", binding.name)
        }
        val code = ("refresh" + binding.zone + binding.name).hashCode()
        return PendingIntent.getBroadcast(
            context, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
