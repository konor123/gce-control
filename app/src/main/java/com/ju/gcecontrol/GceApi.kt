package com.ju.gcecontrol

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class GceInstance(
    val name: String,
    val zone: String,          // 예: asia-northeast3-a
    val status: String,        // RUNNING / SUSPENDED / TERMINATED / PROVISIONING ...
    val machineType: String,   // 예: e2-medium
    val externalIp: String?,
    val internalIp: String?,
    val lastStartTimestamp: String?,
    val hasLocalSsd: Boolean = false,
)

enum class GceAction(val path: String, val label: String) {
    START("start", "시작"),
    RESUME("resume", "재개"),
    SUSPEND("suspend", "일시정지"),
    STOP("stop", "정지"),
}

/**
 * Compute Engine REST API (v1) 클라이언트.
 * https://compute.googleapis.com/compute/v1/projects/{project}/...
 */
class GceApi(private val sa: ServiceAccount, private val project: String) {

    private fun token(): String = GceAuth.accessToken(sa)

    /** 프로젝트 전체 영역의 인스턴스를 한 번에 조회한다 (aggregated list, 페이지네이션 포함). */
    fun listInstances(): List<GceInstance> {
        val result = mutableListOf<GceInstance>()
        var pageToken: String? = null
        while (true) {
            var url = "$BASE/projects/${enc(project)}/aggregated/instances"
            if (pageToken != null) url += "?pageToken=${enc(pageToken)}"
            val j = request("GET", url)
            collectInstances(j, result)
            pageToken = j.optString("nextPageToken").ifEmpty { null } ?: break
        }
        return result.sortedWith(compareBy({ it.zone }, { it.name }))
    }

    private fun collectInstances(j: JSONObject, result: MutableList<GceInstance>) {
        val items = j.optJSONObject("items") ?: return
        val zoneKeys = items.keys()
        while (zoneKeys.hasNext()) {
            val zoneKey = zoneKeys.next() // "zones/asia-northeast3-a"
            val zoneObj = items.getJSONObject(zoneKey)
            val arr = zoneObj.optJSONArray("instances") ?: continue
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val zone = o.optString("zone").substringAfterLast('/')
                    .ifEmpty { zoneKey.removePrefix("zones/") }
                var extIp: String? = null
                var intIp: String? = null
                val nics = o.optJSONArray("networkInterfaces")
                if (nics != null && nics.length() > 0) {
                    val nic = nics.getJSONObject(0)
                    intIp = nic.optString("networkIP").ifEmpty { null }
                    val acs = nic.optJSONArray("accessConfigs")
                    if (acs != null && acs.length() > 0) {
                        extIp = acs.getJSONObject(0).optString("natIP").ifEmpty { null }
                    }
                }
                var hasLocalSsd = false
                val disks = o.optJSONArray("disks")
                if (disks != null) {
                    for (d in 0 until disks.length()) {
                        val diskType = disks.getJSONObject(d).optString("type")
                            .substringAfterLast('/')
                        if (diskType == "local-ssd") { hasLocalSsd = true; break }
                    }
                }
                result.add(
                    GceInstance(
                        name = o.optString("name"),
                        zone = zone,
                        status = o.optString("status"),
                        machineType = o.optString("machineType").substringAfterLast('/'),
                        externalIp = extIp,
                        internalIp = intIp,
                        lastStartTimestamp = o.optString("lastStartTimestamp").ifEmpty { null },
                        hasLocalSsd = hasLocalSsd,
                    )
                )
            }
        }
    }

    /**
     * 인스턴스 동작 실행 후 반환된 zone operation이 DONE이 될 때까지 폴링한다.
     * 실패하면 Google이 준 오류 메시지로 예외를 던진다.
     */
    fun runAction(inst: GceInstance, action: GceAction, timeoutMs: Long = 120_000) {
        var url = "$BASE/projects/${enc(project)}/zones/${enc(inst.zone)}" +
            "/instances/${enc(inst.name)}/${action.path}"
        // 로컬 SSD가 있는 인스턴스는 stop/suspend 시 discardLocalSsd 지정을 요구한다 (데이터 삭제됨)
        if (inst.hasLocalSsd && (action == GceAction.STOP || action == GceAction.SUSPEND)) {
            url += "?discardLocalSsd=true"
        }
        // 공식 스펙상 이 메서드들은 요청 본문이 비어 있어야 한다 — 본문 없이 POST한다
        val op = request("POST", url)
        val opName = op.optString("name")
        if (opName.isEmpty() || op.optString("status") == "DONE") {
            checkOperationError(op)
            return
        }
        val opUrl = "$BASE/projects/${enc(project)}/zones/${enc(inst.zone)}" +
            "/operations/${enc(opName)}"
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(3_000)
            val cur = request("GET", opUrl)
            if (cur.optString("status") == "DONE") {
                checkOperationError(cur)
                return
            }
        }
        throw IllegalStateException("작업 시간 초과 (${timeoutMs / 1000}초) — 상태는 새로고침으로 확인하세요")
    }

    private fun checkOperationError(op: JSONObject) {
        val err = op.optJSONObject("error") ?: return
        val errors = err.optJSONArray("errors") ?: return
        if (errors.length() > 0) {
            val e = errors.getJSONObject(0)
            throw IllegalStateException(
                "Google 오류 [${e.optString("code")}]: ${e.optString("message")}"
            )
        }
    }

    private fun request(method: String, url: String, body: String? = null): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 20_000
        conn.readTimeout = 30_000
        conn.setRequestProperty("Authorization", "Bearer ${token()}")
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.readBytes()?.toString(Charsets.UTF_8).orEmpty()
        if (code !in 200..299) {
            throw IllegalStateException(apiErrorMessage(code, text))
        }
        return if (text.isBlank()) JSONObject() else JSONObject(text)
    }

    private fun apiErrorMessage(code: Int, text: String): String {
        return try {
            val e = JSONObject(text).getJSONObject("error")
            val msg = e.optString("message")
            val status = e.optString("status")
            "API 오류 (HTTP $code${if (status.isNotEmpty()) ", $status" else ""}): $msg"
        } catch (_: Exception) {
            "API 오류 (HTTP $code): ${text.take(300)}"
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    companion object {
        private const val BASE = "https://compute.googleapis.com/compute/v1"
    }
}
