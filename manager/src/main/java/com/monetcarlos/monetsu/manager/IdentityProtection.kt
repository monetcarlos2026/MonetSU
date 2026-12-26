package com.monetcarlos.monetsu.manager

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import java.util.UUID
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.monetcarlos.monetsu.manager.R

internal class IdentityProtection(private val activity: LocalizedActivity) {
    private class Attempt(val action: () -> Unit) {
        var signal: CancellationSignal? = null
        var credential: ActivityResultLauncher<Intent>? = null
        var timeout: Runnable? = null
        var fallbackUsed = false
    }

    private val handler = Handler(Looper.getMainLooper())
    private var current: Attempt? = null
    private fun alive() = !activity.isFinishing && !activity.isDestroyed

    fun run(required: Boolean = enabled(), action: () -> Unit) {
        if (!alive()) return
        if (!required) {
            action()
            return
        }
        if (current != null) {
            toast(R.string.ms_identity_busy)
            return
        }
        val attempt = Attempt(action)
        current = attempt
        val timeout = Runnable {
            if (current === attempt) {
                clear(attempt)
                if (alive()) toast(R.string.ms_identity_retry)
            }
        }
        attempt.timeout = timeout
        handler.postDelayed(timeout, 120_000L)

        val manager = activity.getSystemService(BiometricManager::class.java)
        val credential = BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val biometric = BiometricManager.Authenticators.BIOMETRIC_STRONG
        val authenticators = if (credentialOnly() || !canAuthenticate(manager, biometric)) {
            credential
        } else biometric or credential
        if (!canAuthenticate(manager, authenticators)) {
            confirmCredential(attempt)
            return
        }
        val signal = CancellationSignal()
        attempt.signal = signal
        try {
            BiometricPrompt.Builder(activity)
                .setTitle(activity.getString(R.string.ms_identity_required))
                .setAllowedAuthenticators(authenticators)
                .setConfirmationRequired(true)
                .build()
                .authenticate(signal, activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        if (current !== attempt || attempt.signal !== signal) return
                        attempt.signal = null
                        complete(attempt)
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (current !== attempt || attempt.signal !== signal) return
                        attempt.signal = null
                        if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED) {
                            clear(attempt)
                            return
                        }
                        Log.w("IdentityProtection", "Biometric verification error: $errorCode")
                        // User cancellation never initiates another prompt. A
                        // hardware/ROM failure can fall back to system credentials.
                        confirmCredential(attempt)
                    }
                })
        } catch (error: RuntimeException) {
            Log.w("IdentityProtection", "Biometric prompt unavailable: ${error.javaClass.simpleName}")
            if (current === attempt) confirmCredential(attempt)
        }
    }

    private fun canAuthenticate(manager: BiometricManager?, modes: Int): Boolean =
        runCatching { manager?.canAuthenticate(modes) == BiometricManager.BIOMETRIC_SUCCESS }
            .getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun confirmCredential(attempt: Attempt) {
        if (current !== attempt || !alive()) {
            clear(attempt)
            return
        }
        // An old biometric callback must not authorize the new credential request.
        val signal = attempt.signal
        attempt.signal = null
        runCatching { signal?.cancel() }
        if (attempt.fallbackUsed) {
            clear(attempt)
            toast(R.string.ms_identity_retry)
            return
        }
        attempt.fallbackUsed = true
        val manager = activity.getSystemService(KeyguardManager::class.java)
        if (manager == null || !runCatching { manager.isDeviceSecure }.getOrDefault(false)) {
            clear(attempt)
            toast(R.string.ms_identity_unavailable)
            return
        }
        try {
            val intent = manager.createConfirmDeviceCredentialIntent(
                activity.getString(R.string.ms_identity_required),
                activity.getString(R.string.ms_identity_hint)
            )
            if (intent == null) {
                clear(attempt)
                toast(R.string.ms_identity_unavailable)
                return
            }
            // A unique registry key binds the result to exactly this action.
            // Rotation, timeout, cancellation and stale results cannot authorize
            // another action, nor may they turn off authentication.
            val launcher = activity.activityResultRegistry.register(
                "monetsu_identity_${UUID.randomUUID()}", ActivityResultContracts.StartActivityForResult()
            ) { result ->
                if (current !== attempt) return@register
                if (result.resultCode == Activity.RESULT_OK) complete(attempt)
                else clear(attempt)
            }
            attempt.credential = launcher
            launcher.launch(intent)
        } catch (error: RuntimeException) {
            Log.w("IdentityProtection", "Device credential prompt unavailable: ${error.javaClass.simpleName}")
            clear(attempt)
            toast(R.string.ms_identity_retry)
        }
    }

    private fun complete(attempt: Attempt) {
        if (current !== attempt) return
        clear(attempt)
        if (alive()) attempt.action()
    }

    private fun clear(attempt: Attempt) {
        if (current !== attempt) return
        current = null
        attempt.timeout?.let(handler::removeCallbacks)
        val signal = attempt.signal
        attempt.signal = null
        runCatching { signal?.cancel() }
        attempt.credential?.unregister()
        attempt.credential = null
    }

    private fun toast(message: Int) {
        if (alive()) Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
    }

    fun dispose() {
        current?.let(::clear)
    }

    companion object {
        private const val KEY = "require_identity_for_actions"
        private const val CREDENTIAL_ONLY = "identity_credential_only"
        fun enabled(): Boolean = MonetSUSettings.getPreferences().getBoolean(KEY, false)
        fun setEnabled(enabled: Boolean) {
            MonetSUSettings.getPreferences().edit().putBoolean(KEY, enabled).apply()
        }
        fun credentialOnly(): Boolean = MonetSUSettings.getPreferences().getBoolean(CREDENTIAL_ONLY, false)
        fun setCredentialOnly(value: Boolean) {
            MonetSUSettings.getPreferences().edit().putBoolean(CREDENTIAL_ONLY, value).apply()
        }
    }
}

class SecurityActivity : SubpageActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showSubpage {
            ShakeGuide(lifecycle, R.string.ms_security, R.string.ms_identity_hint)
            var enabled by remember { mutableStateOf(IdentityProtection.enabled()) }
            var credentialOnly by remember { mutableStateOf(IdentityProtection.credentialOnly()) }
            Page(stringResource(R.string.ms_security), ::returnToParent) {
                Block {
                    Row(Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Label(stringResource(R.string.ms_identity_required), 17, weight = FontWeight.Medium)
                            Label(stringResource(R.string.ms_identity_hint), 13, muted())
                        }
                        Switch(enabled, stringResource(R.string.ms_identity_required), optimistic = false) { value ->
                            identity.run(required = true) {
                                IdentityProtection.setEnabled(value)
                                enabled = value
                            }
                        }
                    }
                    Rule()
                    Row(Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Label(stringResource(R.string.ms_identity_credential_only), 17, weight = FontWeight.Medium)
                            Label(stringResource(R.string.ms_identity_credential_only_hint), 13, muted())
                        }
                        Switch(credentialOnly, stringResource(R.string.ms_identity_credential_only)) { value ->
                            IdentityProtection.setCredentialOnly(value)
                            credentialOnly = value
                        }
                    }
                    Rule()
                    Line(stringResource(R.string.ms_identity_system_settings),
                        stringResource(R.string.ms_identity_unavailable)) {
                        runCatching { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
                            .onFailure { Toast.makeText(this@SecurityActivity, R.string.ms_identity_unavailable, Toast.LENGTH_LONG).show() }
                    }
                }
                Label(stringResource(R.string.ms_identity_scope_hint), 13, muted(),
                    modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}
