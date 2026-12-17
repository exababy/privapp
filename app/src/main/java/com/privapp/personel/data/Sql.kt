package com.privapp.personel.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.sql.Connection
import java.sql.DriverManager
import java.util.Properties

enum class SqlType(val etiket: String, val varsayilanPort: Int, val driver: String) {
    MYSQL("MySQL / MariaDB", 3306, "com.mysql.jdbc.Driver"),
    MSSQL("Microsoft SQL Server", 1433, "net.sourceforge.jtds.jdbc.Driver"),
    POSTGRES("PostgreSQL", 5432, "org.postgresql.Driver"),
}

data class SqlConfig(
    val type: SqlType = SqlType.MYSQL,
    val host: String = "",
    val port: Int = type.varsayilanPort,
    val database: String = "",
    val user: String = "",
    val password: String = "",
    val ssl: Boolean = false,
) {
    val tamam: Boolean get() = host.isNotBlank() && database.isNotBlank()

    fun jdbcUrl(): String {
        val h = host.trim()
        val db = database.trim()
        return when (type) {
            SqlType.MYSQL -> buildString {
                append("jdbc:mysql://$h:$port/$db")
                append("?useUnicode=true&characterEncoding=UTF-8")
                append("&connectTimeout=10000&socketTimeout=30000")
                if (ssl) {
                    append("&useSSL=true&requireSSL=true&verifyServerCertificate=false")
                    append("&enabledTLSProtocols=TLSv1.2")
                } else {
                    append("&useSSL=false&allowPublicKeyRetrieval=true")
                }
            }

            SqlType.POSTGRES -> buildString {
                append("jdbc:postgresql://$h:$port/$db")
                append("?connectTimeout=10&socketTimeout=30")
                append(if (ssl) "&sslmode=require" else "&sslmode=disable")
            }

            SqlType.MSSQL -> buildString {
                // "SUNUCU\ORNEK" biçimindeki adlar adlandırılmış örnek (named instance) olarak geçilir.
                val server = h.substringBefore('\\')
                val instance = h.substringAfter('\\', "")
                append("jdbc:jtds:sqlserver://$server:$port/$db")
                append(";loginTimeout=10;socketTimeout=30")
                if (instance.isNotEmpty()) append(";instance=$instance")
                append(if (ssl) ";ssl=require" else ";ssl=off")
            }
        }
    }
}

/** Sunucu türüne göre değişen SQL parçaları. */
class Dialect(val type: SqlType) {
    private val text: String
        get() = when (type) {
            SqlType.MYSQL -> "TEXT"
            SqlType.POSTGRES -> "TEXT"
            SqlType.MSSQL -> "NVARCHAR(MAX)"
        }

    private fun varchar(n: Int) = if (type == SqlType.MSSQL) "NVARCHAR($n)" else "VARCHAR($n)"

    fun createPersonel(): String = when (type) {
        SqlType.MYSQL -> "CREATE TABLE IF NOT EXISTS $T_PERSONEL (" +
            "id BIGINT AUTO_INCREMENT PRIMARY KEY, " +
            "ad_soyad VARCHAR(255) NOT NULL, telefon VARCHAR(64), foto_id VARCHAR(255)" +
            ") DEFAULT CHARSET=utf8mb4"

        SqlType.POSTGRES -> "CREATE TABLE IF NOT EXISTS $T_PERSONEL (" +
            "id BIGSERIAL PRIMARY KEY, " +
            "ad_soyad VARCHAR(255) NOT NULL, telefon VARCHAR(64), foto_id VARCHAR(255))"

        SqlType.MSSQL -> "IF OBJECT_ID('$T_PERSONEL', 'U') IS NULL CREATE TABLE $T_PERSONEL (" +
            "id BIGINT IDENTITY(1,1) PRIMARY KEY, " +
            "ad_soyad NVARCHAR(255) NOT NULL, telefon NVARCHAR(64), foto_id NVARCHAR(255))"
    }

    fun createAyar(): String = when (type) {
        SqlType.MYSQL -> "CREATE TABLE IF NOT EXISTS $T_AYAR (" +
            "anahtar VARCHAR(64) PRIMARY KEY, deger LONGTEXT) DEFAULT CHARSET=utf8mb4"

        SqlType.POSTGRES -> "CREATE TABLE IF NOT EXISTS $T_AYAR (" +
            "anahtar VARCHAR(64) PRIMARY KEY, deger TEXT)"

        SqlType.MSSQL -> "IF OBJECT_ID('$T_AYAR', 'U') IS NULL CREATE TABLE $T_AYAR (" +
            "anahtar NVARCHAR(64) PRIMARY KEY, deger NVARCHAR(MAX))"
    }

    fun addColumn(key: String): String {
        require(isCustomKey(key)) { "Geçersiz kolon adı: $key" }
        return "ALTER TABLE $T_PERSONEL ADD $key $text"
    }

    /** İşten ayrılma tarihini tutan kolonu ekler (önceki sürümlerle oluşturulmuş tablolarda yoktur). */
    fun addAyrilma(): String = "ALTER TABLE $T_PERSONEL ADD $COL_AYRILMA VARCHAR(10) NULL"

    fun dropColumn(key: String): String {
        require(isCustomKey(key)) { "Geçersiz kolon adı: $key" }
        return "ALTER TABLE $T_PERSONEL DROP COLUMN $key"
    }

    companion object {
        const val T_PERSONEL = "personel"
        const val T_AYAR = "personel_ayar"
        const val COL_AYRILMA = "ayrilma_tarihi"
    }
}

/**
 * Tek bir JDBC bağlantısını yönetir. İşlemler sırayla (Mutex) ve IO iş parçacığında çalışır.
 * Bağlantı kısa süre boşta kaldıysa yeniden kullanılır; kopmuşsa yeniden açılır.
 */
class Db(private val configProvider: () -> SqlConfig?) {
    private val mutex = Mutex()
    private var conn: Connection? = null
    private var connConfig: SqlConfig? = null
    private var lastUsed = 0L

    suspend fun <T> use(block: (Connection, Dialect) -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            val cfg = configProvider()?.takeIf { it.tamam }
                ?: throw IllegalStateException("SQL bağlantı bilgileri girilmemiş. Ayarlar > SQL Bağlantısı bölümünü doldurun.")
            val c = obtain(cfg)
            try {
                block(c, Dialect(cfg.type)).also { lastUsed = System.currentTimeMillis() }
            } catch (t: Throwable) {
                // Hata sonrası bağlantının durumu belirsiz olabilir; bir sonraki işlemde yeniden açılır.
                closeQuietly()
                // Sürücü bu cihazda yüklenemezse (LinkageError) uygulama çökmesin, hata olarak gösterilsin.
                if (t is LinkageError) throw java.sql.SQLException("Veritabanı sürücüsü çalışmadı: $t", t)
                throw t
            }
        }
    }

    suspend fun close() = withContext(Dispatchers.IO) { mutex.withLock { closeQuietly() } }

    private fun obtain(cfg: SqlConfig): Connection {
        val existing = conn
        if (existing != null && connConfig == cfg) {
            val idle = System.currentTimeMillis() - lastUsed
            if (idle < REUSE_MS && alive(existing)) return existing
            if (idle >= REUSE_MS && alive(existing, probe = true)) return existing
        }
        closeQuietly()
        return open(cfg).also {
            conn = it
            connConfig = cfg
            lastUsed = System.currentTimeMillis()
        }
    }

    private fun alive(c: Connection, probe: Boolean = false): Boolean = try {
        if (c.isClosed) {
            false
        } else if (probe) {
            // jTDS isValid() desteklemediği için basit bir sorgu ile yoklanır.
            c.createStatement().use { st -> st.executeQuery("SELECT 1").use { it.next() } }
        } else {
            true
        }
    } catch (_: Throwable) {
        false
    }

    private fun closeQuietly() {
        try {
            conn?.close()
        } catch (_: Throwable) {
        }
        conn = null
        connConfig = null
    }

    companion object {
        private const val REUSE_MS = 15_000L

        fun open(cfg: SqlConfig): Connection {
            Class.forName(cfg.type.driver)
            DriverManager.setLoginTimeout(10)
            val props = Properties()
            props["user"] = cfg.user
            props["password"] = cfg.password
            return DriverManager.getConnection(cfg.jdbcUrl(), props)
        }
    }
}
