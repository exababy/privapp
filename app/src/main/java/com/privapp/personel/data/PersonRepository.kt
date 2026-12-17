package com.privapp.personel.data

import java.sql.Connection
import java.sql.ResultSet
import java.sql.Statement
import java.util.Locale

/**
 * Personel kayıtları, ek kutu tanımları ve API kuralları için SQL erişimi.
 * Kutu tanımları ve kurallar `personel_ayar` tablosunda JSON olarak tutulur; böylece
 * aynı veritabanına bağlanan tüm cihazlar aynı ayarları görür.
 */
class PersonRepository(private val db: Db) {

    /** Tablolar yoksa oluşturur; önceki sürümlerden kalan tabloya eksik kolonu ekler. */
    suspend fun ensureSchema() = db.use { c, d ->
        c.createStatement().use { st ->
            st.execute(d.createPersonel())
            st.execute(d.createAyar())
        }
        if (Dialect.COL_AYRILMA !in personelColumns(c)) {
            c.createStatement().use { it.execute(d.addAyrilma()) }
        }
    }

    // ---- Kutu tanımları ----

    suspend fun loadFields(): List<FieldDef> = withSchema {
        db.use { c, _ -> FieldDef.listFromJson(readSetting(c, AYAR_ALANLAR)) }
    }

    suspend fun addField(label: String, type: FieldType): FieldDef = db.use { c, d ->
        val fields = FieldDef.listFromJson(readSetting(c, AYAR_ALANLAR))
        val columns = personelColumns(c)
        val key = yeniAlanAnahtari(label, fields.map { it.key } + columns)
        c.createStatement().use { it.execute(d.addColumn(key)) }
        val def = FieldDef(key, label.trim(), type)
        writeSetting(c, AYAR_ALANLAR, FieldDef.listToJson(fields + def))
        def
    }

    /** Kutunun adını/türünü günceller (kolon adı değişmez). */
    suspend fun updateField(def: FieldDef) = db.use { c, _ ->
        val fields = FieldDef.listFromJson(readSetting(c, AYAR_ALANLAR))
        writeSetting(c, AYAR_ALANLAR, FieldDef.listToJson(fields.map { if (it.key == def.key) def else it }))
    }

    /** Kutuyu ve o kutudaki tüm verileri siler. */
    suspend fun deleteField(key: String) = db.use { c, d ->
        val fields = FieldDef.listFromJson(readSetting(c, AYAR_ALANLAR))
        writeSetting(c, AYAR_ALANLAR, FieldDef.listToJson(fields.filter { it.key != key }))
        if (key in personelColumns(c)) {
            c.createStatement().use { it.execute(d.dropColumn(key)) }
        }
    }

    suspend fun saveFieldOrder(keys: List<String>) = db.use { c, _ ->
        val byKey = FieldDef.listFromJson(readSetting(c, AYAR_ALANLAR)).associateBy { it.key }
        val ordered = keys.mapNotNull { byKey[it] } + byKey.values.filter { it.key !in keys }
        writeSetting(c, AYAR_ALANLAR, FieldDef.listToJson(ordered))
    }

    // ---- API kuralları ----

    suspend fun loadRules(): List<ApiRule> = withSchema {
        db.use { c, _ -> ApiRule.listFromJson(readSetting(c, AYAR_KURALLAR)) }
    }

    suspend fun saveRules(rules: List<ApiRule>) = db.use { c, _ ->
        writeSetting(c, AYAR_KURALLAR, ApiRule.listToJson(rules))
    }

    // ---- Personel ----

    suspend fun listPersons(): List<Person> = withSchema {
        db.use { c, _ ->
            c.createStatement().use { st ->
                st.executeQuery("SELECT * FROM ${Dialect.T_PERSONEL} ORDER BY ad_soyad, id").use { rs ->
                    val cols = columnNames(rs)
                    buildList { while (rs.next()) add(readPerson(rs, cols)) }
                }
            }
        }
    }

    suspend fun getPerson(id: Long): Person? = db.use { c, _ ->
        c.prepareStatement("SELECT * FROM ${Dialect.T_PERSONEL} WHERE id = ?").use { ps ->
            ps.setLong(1, id)
            ps.executeQuery().use { rs ->
                val cols = columnNames(rs)
                if (rs.next()) readPerson(rs, cols) else null
            }
        }
    }

    /** Yeni kayıt ekler ve oluşan kimliği döndürür. */
    suspend fun insert(p: Person): Long = db.use { c, _ ->
        val extras = p.ekstra.filterKeys { isCustomKey(it) }.toList()
        val cols = listOf("ad_soyad", "telefon", "foto_id") + extras.map { it.first }
        val sql = "INSERT INTO ${Dialect.T_PERSONEL} (${cols.joinToString()}) " +
            "VALUES (${cols.joinToString { "?" }})"
        c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { ps ->
            ps.setString(1, p.adSoyad)
            ps.setString(2, p.telefon)
            ps.setString(3, p.fotoId)
            extras.forEachIndexed { i, (_, v) -> ps.setString(4 + i, v.ifEmpty { null }) }
            ps.executeUpdate()
            ps.generatedKeys.use { rs ->
                if (rs.next()) rs.getLong(1) else throw IllegalStateException("Kayıt kimliği alınamadı")
            }
        }
    }

    suspend fun update(p: Person) = db.use { c, _ ->
        val extras = p.ekstra.filterKeys { isCustomKey(it) }.toList()
        val sets = listOf("ad_soyad = ?", "telefon = ?", "foto_id = ?") + extras.map { "${it.first} = ?" }
        val sql = "UPDATE ${Dialect.T_PERSONEL} SET ${sets.joinToString()} WHERE id = ?"
        c.prepareStatement(sql).use { ps ->
            ps.setString(1, p.adSoyad)
            ps.setString(2, p.telefon)
            ps.setString(3, p.fotoId)
            extras.forEachIndexed { i, (_, v) -> ps.setString(4 + i, v.ifEmpty { null }) }
            ps.setLong(4 + extras.size, p.id)
            ps.executeUpdate()
        }
        Unit
    }

    /** Tek bir kutunun değerini günceller (toplu API çalıştırmada kullanılır). */
    suspend fun updateValue(id: Long, key: String, value: String) = db.use { c, _ ->
        require(key == KEY_AD_SOYAD || key == KEY_TELEFON || isCustomKey(key)) { "Geçersiz kutu: $key" }
        c.prepareStatement("UPDATE ${Dialect.T_PERSONEL} SET $key = ? WHERE id = ?").use { ps ->
            ps.setString(1, value)
            ps.setLong(2, id)
            ps.executeUpdate()
        }
        Unit
    }

    /**
     * Personeli işten ayrıldı olarak işaretler ([tarih] `yyyy-AA-gg`) ya da null ile yeniden çalışanlara alır.
     * Tablo önceki bir sürümle oluşturulmuşsa kolon ilk kullanımda eklenir.
     */
    suspend fun setAyrilma(id: Long, tarih: String?) = withSchema {
        db.use { c, _ ->
            c.prepareStatement("UPDATE ${Dialect.T_PERSONEL} SET ${Dialect.COL_AYRILMA} = ? WHERE id = ?").use { ps ->
                ps.setString(1, tarih)
                ps.setLong(2, id)
                ps.executeUpdate()
            }
            Unit
        }
    }

    suspend fun delete(id: Long) = db.use { c, _ ->
        c.prepareStatement("DELETE FROM ${Dialect.T_PERSONEL} WHERE id = ?").use { ps ->
            ps.setLong(1, id)
            ps.executeUpdate()
        }
        Unit
    }

    // ---- Yardımcılar ----

    /** Okuma başarısız olursa (ilk kullanımda tablolar yoktur) tabloları oluşturup yeniden dener. */
    private suspend fun <T> withSchema(block: suspend () -> T): T = try {
        block()
    } catch (e: java.sql.SQLException) {
        ensureSchema()
        block()
    }

    private fun columnNames(rs: ResultSet): List<String> {
        val md = rs.metaData
        return (1..md.columnCount).map { md.getColumnLabel(it).lowercase(Locale.ROOT) }
    }

    private fun readPerson(rs: ResultSet, cols: List<String>): Person {
        var id = 0L
        var ad = ""
        var tel = ""
        var foto: String? = null
        var ayrilma: String? = null
        val extra = HashMap<String, String>()
        cols.forEachIndexed { i, name ->
            val idx = i + 1
            when {
                name == "id" -> id = rs.getLong(idx)
                name == "ad_soyad" -> ad = rs.getString(idx).orEmpty()
                name == "telefon" -> tel = rs.getString(idx).orEmpty()
                name == "foto_id" -> foto = rs.getString(idx)?.takeIf { it.isNotBlank() }
                name == Dialect.COL_AYRILMA -> ayrilma = rs.getString(idx)?.trim()?.takeIf { it.isNotEmpty() }
                isCustomKey(name) -> rs.getString(idx)?.let { if (it.isNotEmpty()) extra[name] = it }
            }
        }
        return Person(id, ad, tel, foto, extra, ayrilma)
    }

    private fun personelColumns(c: Connection): Set<String> =
        c.createStatement().use { st ->
            st.executeQuery("SELECT * FROM ${Dialect.T_PERSONEL} WHERE 1 = 0").use { rs ->
                columnNames(rs).toSet()
            }
        }

    private fun readSetting(c: Connection, key: String): String? =
        c.prepareStatement("SELECT deger FROM ${Dialect.T_AYAR} WHERE anahtar = ?").use { ps ->
            ps.setString(1, key)
            ps.executeQuery().use { rs -> if (rs.next()) rs.getString(1) else null }
        }

    private fun writeSetting(c: Connection, key: String, value: String) {
        val updated = c.prepareStatement("UPDATE ${Dialect.T_AYAR} SET deger = ? WHERE anahtar = ?").use { ps ->
            ps.setString(1, value)
            ps.setString(2, key)
            ps.executeUpdate()
        }
        if (updated == 0) {
            c.prepareStatement("INSERT INTO ${Dialect.T_AYAR} (anahtar, deger) VALUES (?, ?)").use { ps ->
                ps.setString(1, key)
                ps.setString(2, value)
                ps.executeUpdate()
            }
        }
    }

    companion object {
        const val AYAR_ALANLAR = "alanlar"
        const val AYAR_KURALLAR = "api_kurallari"
    }
}
