package com.privapp.personel

import com.privapp.personel.data.ApiRule
import com.privapp.personel.data.RuleTarget
import com.privapp.personel.data.Db
import com.privapp.personel.data.Dialect
import com.privapp.personel.data.FieldType
import com.privapp.personel.data.Person
import com.privapp.personel.data.PersonRepository
import com.privapp.personel.data.SqlConfig
import com.privapp.personel.data.SqlType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Gerçek bir sunucuya karşı çalışır. Sunucu bilgisi ortam değişkeni ile verilir, verilmezse test atlanır:
 *   PRIVAPP_TEST_MYSQL / PRIVAPP_TEST_POSTGRES / PRIVAPP_TEST_MSSQL = "host:port:veritabani:kullanici:parola"
 */
class RepositoryIntegrationTest {
    private fun config(type: SqlType): SqlConfig {
        val raw = System.getenv("PRIVAPP_TEST_${type.name}")
        assumeTrue("PRIVAPP_TEST_${type.name} tanımlı değil", !raw.isNullOrBlank())
        val (host, port, db, user, pass) = raw!!.split(':', limit = 5)
        return SqlConfig(type, host, port.toInt(), db, user, pass)
    }

    @Test
    fun mysql() = scenario(config(SqlType.MYSQL))

    @Test
    fun postgres() = scenario(config(SqlType.POSTGRES))

    @Test
    fun mssql() = scenario(config(SqlType.MSSQL))

    private fun scenario(cfg: SqlConfig) = runBlocking {
        Db.open(cfg).use { c ->
            c.createStatement().use { st ->
                runCatching { st.execute("DROP TABLE ${Dialect.T_PERSONEL}") }
                runCatching { st.execute("DROP TABLE ${Dialect.T_AYAR}") }
            }
        }
        val db = Db { cfg }
        val repo = PersonRepository(db)

        // Tablolar yokken okuma, tabloları kendiliğinden oluşturur.
        assertEquals(emptyList<Person>(), repo.listPersons())
        assertEquals(0, repo.loadFields().size)
        repo.ensureSchema() // ikinci kez çağırmak sorun çıkarmaz

        val id1 = repo.insert(Person(adSoyad = "Zeynep Çağlar", telefon = "0555 111 22 33"))
        val id2 = repo.insert(Person(adSoyad = "Ahmet Öztürk", telefon = "", fotoId = "drive123"))
        assertTrue(id1 > 0 && id2 > id1)
        assertEquals(listOf("Ahmet Öztürk", "Zeynep Çağlar"), repo.listPersons().map { it.adSoyad })
        assertEquals("drive123", repo.getPerson(id2)!!.fotoId)
        assertNull(repo.getPerson(id1)!!.fotoId)

        // Ek kutular
        val dep = repo.addField("Departman", FieldType.METIN)
        val not = repo.addField("Şahsi Not", FieldType.UZUN_METIN)
        val dep2 = repo.addField("Departman", FieldType.METIN)
        assertEquals("ek_departman", dep.key)
        assertEquals("ek_sahsi_not", not.key)
        assertEquals("ek_departman_2", dep2.key)
        assertEquals(listOf(dep, not, dep2), repo.loadFields())

        val uzun = "ğüşiöç ĞÜŞİÖÇ 😀 ".repeat(300)
        repo.update(repo.getPerson(id1)!!.copy(telefon = "111", ekstra = mapOf(dep.key to "Muhasebe", not.key to uzun)))
        val p1 = repo.getPerson(id1)!!
        assertEquals("111", p1.telefon)
        assertEquals("Muhasebe", p1.deger(dep.key))
        assertEquals(uzun, p1.deger(not.key))
        assertEquals("", repo.getPerson(id2)!!.deger(dep.key))

        val id3 = repo.insert(Person(adSoyad = "Can", ekstra = mapOf(dep.key to "Depo", "kotu; DROP" to "x")))
        assertEquals("Depo", repo.getPerson(id3)!!.deger(dep.key))

        // Boş değer kutuyu temizler.
        repo.update(repo.getPerson(id3)!!.copy(ekstra = mapOf(dep.key to "")))
        assertEquals("", repo.getPerson(id3)!!.deger(dep.key))

        repo.updateValue(id2, dep.key, "Satış")
        repo.updateValue(id2, "telefon", "222")
        assertEquals("Satış", repo.getPerson(id2)!!.deger(dep.key))
        assertEquals("222", repo.getPerson(id2)!!.telefon)
        assertTrue(runCatching { repo.updateValue(id2, "id = 0, telefon", "x") }.isFailure)

        // Kutu düzenleme, sıralama, silme
        repo.updateField(dep.copy(label = "Bölüm", type = FieldType.SAYI))
        repo.saveFieldOrder(listOf(not.key, dep.key))
        assertEquals(listOf("Şahsi Not", "Bölüm", "Departman"), repo.loadFields().map { it.label })
        repo.deleteField(dep2.key)
        repo.deleteField(not.key)
        assertEquals(listOf(dep.key), repo.loadFields().map { it.key })
        assertEquals(mapOf(dep.key to "Muhasebe"), repo.getPerson(id1)!!.ekstra)
        // Silinen adla yeniden kutu eklenebilir.
        assertEquals("ek_sahsi_not", repo.addField("Şahsi Not", FieldType.METIN).key)

        // API kuralları
        assertEquals(0, repo.loadRules().size)
        val rule = ApiRule("r1", "Sorgu", "telefon", "GET", "https://x/?t={deger}", "", "", listOf(RuleTarget("a.b", dep.key)), true)
        repo.saveRules(listOf(rule))
        repo.saveRules(listOf(rule, rule.copy(id = "r2", ad = "İkinci")))
        assertEquals(listOf("Sorgu", "İkinci"), repo.loadRules().map { it.ad })

        // İşten ayrılma: yeni kayıtlar çalışıyor sayılır
        assertTrue(repo.listPersons().all { it.aktif })
        repo.setAyrilma(id2, "2026-12-17")
        assertEquals("2026-12-17", repo.getPerson(id2)!!.ayrilmaTarihi)
        assertEquals(listOf(id2), repo.listPersons().filter { !it.aktif }.map { it.id })
        // Diğer güncellemeler durumu değiştirmez
        repo.update(repo.getPerson(id2)!!.copy(telefon = "333", ayrilmaTarihi = null))
        repo.updateValue(id2, dep.key, "Satış 2")
        assertEquals("2026-12-17", repo.getPerson(id2)!!.ayrilmaTarihi)
        repo.setAyrilma(id2, null)
        assertTrue(repo.getPerson(id2)!!.aktif)

        // Önceki sürümle oluşturulmuş tabloda kolon yoktur; ilk kullanımda eklenir, veriler durur
        db.close()
        Db.open(cfg).use { c -> c.createStatement().use { it.execute("ALTER TABLE ${Dialect.T_PERSONEL} DROP COLUMN ${Dialect.COL_AYRILMA}") } }
        assertTrue(repo.listPersons().all { it.aktif })
        repo.setAyrilma(id1, "2027-01-02")
        val ayrilan = repo.getPerson(id1)!!
        assertEquals("2027-01-02", ayrilan.ayrilmaTarihi)
        assertEquals("Muhasebe", ayrilan.deger(dep.key))
        assertTrue(repo.getPerson(id2)!!.aktif)
        repo.ensureSchema()
        repo.setAyrilma(id1, null)

        repo.delete(id3)
        assertNull(repo.getPerson(id3))
        assertEquals(2, repo.listPersons().size)

        // Bağlantı koptuktan sonra kendiliğinden yeniden kurulur.
        db.close()
        assertEquals(2, repo.listPersons().size)
        db.close()
    }
}
