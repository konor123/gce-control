package com.ju.gcecontrol

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.card.MaterialCardView
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var accountText: TextView
    private lateinit var statusText: TextView
    private lateinit var listContainer: LinearLayout
    private lateinit var logText: TextView
    private lateinit var progress: ProgressBar
    private lateinit var refreshButton: Button

    private val handler = Handler(Looper.getMainLooper())
    private var autoRefresh = false
    private var busy = false

    private val autoRefreshTask = object : Runnable {
        override fun run() {
            if (autoRefresh && !busy && CredStore.hasCredentials(this@MainActivity)) {
                refresh(silent = true)
            }
            handler.postDelayed(this, 30_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        accountText = findViewById(R.id.accountText)
        statusText = findViewById(R.id.statusText)
        listContainer = findViewById(R.id.listContainer)
        logText = findViewById(R.id.logText)
        progress = findViewById(R.id.progress)
        refreshButton = findViewById(R.id.refreshButton)

        refreshButton.setOnClickListener { refresh(silent = false) }
        findViewById<Button>(R.id.settingsButton).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        updateHeader()
        autoRefresh = true
        handler.removeCallbacks(autoRefreshTask)
        handler.postDelayed(autoRefreshTask, 30_000)
        refresh(silent = false)
    }

    override fun onPause() {
        super.onPause()
        autoRefresh = false
        handler.removeCallbacks(autoRefreshTask)
    }

    private fun updateHeader() {
        val json = CredStore.loadJson(this)
        if (json == null) {
            accountText.text = "서비스 계정이 없습니다 — 설정에서 JSON 키를 가져오세요"
            return
        }
        try {
            val sa = ServiceAccount(json)
            val project = effectiveProject(sa)
            accountText.text = "${sa.clientEmail}\n프로젝트: $project"
        } catch (e: Exception) {
            accountText.text = "서비스 계정 JSON 오류: ${e.message}"
        }
    }

    private fun effectiveProject(sa: ServiceAccount): String {
        val override = CredStore.projectOverride(this)
        return override.ifEmpty { sa.projectId }
    }

    private fun refresh(silent: Boolean) {
        if (busy) return
        val json = CredStore.loadJson(this)
        if (json == null) {
            renderEmpty("자격증명이 없습니다.\n[설정]에서 서비스 계정 JSON 키를 가져오면 인스턴스 목록이 표시됩니다.")
            statusText.text = "미설정"
            return
        }
        val sa = try {
            ServiceAccount(json)
        } catch (e: Exception) {
            renderEmpty("서비스 계정 JSON이 올바르지 않습니다: ${e.message}")
            statusText.text = "오류"
            return
        }
        setBusy(true)
        if (!silent) statusText.text = "불러오는 중…"
        thread {
            try {
                val api = GceApi(sa, effectiveProject(sa))
                val instances = api.listInstances()
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    setBusy(false)
                    renderInstances(instances)
                    statusText.text = "인스턴스 ${instances.size}개 · 방금 새로고침"
                    if (!silent) LogStore.add("목록 새로고침: ${instances.size}개")
                    showLog()
                    GceWidgetUpdater.updateAll(this)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    setBusy(false)
                    statusText.text = "새로고침 실패"
                    LogStore.add("오류: ${e.message}")
                    showLog()
                    if (!silent) toast("새로고침 실패: ${e.message}")
                }
            }
        }
    }

    private fun renderEmpty(msg: String) {
        listContainer.removeAllViews()
        val tv = TextView(this).apply {
            text = msg
            textSize = 15f
            setPadding(dp(16), dp(24), dp(16), dp(24))
        }
        listContainer.addView(tv)
    }

    private fun renderInstances(instances: List<GceInstance>) {
        listContainer.removeAllViews()
        if (instances.isEmpty()) {
            renderEmpty("이 프로젝트에 인스턴스가 없습니다.")
            return
        }
        for (inst in instances) {
            listContainer.addView(instanceCard(inst))
        }
    }

    private fun instanceCard(inst: GceInstance): View {
        val card = MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(12), dp(6), dp(12), dp(6)) }
            radius = dp(12).toFloat()
            cardElevation = dp(2).toFloat()
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        card.addView(col)

        // 이름 + 상태
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val nameTv = TextView(this).apply {
            text = inst.name
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val statusTv = TextView(this).apply {
            text = "● ${inst.status}"
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(statusColor(inst.status))
        }
        titleRow.addView(nameTv)
        titleRow.addView(statusTv)
        col.addView(titleRow)

        val detail = StringBuilder()
        detail.append("${inst.zone} · ${inst.machineType}")
        inst.externalIp?.let { detail.append("\n외부 IP: $it") }
        inst.internalIp?.let { detail.append(" · 내부 IP: $it") }
        inst.lastStartTimestamp?.let { detail.append("\n마지막 시작: ${it.substringBefore('.').replace('T', ' ')}") }
        if (inst.status == "SUSPENDED") {
            detail.append("\n일시정지는 최대 60일 유지 후 자동으로 종료(TERMINATED)됩니다")
        }
        col.addView(TextView(this).apply {
            text = detail.toString()
            textSize = 13.5f
            setPadding(0, dp(4), 0, dp(4))
        })

        // 상태별 동작 버튼
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }
        when (inst.status) {
            "RUNNING" -> {
                btnRow.addView(actionButton("일시정지", primary = true) {
                    confirmAction(inst, GceAction.SUSPEND,
                        "RAM 상태가 디스크에 저장되고, 다시 켤 때 그대로 복원됩니다.\n컴퓨팅 요금은 멈추고 저장된 메모리·디스크 요금만 나갑니다.")
                })
                btnRow.addView(actionButton("정지", primary = false) {
                    confirmAction(inst, GceAction.STOP,
                        "RAM 상태가 저장되지 않습니다. 다음 시작은 콜드 부팅입니다.")
                })
            }
            "SUSPENDED" -> {
                btnRow.addView(actionButton("재개", primary = true) {
                    requestAction(inst, GceAction.RESUME)
                })
            }
            "TERMINATED" -> {
                btnRow.addView(actionButton("시작", primary = true) {
                    requestAction(inst, GceAction.START)
                })
            }
            else -> {
                btnRow.addView(TextView(this).apply {
                    text = "전이 중이라 지금은 조작할 수 없습니다"
                    textSize = 13f
                    setTextColor(Color.GRAY)
                })
            }
        }
        col.addView(btnRow)
        return card
    }

    private fun actionButton(label: String, primary: Boolean, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            ).apply { setMargins(0, 0, dp(8), 0) }
            if (!primary) {
                setBackgroundColor(Color.parseColor("#E0E0E0"))
                setTextColor(Color.parseColor("#424242"))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun confirmAction(inst: GceInstance, action: GceAction, note: String) {
        // 지문 확인이 가능하면 팝업 없이 바로 지문 창 (지문 자체가 확인 절차)
        if (CredStore.isBiometricEnabled(this) && BiometricAuth.isAvailable(this)) {
            val subtitle = if (inst.hasLocalSsd) {
                "로컬 SSD 데이터가 삭제됩니다. 지문 또는 기기 PIN으로 확인하세요"
            } else null
            BiometricAuth.confirm(this, "${inst.name} ${action.label}", subtitle = subtitle) {
                runInstanceAction(inst, action)
            }
            return
        }
        // 지문 확인을 못 쓰면 확인 팝업이 오조작 방지를 대신한다
        val fullNote = if (inst.hasLocalSsd) {
            note + "\n\n주의: 로컬 SSD가 붙은 인스턴스라 실행 시 로컬 SSD 데이터가 삭제됩니다."
        } else note
        AlertDialog.Builder(this)
            .setTitle("${inst.name} ${action.label}")
            .setMessage(fullNote)
            .setNegativeButton("취소", null)
            .setPositiveButton(action.label) { _, _ -> requestAction(inst, action) }
            .show()
    }

    /** 전원 동작 전 지문/PIN 확인을 거친 뒤 실행 */
    private fun requestAction(inst: GceInstance, action: GceAction) {
        BiometricAuth.confirm(this, "${inst.name} ${action.label}") {
            runInstanceAction(inst, action)
        }
    }

    private fun runInstanceAction(inst: GceInstance, action: GceAction) {
        if (busy) return
        val json = CredStore.loadJson(this) ?: return
        val sa = try { ServiceAccount(json) } catch (e: Exception) { toast("${e.message}"); return }
        setBusy(true)
        statusText.text = "${inst.name} ${action.label} 중…"
        LogStore.add("${inst.name} ${action.label} 요청")
        showLog()
        thread {
            try {
                val api = GceApi(sa, effectiveProject(sa))
                api.runAction(inst, action)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    setBusy(false)
                    LogStore.add("${inst.name} ${action.label} 완료")
                    showLog()
                    toast("${inst.name} ${action.label} 완료")
                    refresh(silent = true)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    setBusy(false)
                    statusText.text = "${action.label} 실패"
                    LogStore.add("${inst.name} ${action.label} 실패: ${e.message}")
                    showLog()
                    toast("${action.label} 실패: ${e.message}")
                }
            }
        }
    }

    private fun setBusy(b: Boolean) {
        busy = b
        progress.visibility = if (b) View.VISIBLE else View.GONE
        refreshButton.isEnabled = !b
    }

    private fun statusColor(status: String): Int = when (status) {
        "RUNNING" -> Color.parseColor("#2E7D32")
        "SUSPENDED" -> Color.parseColor("#E65100")
        "TERMINATED" -> Color.parseColor("#757575")
        "PROVISIONING", "STAGING" -> Color.parseColor("#1565C0")
        "STOPPING", "SUSPENDING" -> Color.parseColor("#6A1B9A")
        else -> Color.parseColor("#424242")
    }

    private fun showLog() {
        logText.text = LogStore.text()
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
