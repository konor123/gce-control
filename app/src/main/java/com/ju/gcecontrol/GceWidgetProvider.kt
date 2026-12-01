package com.ju.gcecontrol

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent

/**
 * 위젯 프로바이더 공통 동작.
 * 새로고침 브로드캐스트는 프로젝트+존+이름으로 일치하는 모든 위젯을 갱신한다
 * (RemoteViews에서는 바인딩만 알 수 있어 위젯 ID를 직접 담지 못하기 때문).
 */
abstract class BaseWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        for (id in appWidgetIds) GceWidgetUpdater.updateWidget(context, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == GceWidgetUpdater.ACTION_REFRESH_WIDGET) {
            val project = intent.getStringExtra("project")
            val zone = intent.getStringExtra("zone")
            val name = intent.getStringExtra("name")
            val mgr = AppWidgetManager.getInstance(context)
            val allIds = mgr.getAppWidgetIds(
                android.content.ComponentName(context, GceWidgetWideProvider::class.java)
            ) + mgr.getAppWidgetIds(
                android.content.ComponentName(context, GceWidgetSmallProvider::class.java)
            )
            for (id in allIds) {
                val b = WidgetStore.load(context, id) ?: continue
                if (b.project == project && b.zone == zone && b.name == name) {
                    GceWidgetUpdater.updateWidget(context, id)
                }
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        for (id in appWidgetIds) WidgetStore.delete(context, id)
    }
}

/** 홈 화면 1x4 위젯 */
class GceWidgetWideProvider : BaseWidgetProvider()

/** 홈 화면 1x1 위젯 */
class GceWidgetSmallProvider : BaseWidgetProvider()
