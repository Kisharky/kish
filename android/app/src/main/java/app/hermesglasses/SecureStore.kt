package app.hermesglasses

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Small settings store. Values are encrypted with a key that never leaves the phone's Keystore. */
class SecureStore(context: Context) : Store {
    private val prefs = context.getSharedPreferences("hermes", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
            generateKey()
        }
    }

    override operator fun get(name: String): String? = runCatching {
        unseal(Base64.decode(prefs.getString(name, null) ?: return null, Base64.NO_WRAP))?.toString(Charsets.UTF_8)
    }.getOrNull()

    /** The same encryption for something that goes in a file. */
    fun seal(plain: ByteArray): ByteArray = Cipher.getInstance(MODE).apply { init(Cipher.ENCRYPT_MODE, key()) }.let { it.iv + it.doFinal(plain) }
    fun unseal(sealed: ByteArray): ByteArray? = runCatching {
        Cipher.getInstance(MODE).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, IV)) }.doFinal(sealed, IV, sealed.size - IV)
    }.getOrNull()

    override operator fun set(name: String, value: String?) {
        if (value == null) {
            prefs.edit().remove(name).apply()
            return
        }
        prefs.edit().putString(name, Base64.encodeToString(seal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)).apply()
    }

    private companion object {
        const val ALIAS = "hermes-glasses"
        const val MODE = "AES/GCM/NoPadding"
        const val IV = 12
    }
}
