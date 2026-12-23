package it.example.docscan

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Verifica che a usare il telefono sia il proprietario, con impronta, volto o PIN.
 * Va creata insieme all'Activity, perché registra i suoi risultati.
 *
 * @param strings Context nella lingua dell'app
 */
class IdentityCheck(private val activity: FragmentActivity, private val strings: () -> Context) {

    private companion object {
        /** Impronta, volto o blocco schermo del telefono, combinazione che funziona su tutte le versioni supportate. */
        const val AUTHENTICATORS =
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    }

    /** Creata in [attach], come chiede androidx.biometric, per sopravvivere alle rotazioni. */
    private lateinit var biometricPrompt: BiometricPrompt

    /** Cosa fare quando l'identità è verificata: sbloccare, o accendere il blocco. */
    private var onAuthenticated: (() -> Unit)? = null

    /**
     * Conferma del blocco schermo di sistema, per Android 9 e precedenti. Su
     * quelle versioni la finestra dell'impronta di androidx.biometric può
     * richiedere un tema AppCompat, che questa app non usa.
     */
    private val confirmCredential = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) onAuthenticated?.invoke()
        onAuthenticated = null
    }

    /** Da chiamare in onCreate. */
    fun attach() {
        biometricPrompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onAuthenticated?.invoke()
                    onAuthenticated = null
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onAuthenticated = null
                }
            },
        )
    }

    /** Vero se il telefono non ha più un blocco schermo né un'impronta. */
    fun noneEnrolled(): Boolean =
        BiometricManager.from(activity).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED

    /**
     * Chiede impronta, volto o PIN e poi esegue [then]. Se il telefono non ha un
     * blocco schermo non c'è modo di verificare l'identità: compare un
     * messaggio e non succede altro.
     */
    fun confirm(then: () -> Unit) {
        val texts = strings()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val keyguard = activity.getSystemService(KeyguardManager::class.java)
            @Suppress("DEPRECATION")
            val intent = keyguard?.takeIf { it.isDeviceSecure }?.createConfirmDeviceCredentialIntent(
                texts.getString(R.string.lock_prompt_title),
                texts.getString(R.string.lock_prompt_subtitle),
            )
            if (intent == null) {
                Toast.makeText(activity, texts.getString(R.string.msg_lock_unavailable), Toast.LENGTH_LONG).show()
                return
            }
            onAuthenticated = then
            confirmCredential.launch(intent)
            return
        }
        if (BiometricManager.from(activity).canAuthenticate(AUTHENTICATORS) != BiometricManager.BIOMETRIC_SUCCESS) {
            Toast.makeText(activity, texts.getString(R.string.msg_lock_unavailable), Toast.LENGTH_LONG).show()
            return
        }
        onAuthenticated = then
        biometricPrompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(texts.getString(R.string.lock_prompt_title))
                .setSubtitle(texts.getString(R.string.lock_prompt_subtitle))
                .setAllowedAuthenticators(AUTHENTICATORS)
                .build(),
        )
    }
}
