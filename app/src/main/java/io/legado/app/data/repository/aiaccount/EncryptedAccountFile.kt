package io.legado.app.data.repository.aiaccount

import android.content.Context
import android.security.KeyPairGeneratorSpec
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Calendar
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.security.auth.x500.X500Principal

/**
 * 与 NG 相同的设备本地加密文件实现：Android Keystore 的 RSA 密钥包裹随机 AES-256 密钥，
 * 内容用 AES-GCM 加密后写入 noBackupFilesDir 的 AtomicFile；凭据永不随备份迁移。
 *
 * 文件格式：[2 字节密钥长度][RSA 包裹后的 AES 密钥][12 字节 IV][AES-GCM 密文]。
 */
internal class EncryptedAccountFile(
    context: Context,
    fileName: String,
    private val keyAlias: String,
) {
    private val appContext = context.applicationContext
    private val random = SecureRandom()
    private val file by lazy { AtomicFile(File(appContext.noBackupFilesDir, fileName)) }

    fun exists(): Boolean = file.baseFile.exists()

    fun read(): String? {
        val envelope = try {
            file.readFully()
        } catch (_: FileNotFoundException) {
            return null
        }
        return runCatching { decryptRsa(envelope) }.getOrElse { error ->
            // 兼容旧版直接使用 Keystore AES 密钥的格式（12 字节 IV + 密文），下次写入即迁移为新格式。
            runCatching { decryptLegacyAesGcm(envelope) }.getOrElse { throw error }
        }
    }

    fun write(value: String) {
        val key = ByteArray(AES_KEY_BYTES).also(random::nextBytes)
        try {
            val iv = ByteArray(GCM_IV_BYTES).also(random::nextBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
                updateAAD(keyAlias.toByteArray(Charsets.UTF_8))
            }
            val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            val store = keyStore()
            ensureRsaKey(store)
            val rsa = Cipher.getInstance("RSA/ECB/PKCS1Padding")
            rsa.init(Cipher.ENCRYPT_MODE, store.getCertificate(keyAlias).publicKey)
            val wrappedKey = rsa.doFinal(key)
            val output = file.startWrite()
            try {
                output.write(byteArrayOf((wrappedKey.size shr 8).toByte(), wrappedKey.size.toByte()))
                output.write(wrappedKey)
                output.write(iv)
                output.write(encrypted)
                file.finishWrite(output)
            } catch (error: Exception) {
                file.failWrite(output)
                throw error
            }
        } finally {
            key.fill(0)
        }
    }

    private fun decryptRsa(envelope: ByteArray): String {
        val rsa = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        rsa.init(Cipher.DECRYPT_MODE, keyStore().getKey(keyAlias, null))
        val keyLength = envelope.take(2).fold(0) { size, value -> (size shl 8) or (value.toInt() and 255) }
        val ivStart = 2 + keyLength
        val dataStart = ivStart + GCM_IV_BYTES
        require(keyLength == RSA_WRAPPED_KEY_BYTES && envelope.size > dataStart)
        val key = rsa.doFinal(envelope, 2, keyLength)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(key, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, envelope.copyOfRange(ivStart, dataStart)),
            )
            cipher.updateAAD(keyAlias.toByteArray(Charsets.UTF_8))
            return String(cipher.doFinal(envelope, dataStart, envelope.size - dataStart), Charsets.UTF_8)
        } finally {
            key.fill(0)
        }
    }

    private fun decryptLegacyAesGcm(envelope: ByteArray): String {
        val key = keyStore().getKey(keyAlias, null) as? SecretKey ?: error("Legacy AES key missing")
        require(envelope.size > GCM_IV_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(
                Cipher.DECRYPT_MODE,
                key,
                GCMParameterSpec(GCM_TAG_BITS, envelope.copyOfRange(0, GCM_IV_BYTES)),
            )
            updateAAD(keyAlias.toByteArray(Charsets.UTF_8))
        }
        return String(cipher.doFinal(envelope, GCM_IV_BYTES, envelope.size - GCM_IV_BYTES), Charsets.UTF_8)
    }

    private fun ensureRsaKey(store: KeyStore) {
        val entry = runCatching { store.getEntry(keyAlias, null) }.getOrNull()
        if (entry is KeyStore.PrivateKeyEntry) return
        // 旧版用同一别名存放 AES 对称密钥，必须先删除才能生成 RSA 密钥对。
        if (entry != null || store.containsAlias(keyAlias)) store.deleteEntry(keyAlias)
        createKey()
    }

    @Suppress("DEPRECATION")
    private fun createKey() {
        val start = Calendar.getInstance()
        val end = (start.clone() as Calendar).apply { add(Calendar.YEAR, 30) }
        KeyPairGenerator.getInstance("RSA", "AndroidKeyStore").apply {
            initialize(
                KeyPairGeneratorSpec.Builder(appContext)
                    .setAlias(keyAlias)
                    .setKeySize(2048)
                    .setSubject(X500Principal("CN=Legado"))
                    .setSerialNumber(BigInteger.ONE)
                    .setStartDate(start.time)
                    .setEndDate(end.time)
                    .build()
            )
            generateKeyPair()
        }
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private companion object {
        const val AES_KEY_BYTES = 32
        const val RSA_WRAPPED_KEY_BYTES = 256
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
    }
}
