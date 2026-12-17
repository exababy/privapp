package com.privapp.personel.data

import android.content.Context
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
 * Cihazda saklanan ayarlar: SQL bağlantı bilgileri ve Google Drive anahtarları.
 * Parola ve anahtarlar Android Keystore'daki bir anahtarla şifrelenerek yazılır.
 */
class SettingsStore(context: Context) : DriveStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("ayarlar", Context.MODE_PRIVATE)

    // ---- SQL ----

    fun sqlConfig(): SqlConfig? {
        if (!prefs.contains(K_SQL_HOST)) return null
        val type = runCatching { SqlType.valueOf(prefs.getString(K_SQL_TYPE, "") ?: "") }.getOrDefault(SqlType.MYSQL)
        return SqlConfig(
            type = type,
            host = prefs.getString(K_SQL_HOST, "") ?: "",
            port = prefs.getInt(K_SQL_PORT, type.varsayilanPort),
            database = prefs.getString(K_SQL_DB, "") ?: "",
            user = prefs.getString(K_SQL_USER, "") ?: "",
            password = secret(K_SQL_PASS),
            ssl = prefs.getBoolean(K_SQL_SSL, false),
        )
    }

    fun saveSqlConfig(c: SqlConfig) {
        prefs.edit()
            .putString(K_SQL_TYPE, c.type.name)
            .putString(K_SQL_HOST, c.host.trim())
            .putInt(K_SQL_PORT, c.port)
            .putString(K_SQL_DB, c.database.trim())
            .putString(K_SQL_USER, c.user.trim())
            .putString(K_SQL_PASS, Crypto.encrypt(c.password))
            .putBoolean(K_SQL_SSL, c.ssl)
            .apply()
    }

    // ---- Drive ----

    override var clientId: String
        get() = prefs.getString(K_DRV_ID, "") ?: ""
        set(v) = prefs.edit().putString(K_DRV_ID, v.trim()).apply()

    override var clientSecret: String
        get() = secret(K_DRV_SECRET)
        set(v) = prefs.edit().putString(K_DRV_SECRET, Crypto.encrypt(v.trim())).apply()

    override var refreshToken: String
        get() = secret(K_DRV_REFRESH)
        set(v) = prefs.edit().putString(K_DRV_REFRESH, Crypto.encrypt(v)).apply()

    override var folderId: String
        get() = prefs.getString(K_DRV_FOLDER, "") ?: ""
        set(v) = prefs.edit().putString(K_DRV_FOLDER, v).apply()

    override var hesap: String
        get() = prefs.getString(K_DRV_HESAP, "") ?: ""
        set(v) = prefs.edit().putString(K_DRV_HESAP, v).apply()

    /** Yarıda kalan Drive bağlanma işlemi (uygulama kapanıp açılırsa sürdürmek için). */
    var pendingDeviceCode: DeviceCode?
        get() {
            val code = secret(K_DRV_PENDING)
            if (code.isEmpty()) return null
            val parts = code.split('\n')
            if (parts.size != 5) return null
            return DeviceCode(parts[0], parts[1], parts[2], parts[3].toLongOrNull() ?: 0, parts[4].toIntOrNull() ?: 5)
        }
        set(v) {
            val text = v?.let { listOf(it.deviceCode, it.userCode, it.verificationUrl, it.expiresAt, it.interval).joinToString("\n") }
            prefs.edit().putString(K_DRV_PENDING, Crypto.encrypt(text.orEmpty())).apply()
        }

    private fun secret(key: String): String = Crypto.decrypt(prefs.getString(key, "") ?: "")

    private companion object {
        const val K_SQL_TYPE = "sql_type"
        const val K_SQL_HOST = "sql_host"
        const val K_SQL_PORT = "sql_port"
        const val K_SQL_DB = "sql_db"
        const val K_SQL_USER = "sql_user"
        const val K_SQL_PASS = "sql_pass"
        const val K_SQL_SSL = "sql_ssl"
        const val K_DRV_ID = "drv_client_id"
        const val K_DRV_SECRET = "drv_client_secret"
        const val K_DRV_REFRESH = "drv_refresh"
        const val K_DRV_FOLDER = "drv_folder"
        const val K_DRV_HESAP = "drv_hesap"
        const val K_DRV_PENDING = "drv_pending"
    }
}

/** Android Keystore ile AES-GCM şifreleme. Keystore kullanılamazsa değer düz saklanır. */
private object Crypto {
    private const val ALIAS = "privapp_ayar"
    private const val ENC = "e:"
    private const val PLAIN = "p:"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    fun encrypt(value: String): String {
        if (value.isEmpty()) return ""
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val out = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            ENC + Base64.encodeToString(out, Base64.NO_WRAP)
        } catch (_: Exception) {
            PLAIN + value
        }
    }

    fun decrypt(stored: String): String = when {
        stored.startsWith(PLAIN) -> stored.substring(PLAIN.length)
        stored.startsWith(ENC) -> try {
            val raw = Base64.decode(stored.substring(ENC.length), Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12))
            String(cipher.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
        else -> ""
    }
}
