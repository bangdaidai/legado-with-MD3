package io.legado.app.data.repository.aiaccount

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Android Keystore AES-GCM 加密的 noBackupFilesDir AtomicFile；凭据永不随备份迁移。 */
internal class EncryptedAccountFile(
    context: Context,
    fileName: String,
    private val keyAlias: String,
) {
    private val file = AtomicFile(File(context.noBackupFilesDir, fileName))
    private val random = SecureRandom()

    fun exists(): Boolean = file.baseFile.exists()

    fun read(): String? {
        val envelope = try {
            file.readFully()
        } catch (_: FileNotFoundException) {
            return null
        }
        require(envelope.size > GCM_IV_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(
                Cipher.DECRYPT_MODE,
                openKey(),
                GCMParameterSpec(GCM_TAG_BITS, envelope.copyOfRange(0, GCM_IV_BYTES)),
            )
            updateAAD(keyAlias.toByteArray(Charsets.UTF_8))
        }
        return String(
            cipher.doFinal(envelope.copyOfRange(GCM_IV_BYTES, envelope.size)),
            Charsets.UTF_8,
        )
    }

    fun write(plain: String) {
        val iv = ByteArray(GCM_IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, openKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            updateAAD(keyAlias.toByteArray(Charsets.UTF_8))
        }
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val output = file.startWrite()
        try {
            output.write(iv)
            output.write(encrypted)
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        }
    }

    private fun openKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec) }
            .generateKey()
    }

    private companion object {
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
    }
}
