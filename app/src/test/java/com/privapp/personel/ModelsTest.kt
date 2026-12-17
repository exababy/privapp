package com.privapp.personel

import com.privapp.personel.data.ApiRule
import com.privapp.personel.data.RuleTarget
import com.privapp.personel.data.FieldDef
import com.privapp.personel.data.FieldType
import com.privapp.personel.data.Person
import com.privapp.personel.data.SqlConfig
import com.privapp.personel.data.SqlType
import com.privapp.personel.data.isCustomKey
import com.privapp.personel.data.yeniAlanAnahtari
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsTest {
    @Test
    fun `kutu adindan guvenli kolon adi uretilir`() {
        assertEquals("ek_dogum_yeri", yeniAlanAnahtari("Doğum Yeri", emptyList()))
        assertEquals("ek_isci_sigorta_no", yeniAlanAnahtari("  İŞÇİ / Sigorta No!  ", emptyList()))
        assertEquals("ek_alan", yeniAlanAnahtari("???", emptyList()))
        assertEquals("ek_gorev_2", yeniAlanAnahtari("Görev", listOf("ek_gorev")))
        assertEquals("ek_gorev_3", yeniAlanAnahtari("Görev", listOf("ek_gorev", "ek_gorev_2")))
        assertTrue(isCustomKey(yeniAlanAnahtari("x".repeat(200), emptyList())))
    }

    @Test
    fun `yalnizca guvenli kolon adlari kabul edilir`() {
        assertTrue(isCustomKey("ek_departman"))
        assertFalse(isCustomKey("ek_a; DROP TABLE personel"))
        assertFalse(isCustomKey("ad_soyad"))
        assertFalse(isCustomKey("ek_"))
        assertFalse(isCustomKey("ek_Büyük"))
    }

    @Test
    fun `kutu tanimlari JSON olarak saklanip okunur`() {
        val list = listOf(FieldDef("ek_departman", "Departman", FieldType.METIN), FieldDef("ek_not", "Not \"özel\"", FieldType.UZUN_METIN))
        assertEquals(list, FieldDef.listFromJson(FieldDef.listToJson(list)))
        assertEquals(emptyList<FieldDef>(), FieldDef.listFromJson(null))
        // Güvensiz anahtarlar okunurken elenir.
        val bad = """[{"key":"x; DROP","label":"a","type":"METIN"},{"key":"ek_ok","label":"b","type":"YOK"}]"""
        assertEquals(listOf(FieldDef("ek_ok", "b", FieldType.METIN)), FieldDef.listFromJson(bad))
    }

    @Test
    fun `kurallar JSON olarak saklanip okunur`() {
        val hedefler = listOf(RuleTarget("data.ad", "ek_sonuc"), RuleTarget("data[0].kod", "ek_kod"))
        val r = ApiRule("1", "Sorgu", "telefon", "POST", "https://x/y?t={deger}", "A: b", "{\"t\":\"{deger}\"}", hedefler, true)
        assertEquals(listOf(r), ApiRule.listFromJson(ApiRule.listToJson(listOf(r))))

        // Tek hedefli eski kayıt biçimi okunur
        val eski = """[{"id":"9","ad":"Eski","kaynak":"telefon","metot":"GET","url":"https://x","yanitYolu":"a.b","hedef":"ek_x","otomatik":true}]"""
        val okunan = ApiRule.listFromJson(eski).single()
        assertEquals(listOf(RuleTarget("a.b", "ek_x")), okunan.hedefler)
        assertEquals(true, okunan.otomatik)

        // Eski sürümler için ilk hedef ayrıca yazılır
        val json = r.toJson()
        assertEquals("data.ad", json.getString("yanitYolu"))
        assertEquals("ek_sonuc", json.getString("hedef"))
    }

    @Test
    fun `personel degerleri anahtarla okunur ve yazilir`() {
        val p = Person(1, "Ali Veli", "555", null, mapOf("ek_a" to "x"))
        assertEquals("Ali Veli", p.deger("ad_soyad"))
        assertEquals("x", p.deger("ek_a"))
        assertEquals("", p.deger("ek_yok"))
        assertEquals("y", p.degistir("ek_b", "y").deger("ek_b"))
        assertEquals("444", p.degistir("telefon", "444").telefon)
    }

    @Test
    fun `JDBC adresleri sunucu turune gore kurulur`() {
        assertTrue(SqlConfig(SqlType.MYSQL, "h", 3306, "d").jdbcUrl().startsWith("jdbc:mysql://h:3306/d?"))
        assertTrue(SqlConfig(SqlType.POSTGRES, "h", 5432, "d", ssl = true).jdbcUrl().contains("sslmode=require"))
        val ms = SqlConfig(SqlType.MSSQL, "srv\\SQLEXPRESS", 1433, "d").jdbcUrl()
        assertTrue(ms, ms.startsWith("jdbc:jtds:sqlserver://srv:1433/d;") && ms.contains(";instance=SQLEXPRESS"))
    }
}
