package fi.sakky.wilmafast

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts the Wilma username/password with an Android Keystore AES-256-GCM
 * key. Only ciphertext is written to SharedPreferences; the legacy plaintext
 * keys are migrated and removed on first read.
 *
 * Every method here touches the Keystore and must only be called from a
 * background dispatcher.
 */
object SecureCredentials {
    private const val KEY_ALIAS = "rulma.credentials.v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KEY_STORE = "AndroidKeyStore"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    private const val PREF_USER = "username"
    private const val PREF_PASS = "password"
    private const val PREF_ENC_USER = "enc_username"
    private const val PREF_ENC_PASS = "enc_password"

    data class Credentials(val username: String, val password: String)

    fun load(prefs: SharedPreferences): Credentials {
        val encUser = prefs.getString(PREF_ENC_USER, null)
        val encPass = prefs.getString(PREF_ENC_PASS, null)

        if (encUser != null || encPass != null) {
            val user = encUser?.let(::decryptOrNull).orEmpty()
            val pass = encPass?.let(::decryptOrNull).orEmpty()
            if (user.isEmpty() && encUser != null) {
                prefs.edit().remove(PREF_ENC_USER).apply()
            }
            if (pass.isEmpty() && encPass != null) {
                prefs.edit().remove(PREF_ENC_PASS).apply()
            }
            return Credentials(user, pass)
        }

        // One-time migration from the older plaintext format. Remove the
        // plaintext keys even if the Keystore write fails: keeping a password
        // in cleartext is worse than asking the user to sign in again.
        val legacyUser = prefs.getString(PREF_USER, "").orEmpty()
        val legacyPass = prefs.getString(PREF_PASS, "").orEmpty()
        if (legacyUser.isNotEmpty() || legacyPass.isNotEmpty()) {
            save(prefs, legacyUser, legacyPass)
            prefs.edit()
                .remove(PREF_USER)
                .remove(PREF_PASS)
                .apply()
        }
        return Credentials(legacyUser, legacyPass)
    }

    /** Returns true when both values were encrypted and persisted. */
    fun save(prefs: SharedPreferences, username: String, password: String): Boolean {
        if (username.isEmpty() && password.isEmpty()) {
            clear(prefs)
            return true
        }
        return runCatching {
            val editor = prefs.edit()
            editor.putString(PREF_ENC_USER, encrypt(username))
            editor.putString(PREF_ENC_PASS, encrypt(password))
            editor.remove(PREF_USER)
            editor.remove(PREF_PASS)
            editor.apply()
            true
        }.getOrDefault(false)
    }

    fun clear(prefs: SharedPreferences) {
        prefs.edit()
            .remove(PREF_ENC_USER)
            .remove(PREF_ENC_PASS)
            .remove(PREF_USER)
            .remove(PREF_PASS)
            .apply()
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val packed = cipher.iv + ciphertext
        return Base64.encodeToString(packed, Base64.NO_WRAP)
    }

    private fun decryptOrNull(packed: String): String? = runCatching {
        val bytes = Base64.decode(packed, Base64.NO_WRAP)
        require(bytes.size > IV_BYTES)
        val iv = bytes.copyOfRange(0, IV_BYTES)
        val ciphertext = bytes.copyOfRange(IV_BYTES, bytes.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
        String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }.getOrNull()

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEY_STORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)
            ?.secretKey
            ?.let { return it }

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            KEY_STORE
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
