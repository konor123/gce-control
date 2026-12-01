package com.ju.gcecontrol

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    private lateinit var infoText: TextView
    private lateinit var projectEdit: EditText

    private val pickJson = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val text = contentResolver.openInputStream(uri)
                ?.readBytes()?.toString(Charsets.UTF_8)
                ?: throw IllegalStateException("파일을 읽을 수 없습니다")
            // 저장 전에 형식 검증 — 잘못된 파일을 넣고 메인에서 헤매지 않도록
            val sa = ServiceAccount(text)
            CredStore.saveJson(this, text)
            GceAuth.invalidate()
            LogStore.add("서비스 계정 가져옴: ${sa.clientEmail}")
            toast("가져오기 완료: ${sa.clientEmail}")
            updateInfo()
        } catch (e: Exception) {
            toast("가져오기 실패: ${e.message}")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        infoText = findViewById(R.id.saInfoText)
        projectEdit = findViewById(R.id.projectEdit)
        projectEdit.setText(CredStore.projectOverride(this))

        val biometricSwitch = findViewById<Switch>(R.id.biometricSwitch)
        biometricSwitch.isChecked = CredStore.isBiometricEnabled(this)
        biometricSwitch.setOnCheckedChangeListener { _, checked ->
            CredStore.setBiometricEnabled(this, checked)
            if (checked && !BiometricAuth.isAvailable(this)) {
                Toast.makeText(
                    this,
                    "이 기기에서 지문/PIN 확인을 사용할 수 없어 동작이 바로 실행됩니다",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        findViewById<Button>(R.id.importButton).setOnClickListener {
            pickJson.launch(arrayOf("application/json", "application/octet-stream", "*/*"))
        }
        findViewById<Button>(R.id.saveProjectButton).setOnClickListener {
            CredStore.setProjectOverride(this, projectEdit.text.toString())
            toast("프로젝트를 저장했습니다")
            updateInfo()
        }
        findViewById<Button>(R.id.clearButton).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("자격증명 삭제")
                .setMessage("저장된 서비스 계정 JSON과 프로젝트 설정을 지웁니다.")
                .setNegativeButton("취소", null)
                .setPositiveButton("삭제") { _, _ ->
                    CredStore.clear(this)
                    projectEdit.setText("")
                    updateInfo()
                    toast("삭제했습니다")
                }
                .show()
        }
        updateInfo()
    }

    private fun updateInfo() {
        val json = CredStore.loadJson(this)
        if (json == null) {
            infoText.text = "저장된 서비스 계정이 없습니다."
            return
        }
        try {
            val sa = ServiceAccount(json)
            val override = CredStore.projectOverride(this)
            infoText.text = buildString {
                append("계정: ${sa.clientEmail}\n")
                append("JSON의 프로젝트: ${sa.projectId}\n")
                append("사용 중인 프로젝트: ${override.ifEmpty { sa.projectId }}")
                if (override.isNotEmpty()) append(" (직접 지정)")
            }
        } catch (e: Exception) {
            infoText.text = "JSON 오류: ${e.message}"
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }
}
