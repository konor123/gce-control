package com.ju.gcecontrol

import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec

/**
 * 서비스 계정 OAuth2 (JWT bearer) 플로우:
 * private_key로 RS256 JWT를 서명해 Google 토큰 엔드포인트와 교환한다.
 * 별도 라이브러리 없이 JDK 표준 API만 사용한다.
 */
object GceAuth {
    private const val SCOPE = "https://www.googleapis.com/auth/compute"

    @Volatile private var cachedToken: String? = null
    @Volatile private var cachedForEmail: String? = null
    @Volatile private var expiresAtMs: Long = 0

    fun invalidate() {
        cachedToken = null
        cachedForEmail = null
        expiresAtMs = 0
    }

    /** 유효한 액세스 토큰 반환 (만료 60초 전까지는 캐시 재사용). 실패 시 예외. */
    @Synchronized
    fun accessToken(sa: ServiceAccount): String {
        val now = System.currentTimeMillis()
        val t = cachedToken
        if (t != null && cachedForEmail == sa.clientEmail && now < expiresAtMs - 60_000) {
            return t
        }
        val jwt = buildJwt(sa, now / 1000)
        val body = "grant_type=" + URLEncoder.encode(
            "urn:ietf:params:oauth:grant-type:jwt-bearer", "UTF-8"
        ) + "&assertion=" + URLEncoder.encode(jwt, "UTF-8")

        val conn = URL(sa.tokenUri).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.readBytes()?.toString(Charsets.UTF_8).orEmpty()
        if (code !in 200..299) {
            throw IllegalStateException("토큰 발급 실패 (HTTP $code): ${shorten(text)}")
        }
        val j = JSONObject(text)
        val token = j.getString("access_token")
        val expiresIn = j.optLong("expires_in", 3600)
        cachedToken = token
        cachedForEmail = sa.clientEmail
        expiresAtMs = now + expiresIn * 1000
        return token
    }

    private fun buildJwt(sa: ServiceAccount, nowSec: Long): String {
        val header = JSONObject()
            .put("alg", "RS256")
            .put("typ", "JWT")
            .toString()
        val claim = JSONObject()
            .put("iss", sa.clientEmail)
            .put("scope", SCOPE)
            .put("aud", sa.tokenUri)
            .put("iat", nowSec)
            .put("exp", nowSec + 3600)
            .toString()
        val enc = Base64.NO_WRAP or Base64.NO_PADDING or Base64.URL_SAFE
        val h = Base64.encodeToString(header.toByteArray(Charsets.UTF_8), enc)
        val c = Base64.encodeToString(claim.toByteArray(Charsets.UTF_8), enc)
        val signingInput = "$h.$c"

        val keyBytes = Base64.decode(
            sa.privateKeyPem
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replace("\\s".toRegex(), ""),
            Base64.DEFAULT
        )
        val key = KeyFactory.getInstance("RSA")
            .generatePrivate(PKCS8EncodedKeySpec(keyBytes))
        val sig = Signature.getInstance("SHA256withRSA")
        sig.initSign(key)
        sig.update(signingInput.toByteArray(Charsets.UTF_8))
        val s = Base64.encodeToString(sig.sign(), enc)
        return "$signingInput.$s"
    }

    private fun shorten(s: String, max: Int = 300): String =
        if (s.length > max) s.substring(0, max) + "…" else s
}
