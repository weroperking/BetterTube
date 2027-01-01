package com.bettertube.app.util

import android.content.Context
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.bettertube.app.util.PreferenceUtil.getBoolean
import com.bettertube.app.util.PreferenceUtil.getString
import com.bettertube.app.util.PreferenceUtil.updateBoolean
import com.bettertube.app.util.PreferenceUtil.updateString
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class VaultSecurityState(
    val hasPin: Boolean = false,
    val passwordEnabled: Boolean = false,
    val biometricEnabled: Boolean = false,
    val securityEmail: String = "",
    val onboardingCompleted: Boolean = false,
)

object VaultSecurityUtil {
    private const val SALT_BYTES = 16
    private const val PBKDF2_ITERATIONS = 10_000
    private const val KEY_LENGTH_BITS = 256

    private val _state = MutableStateFlow(readCurrentState())
    val state: StateFlow<VaultSecurityState> = _state.asStateFlow()

    private fun readCurrentState(): VaultSecurityState {
        val hasPin = VAULT_PIN_HASH.getString().isNotBlank() && VAULT_PIN_SALT.getString().isNotBlank()
        val onboardingCompleted = VAULT_ONBOARDING_COMPLETED.getBoolean(hasPin)
        return VaultSecurityState(
            hasPin = hasPin,
            passwordEnabled = if (hasPin) VAULT_PASSWORD_ENABLED.getBoolean(true) else false,
            biometricEnabled = VAULT_BIOMETRIC_ENABLED.getBoolean(true),
            securityEmail = VAULT_SECURITY_EMAIL.getString(""),
            onboardingCompleted = onboardingCompleted,
        )
    }

    fun refresh() {
        _state.value = readCurrentState()
    }

    fun isFirstOpen(): Boolean = !readCurrentState().hasPin

    fun isOnboardingPending(): Boolean = !readCurrentState().onboardingCompleted

    fun isLockRequired(): Boolean {
        val current = readCurrentState()
        return current.hasPin && current.passwordEnabled
    }

    fun savePin(pin: String) {
        require(pin.length == 4 && pin.all { it.isDigit() }) { "PIN must be 4 digits" }
        val appCtx = com.bettertube.app.App.context
        VaultCryptoEngine.initializeOrRewrapWithPin(appCtx, pin)
        VaultEccMirror.ensureIdentityWithPin(appCtx, pin)
        val salt = ByteArray(SALT_BYTES).apply { SecureRandom().nextBytes(this) }
        val hash = derivePinHash(pin, salt)
        VAULT_PIN_SALT.updateString(Base64.encodeToString(salt, Base64.NO_WRAP))
        VAULT_PIN_HASH.updateString(Base64.encodeToString(hash, Base64.NO_WRAP))
        VAULT_PASSWORD_ENABLED.updateBoolean(true)
        _state.update { it.copy(hasPin = true, passwordEnabled = true) }
    }

    fun recordRestoredPinVerifier(pin: String) {
        require(pin.length == 4 && pin.all { it.isDigit() }) { "PIN must be 4 digits" }
        val salt = ByteArray(SALT_BYTES).apply { SecureRandom().nextBytes(this) }
        val hash = derivePinHash(pin, salt)
        VAULT_PIN_SALT.updateString(Base64.encodeToString(salt, Base64.NO_WRAP))
        VAULT_PIN_HASH.updateString(Base64.encodeToString(hash, Base64.NO_WRAP))
        VAULT_PASSWORD_ENABLED.updateBoolean(true)
        VAULT_ONBOARDING_COMPLETED.updateBoolean(true)
        _state.update {
            it.copy(
                hasPin = true,
                passwordEnabled = true,
                onboardingCompleted = true,
            )
        }
    }

    fun verifyPin(pin: String): Boolean {
        if (pin.length != 4 || !pin.all { it.isDigit() }) return false
        val appCtx = com.bettertube.app.App.context
        if (VaultCryptoEngine.hasMasterKeyConfigured(appCtx)) {
            val unwrapped = VaultCryptoEngine.unlockWithPin(appCtx, pin)
            if (unwrapped) {
                VaultEccMirror.ensureIdentityWithPin(appCtx, pin)
                return true
            }
            return false
        }
        val encodedSalt = VAULT_PIN_SALT.getString()
        val encodedHash = VAULT_PIN_HASH.getString()
        if (encodedSalt.isBlank() || encodedHash.isBlank()) return false
        val salt = runCatching { Base64.decode(encodedSalt, Base64.NO_WRAP) }.getOrNull() ?: return false
        val expectedHash =
            runCatching { Base64.decode(encodedHash, Base64.NO_WRAP) }.getOrNull() ?: return false
        val actualHash = derivePinHash(pin, salt)
        val matched = MessageDigest.isEqual(expectedHash, actualHash)
        if (matched) {
            // Upgrade legacy PIN-only vault to full VMK key wrapping + ECC identity
            VaultCryptoEngine.initializeOrRewrapWithPin(appCtx, pin)
            VaultEccMirror.ensureIdentityWithPin(appCtx, pin)
        }
        return matched
    }

    fun onBiometricUnlocked(): Boolean =
        VaultCryptoEngine.unlockWithDeviceKeystore(com.bettertube.app.App.context)

    fun setPasswordEnabled(enabled: Boolean) {
        VAULT_PASSWORD_ENABLED.updateBoolean(enabled)
        VaultCryptoEngine.syncKeystoreConvenienceState(
            biometricEnabled = _state.value.biometricEnabled,
            passwordEnabled = enabled,
        )
        _state.update { it.copy(passwordEnabled = enabled && it.hasPin) }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        VAULT_BIOMETRIC_ENABLED.updateBoolean(enabled)
        VaultCryptoEngine.syncKeystoreConvenienceState(
            biometricEnabled = enabled,
            passwordEnabled = _state.value.passwordEnabled,
        )
        _state.update { it.copy(biometricEnabled = enabled) }
    }

    fun setSecurityEmail(email: String) {
        val cleaned = email.trim()
        VAULT_SECURITY_EMAIL.updateString(cleaned)
        _state.update { it.copy(securityEmail = cleaned) }
    }

    fun setOnboardingCompleted(completed: Boolean) {
        VAULT_ONBOARDING_COMPLETED.updateBoolean(completed)
        _state.update { it.copy(onboardingCompleted = completed) }
    }

    fun matchesSecurityEmail(candidate: String): Boolean {
        val saved = VAULT_SECURITY_EMAIL.getString("").trim()
        return saved.isNotBlank() && saved.equals(candidate.trim(), ignoreCase = true)
    }

    fun canAuthenticateBiometric(context: Context): Boolean {
        val authenticators =
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
        return BiometricManager.from(context).canAuthenticate(authenticators) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    fun showBiometricPrompt(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        onAuthenticated: () -> Unit,
        onError: (String) -> Unit,
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val callback =
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) {
                    onAuthenticated()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                            errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                            errorCode != BiometricPrompt.ERROR_CANCELED
                    ) {
                        onError(errString.toString())
                    }
                }
            }
        val prompt = BiometricPrompt(activity, executor, callback)
        val promptInfo =
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setNegativeButtonText(negativeButtonText)
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
                .build()
        prompt.authenticate(promptInfo)
    }

    private fun derivePinHash(pin: String, salt: ByteArray): ByteArray {
        return runCatching {
                val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            }
            .getOrElse {
                val digest = MessageDigest.getInstance("SHA-256")
                digest.update(salt)
                digest.digest(pin.toByteArray(Charsets.UTF_8))
            }
    }
}
