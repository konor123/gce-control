package com.ju.gcecontrol

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread

/**
 * 위젯 배치 시 뜨는 설정 화면: 이 위젯이 조작할 인스턴스를 하나 고른다.
 * 위젯 종류(1x4 / 1x1)는 이 위젯을 요청한 프로바이더로 판별한다.
 */
class WidgetConfigActivity : AppCompatActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private lateinit var listContainer: LinearLayout
    private lateinit var progress: ProgressBar
    private lateinit var emptyText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_widget_config)

        appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        // 설정이 취소되면 위젯이 배치되지 않도록 기본 결과를 CANCELED로 둔다
        setResult(RESULT_CANCELED)

        listContainer = findViewById(R.id.configListContainer)
        progress = findViewById(R.id.configProgress)
        emptyText = findViewById(R.id.configEmptyText)

        findViewById<Button>(R.id.configOpenSettingsButton).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        loadInstances()
    }

    private fun widgetType(): String {
        val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)
        return if (info?.provider?.className?.contains("Small") == true) {
            WidgetStore.TYPE_SMALL
        } else {
            WidgetStore.TYPE_WIDE
        }
    }

    private fun loadInstances() {
        val json = CredStore.loadJson(this)
        if (json == null) {
            progress.visibility = View.GONE
            emptyText.text = "서비스 계정이 없습니다.\n앱 설정에서 JSON 키를 먼저 가져오세요."
            findViewById<Button>(R.id.configOpenSettingsButton).visibility = View.VISIBLE
            return
        }
        val sa = try {
            ServiceAccount(json)
        } catch (e: Exception) {
            progress.visibility = View.GONE
            emptyText.text = "서비스 계정 JSON 오류: ${e.message}"
            return
        }
        progress.visibility = View.VISIBLE
        thread {
            try {
                val project = CredStore.projectOverride(this).ifEmpty { sa.projectId }
                val instances = GceApi(sa, project).listInstances()
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    progress.visibility = View.GONE
                    if (instances.isEmpty()) {
                        emptyText.text = "이 프로젝트에 인스턴스가 없습니다."
                        return@runOnUiThread
                    }
                    renderList(project, instances)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    progress.visibility = View.GONE
                    emptyText.text = "목록을 불러오지 못했습니다: ${e.message}"
                }
            }
        }
    }

    private fun renderList(project: String, instances: List<GceInstance>) {
        for (inst in instances) {
            val row = Button(this).apply {
                text = "${inst.name}\n${inst.zone} · ${inst.status}"
                isAllCaps = false
                textAlignment = View.TEXT_ALIGNMENT_TEXT_START
                setTypeface(typeface, Typeface.NORMAL)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, dp(4), 0, dp(4)) }
                setOnClickListener { selectInstance(project, inst) }
            }
            listContainer.addView(row)
        }
    }

    private fun selectInstance(project: String, inst: GceInstance) {
        WidgetStore.save(
            this, appWidgetId,
            WidgetStore.Binding(
                project = project,
                zone = inst.zone,
                name = inst.name,
                hasLocalSsd = inst.hasLocalSsd,
                type = widgetType(),
            )
        )
        GceWidgetUpdater.updateWidget(this, appWidgetId)
        Toast.makeText(this, "${inst.name} 위젯을 만들었습니다", Toast.LENGTH_SHORT).show()
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        setResult(RESULT_OK, result)
        finish()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
