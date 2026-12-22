package dev.tiltcontroller.transport

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import androidx.core.content.edit
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class Identity(val secret: ByteArray, val pc: ByteArray)

// One laptop per Android profile. Never back up the device identity or store a PIN.
internal class ControllerTrust(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "controller.identity"))
    private val prefs = context.getSharedPreferences("trustedPC", Context.MODE_PRIVATE)
    val id: String? get() = prefs.getString("id", null)
    var resume: Boolean
        get() = prefs.getBoolean("resume", false)
        set(value) { prefs.edit { putBoolean("resume", value) } }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    @Synchronized fun load(): Identity? {
        if (id == null) return null
        val data = file.readFully()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
        val keys = cipher.doFinal(data, 12, data.size - 12)
        return Identity(keys.copyOfRange(0, 32), keys.copyOfRange(32, 64))
    }

    @Synchronized fun save(identity: Identity, id: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val data = cipher.iv + cipher.doFinal(identity.secret + identity.pc)
        val stream = file.startWrite()
        try {
            stream.write(data)
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
        prefs.edit { putString("id", id) }
    }

    @Synchronized fun forget() {
        prefs.edit { clear() }
        file.delete()
    }

    private companion object { const val ALIAS = "stickrelay.wifi.v1" }
}
