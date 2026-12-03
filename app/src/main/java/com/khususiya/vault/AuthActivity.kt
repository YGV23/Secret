package com.khususiya.vault

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat

class AuthActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_RETURN_RESULT_ONLY = "return_result_only"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_auth)

        val authInput = findViewById<EditText>(R.id.authInput)
        val btnUnlock = findViewById<Button>(R.id.btnUnlock)
        val btnBiometric = findViewById<Button>(R.id.btnBiometric)

        btnUnlock.setOnClickListener {
            val entered = authInput.text.toString().trim()
            if (VaultManager.verifyCredential(this, entered)) {
                onAuthenticated()
            } else {
                Toast.makeText(this, "رمز المرور غير صحيح", Toast.LENGTH_SHORT).show()
            }
        }

        btnBiometric.setOnClickListener { showBiometricPrompt() }

        if (canUseBiometric()) {
            showBiometricPrompt()
        }
    }

    private fun canUseBiometric(): Boolean {
        val mgr = BiometricManager.from(this)
        return mgr.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    private fun showBiometricPrompt() {
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                onAuthenticated()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                Toast.makeText(this@AuthActivity, errString, Toast.LENGTH_SHORT).show()
            }
        })

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("تأكيد الهوية - خصوصية")
            .setSubtitle("استخدم بصمة الهاتف للوصول إلى ملفاتك")
            .setNegativeButtonText("إلغاء")
            .build()

        prompt.authenticate(info)
    }

    private fun onAuthenticated() {
        VaultManager.markSessionUnlocked()
        if (intent.getBooleanExtra(EXTRA_RETURN_RESULT_ONLY, false)) {
            setResult(Activity.RESULT_OK)
            finish()
        } else {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
    }
}
