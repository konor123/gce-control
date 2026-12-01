package com.ju.gcecontrol

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread

/**
 * 위젯에서 동작 버튼을 탭했을 때 뜨는 확인 팝업.
 * 다이얼로그 테마의 투명 액티비티로, 확인을 눌러야만 동작이 실행된다 (오조작 방지).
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
                // 위젯 동작도 지문/PIN 확인을 거친 뒤 실행 (취소하면 실행 안 하고 팝업만 닫힘)
                BiometricAuth.confirm(this, "$name ${action.label}") {
                    runAction(project, zone, name, action)
                }
            }
            .setOnDismissListener { if (!isFinishing) finish() }
            .setCancelable(true)
            .show()
    }

    private fun runAction(project: String, zone: String, name: String, action: GceAction) {
        val json = CredStore.loadJson(this)
        if (json == null) {
            Toast.makeText(this, "서비스 계정이 없습니다", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        val sa = try {
            ServiceAccount(json)
        } catch (e: Exception) {
            Toast.makeText(this, "${e.message}", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        val inst = GceInstance(
            name = name, zone = zone, status = "", machineType = "",
            externalIp = null, internalIp = null, lastStartTimestamp = null,
            hasLocalSsd = intent.getBooleanExtra(EXTRA_HAS_LOCAL_SSD, false),
        )
        Toast.makeText(this, "$name ${action.label} 중…", Toast.LENGTH_SHORT).show()
        thread {
            try {
                GceApi(sa, project).runAction(inst, action)
                LogStore.add("$name ${action.label} 완료 (위젯)")
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        Toast.makeText(this, "$name ${action.label} 완료", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                LogStore.add("$name ${action.label} 실패: ${e.message}")
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        Toast.makeText(this, "${action.label} 실패: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            } finally {
                // 상태가 바뀌었으니 모든 위젯 갱신 (이 위젯 포함)
                GceWidgetUpdater.updateAll(this)
                runOnUiThread { finish() }
            }
        }
    }
}
