package cl.labi.cedulanfc.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

object PseudonymousId {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "cedula_nfc_local_hmac_v1"

    fun generate(subject: String): String {
        val normalized = subject.uppercase().filter { it.isLetterOrDigit() }
        require(normalized.isNotBlank()) { "No existe un identificador para tokenizar" }

        val mac = Mac.getInstance("HmacSHA256")
        mac.init(loadOrCreateKey())
        return mac.doFinal(normalized.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    private fun loadOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
                )
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build(),
            )
            generateKey()
        }
    }
}
