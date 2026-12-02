package com.ju.gcecontrol

import android.content.Context
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat

/**
 * 전원 동작(시작/재개/일시정지/정지) 전 지문·기기 PIN 확인.
 * 안드로이드 표준 BiometricPrompt를 사용한다. 지문 정보는 앱으로 넘어오지 않고
 * 성공/실패 여부만 알려준다.
 */
object BiometricAuth {
    private val AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

    /** 지문/PIN 확인을 사용할 수 있으면 true */
    fun isAvailable(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(AUTHENTICATORS) ==
            BiometricManager.BIOMETRIC_SUCCESS

    /**
     * 확인 후 onSuccess()를 실행한다. 취소/오류 시 onCancelled()를 실행하고
     * 동작은 실행하지 않는다.
     * 지문 확인이 꺼져 있거나 기기에서 사용할 수 없으면 바로 실행한다
     * (앱을 아예 못 쓰게 만들지 않기 위해).
     */
    fun confirm(
        activity: AppCompatActivity,
        title: String,
        subtitle: String? = null,
        onCancelled: () -> Unit = {},
        onSuccess: () -> Unit,
    ) {
        if (!CredStore.isBiometricEnabled(activity)) {
            onSuccess()
            return
        }
        if (!isAvailable(activity)) {
            Toast.makeText(activity, "지문/PIN 확인을 사용할 수 없어 바로 실행합니다", Toast.LENGTH_LONG).show()
            onSuccess()
            return
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult,
                ) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    // 사용자가 취소했거나 오류 발생 시 실행하지 않음
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        Toast.makeText(activity, "확인 실패: $errString", Toast.LENGTH_LONG).show()
                    }
                    onCancelled()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle ?: "계속하려면 지문 또는 기기 PIN으로 확인하세요")
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()
        prompt.authenticate(info)
    }
}
