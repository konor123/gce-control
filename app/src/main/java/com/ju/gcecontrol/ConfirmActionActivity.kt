package com.ju.gcecontrol

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread

/**
 * 위젯에서 동작 버튼을 탭했을 때 뜨는 확인 단계.
 * 지문 확인이 가능하면 확인 팝업 없이 바로 지문 창으로 간다
 * (버튼 탭 → 지문 창 → 성공 시 실행).
 * 지문 확인이 꺼져 있거나 기기에서 사용할 수 없으면 기존 확인 팝업이 뜬다.
 */
class ConfirmActionActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PROJECT = "project"
        const val EXTRA_ZONE = "zone"
        const val EXTRA_NAME = "name"
        const val EXTRA_ACTION = "action"
        const val EXTRA_HAS_LOCAL_SSD = "hasLocalSsd"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val project = intent.getStringExtra(EXTRA_PROJECT).orEmpty()
        val zone = intent.getStringExtra(EXTRA_ZONE).orEmpty()
        val name = intent.getStringExtra(EXTRA_NAME).orEmpty()
        val action = runCatching {
            GceAction.valueOf(intent.getStringExtra(EXTRA_ACTION) ?: "")
        }.getOrElse {
            finish()
            return
        }
        val hasLocalSsd = intent.getBooleanExtra(EXTRA_HAS_LOCAL_SSD, false)

        // 지문 확인이 가능하면 팝업 없이 바로 지문 창 (지문 자체가 확인 절차)
        if (CredStore.isBiometricEnabled(this) && BiometricAuth.isAvailable(this)) {
            val subtitle = if (hasLocalSsd && (action == GceAction.SUSPEND || action == GceAction.STOP)) {
                "로컬 SSD 데이터가 삭제됩니다. 지문 또는 기기 PIN으로 확인하세요"
            } else {
                "$project · $zone — 지문 또는 기기 PIN으로 확인하세요"
            }
            BiometricAuth.confirm(
                this, "$name ${action.label}",
                subtitle = subtitle,
                onCancelled = { finish() },
            ) {
                // 지문 성공하면 창을 바로 닫고 동작은 뒤에서 실행한다
                // (창이 남아 있으면 투명해도 화면 전체를 덮어 터치를 막는다)
                runAction(project, zone, name, action)
                finish()
            }
            return
        }

        // 지문 확인을 못 쓰면 확인 팝업이 오조작 방지를 대신한다
        val note = when (action) {
            GceAction.SUSPEND -> "RAM 상태가 디스크에 저장되고, 다시 켤 때 그대로 복원됩니다.\n컴퓨팅 요금은 멈추고 저장된 메모리·디스크 요금만 나갑니다."
            GceAction.RESUME -> "일시정지된 인스턴스를 저장된 상태 그대로 다시 켭니다."
            GceAction.START -> "종료된 인스턴스를 새로 부팅합니다."
            GceAction.STOP -> "RAM 상태가 저장되지 않습니다. 다음 시작은 콜드 부팅입니다."
        }
        val fullNote = if (hasLocalSsd && (action == GceAction.SUSPEND || action == GceAction.STOP)) {
            note + "\n\n주의: 로컬 SSD가 붙은 인스턴스라 실행 시 로컬 SSD 데이터가 삭제됩니다."
        } else note

        AlertDialog.Builder(this)
            .setTitle("$name ${action.label}")
            .setMessage("$project · $zone\n\n$fullNote")
            .setNegativeButton("취소") { _, _ -> finish() }
            .setPositiveButton(action.label) { _, _ ->
                BiometricAuth.confirm(this, "$name ${action.label}") {
                    runAction(project, zone, name, action)
                    finish()
                }
            }
            .setOnDismissListener { if (!isFinishing) finish() }
            .setCancelable(true)
            .show()
    }

    /**
     * 동작을 백그라운드 스레드에서 실행한다. 액티비티가 닫힌 뒤에도 동작이
     * 계속되도록 앱 컨텍스트만 사용한다 (액티비티 참조 없음).
     */
    private fun runAction(project: String, zone: String, name: String, action: GceAction) {
        val appContext = applicationContext
        val hasLocalSsd = intent.getBooleanExtra(EXTRA_HAS_LOCAL_SSD, false)
        val json = CredStore.loadJson(appContext)
        if (json == null) {
            Toast.makeText(appContext, "서비스 계정이 없습니다", Toast.LENGTH_LONG).show()
            return
        }
        val sa = try {
            ServiceAccount(json)
        } catch (e: Exception) {
            Toast.makeText(appContext, "${e.message}", Toast.LENGTH_LONG).show()
            return
        }
        val inst = GceInstance(
            name = name, zone = zone, status = "", machineType = "",
            externalIp = null, internalIp = null, lastStartTimestamp = null,
            hasLocalSsd = hasLocalSsd,
        )
        // 위젯 상태 갱신이 결과 표시를 대신한다 (별도 팝업/토스트 없음)
        thread {
            try {
                GceApi(sa, project).runAction(inst, action)
                LogStore.add("$name ${action.label} 완료 (위젯)")
            } catch (e: Exception) {
                LogStore.add("$name ${action.label} 실패: ${e.message}")
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(appContext, "${action.label} 실패: ${e.message}", Toast.LENGTH_LONG).show()
                }
            } finally {
                // 상태가 바뀌었으니 모든 위젯 갱신 (이 위젯 포함)
                GceWidgetUpdater.updateAll(appContext)
            }
        }
    }
}
