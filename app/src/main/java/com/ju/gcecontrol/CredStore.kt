package com.ju.gcecontrol

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * 서비스 계정 JSON 보관.
 * 파일은 앱 전용 내부 저장소(filesDir)에 저장된다 — 안드로이드 샌드박스가 보호하므로
 * 루팅되지 않은 폰에서는 다른 앱이 읽을 수 없다. 기기 백업에는 포함하지 않는다(manifest).
 */
object CredStore {
    private const val FILE_NAME = "service-account.json"
    private const val PREFS = "gcecontrol"
    private const val KEY_PROJECT_OVERRIDE = "project_override"
    private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"

    fun saveJson(context: Context, json: String) {
        File(context.filesDir, FILE_NAME).writeText(json)
    }

    fun loadJson(context: Context): String? {
        val f = File(context.filesDir, FILE_NAME)
        return if (f.exists()) f.readText() else null
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE_NAME).delete()
        prefs(context).edit().remove(KEY_PROJECT_OVERRIDE).apply()
        GceAuth.invalidate()
    }

    fun hasCredentials(context: Context): Boolean = loadJson(context) != null

    fun projectOverride(context: Context): String =
        prefs(context).getString(KEY_PROJECT_OVERRIDE, "")?.trim().orEmpty()

    fun setProjectOverride(context: Context, value: String) {
        prefs(context).edit().putString(KEY_PROJECT_OVERRIDE, value.trim()).apply()
    }

    /** 전원 동작 전 지문/PIN 확인 여부 (기본 켜짐) */
    fun isBiometricEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BIOMETRIC_ENABLED, true)

    fun setBiometricEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** 서비스 계정 JSON 파싱 결과. 유효하지 않으면 예외 메시지에 이유를 담는다. */
class ServiceAccount(jsonText: String) {
    val projectId: String
    val clientEmail: String
    val privateKeyPem: String
    val tokenUri: String

    init {
        val j = JSONObject(jsonText)
        val type = j.optString("type")
        require(type == "service_account") { "서비스 계정 키 파일이 아닙니다 (type=$type)" }
        projectId = j.optString("project_id")
        clientEmail = j.optString("client_email")
        privateKeyPem = j.optString("private_key")
        tokenUri = j.optString("token_uri", "https://oauth2.googleapis.com/token")
            .ifEmpty { "https://oauth2.googleapis.com/token" }
        require(projectId.isNotEmpty()) { "project_id가 없습니다" }
        require(clientEmail.isNotEmpty()) { "client_email이 없습니다" }
        require(privateKeyPem.contains("PRIVATE KEY")) { "private_key가 없습니다" }
    }
}
