// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface ApiKeyStore {
    fun read(): String?
    fun write(key: String)
}

/** AES-GCM key material remains in AndroidKeyStore; ciphertext is private and backup-excluded.
 * Corruption/key invalidation fails closed. Never fall back to plaintext or silently discard data.
 */
class Credentials(context: Context, private val alias: String = "qbt-engine-api-v1") : ApiKeyStore {
    private val file = AtomicFile(File(context.noBackupFilesDir, "engine-api-key.enc"))

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        check(!file.baseFile.exists())
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }

    @Synchronized override fun read(): String? = safely {
        if (!file.baseFile.exists()) return@safely null
        val bytes = file.openRead().use { input ->
            val buffer = ByteArray(4097)
            var size = 0
            while (size < buffer.size) {
                val count = input.read(buffer, size, buffer.size - size)
                if (count < 0) break
                size += count
            }
            buffer.copyOf(size)
        }
        require(bytes.size in 30..4096 && bytes[0] == 1.toByte())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(1, 13)))
        cipher.updateAAD(alias.toByteArray())
        cipher.doFinal(bytes.copyOfRange(13, bytes.size)).toString(Charsets.UTF_8).also { validate(it) }
    }

    @Synchronized override fun write(key: String) = safely {
        validate(key)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(alias.toByteArray())
        val bytes = byteArrayOf(1) + cipher.iv + cipher.doFinal(key.toByteArray())
        val stream = file.startWrite()
        try { stream.write(bytes); file.finishWrite(stream) }
        catch (error: Exception) { file.failWrite(stream); throw error }
    }

    private fun validate(key: String) { require(key.length in 1..2048 && key.all { it > ' ' && it < '\u007f' }) }
    private fun <T> safely(block: () -> T): T = try { block() }
        catch (_: Exception) { throw EngineFailure(FailureReason.CREDENTIAL_STORE) }
}
