package com.privapp.personel

import com.privapp.personel.data.ApiRule
import com.privapp.personel.data.ApiRunner
import com.privapp.personel.data.RuleTarget
import com.privapp.personel.data.YanitAlani
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ApiRunnerTest {
    private val server = MockWebServer()
    private val runner = ApiRunner(OkHttpClient())

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.shutdown()

    @Test
    fun `yanittan deger secilir`() {
        val body = """{"ad":"Ali","data":{"items":[{"v":1},{"v":"iki"}],"bos":null,"ok":true}}"""
        assertEquals("Ali", ApiRunner.extract(body, "ad"))
        assertEquals("iki", ApiRunner.extract(body, "data.items[1].v"))
        assertEquals("1", ApiRunner.extract(body, "$.data.items[0].v"))
        assertEquals("", ApiRunner.extract(body, "data.bos"))
        assertEquals("true", ApiRunner.extract(body, "data.ok"))
        assertEquals("x", ApiRunner.extract("""[{"a":"x"}]""", "[0].a"))
        assertEquals("duz metin", ApiRunner.extract("  duz metin \n", ""))
        assertThrows(IllegalArgumentException::class.java) { ApiRunner.extract(body, "yok.alan") }
        assertThrows(IllegalArgumentException::class.java) { ApiRunner.extract("<html>", "ad") }
    }

    @Test
    fun `GET isteginde deger adrese kodlanarak konur`() {
        server.enqueue(MockResponse().setBody("""{"sonuc":{"sehir":"İzmir"}}"""))
        val rule = ApiRule(
            id = "1", ad = "t", kaynak = "telefon", metot = "GET",
            url = server.url("/sorgu").toString() + "?tel={deger}&ad={ad_soyad}&x={bilinmeyen}",
            basliklar = "X-Api-Key: gizli\nX-Ad: {ad_soyad}", hedefler = listOf(RuleTarget("sonuc.sehir", "ek_sehir")),
        )
        val r = runner.run(rule, mapOf("telefon" to "+90 555&1", "ad_soyad" to "Ali Veli"))
        assertTrue(r.error, r.ok)
        assertEquals(mapOf("ek_sehir" to "İzmir"), r.values)
        val req = server.takeRequest()
        assertEquals("GET", req.method)
        assertEquals("+90 555&1", req.requestUrl!!.queryParameter("tel"))
        assertEquals("Ali Veli", req.requestUrl!!.queryParameter("ad"))
        assertEquals("{bilinmeyen}", req.requestUrl!!.queryParameter("x"))
        assertEquals("gizli", req.getHeader("X-Api-Key"))
        assertEquals("Ali Veli", req.getHeader("X-Ad"))
    }

    @Test
    fun `POST govdesinde deger JSON icin kacislanir`() {
        server.enqueue(MockResponse().setBody("tamam"))
        val rule = ApiRule(
            id = "1", ad = "t", kaynak = "ad_soyad", metot = "POST", url = server.url("/kayit").toString(),
            govde = """{"ad":"{deger}"}""", hedefler = listOf(RuleTarget("", "ek_x")),
        )
        val r = runner.run(rule, mapOf("ad_soyad" to "A \"B\"\nC"))
        assertTrue(r.ok)
        assertEquals("tamam", r.values["ek_x"])
        val req = server.takeRequest()
        assertTrue(req.getHeader("Content-Type")!!.startsWith("application/json"))
        assertEquals("""{"ad":"A \"B\"\nC"}""", req.body.readUtf8())
    }

    @Test
    fun `form govdesinde deger kodlanir`() {
        server.enqueue(MockResponse().setBody("ok"))
        val rule = ApiRule(id = "1", ad = "t", kaynak = "telefon", metot = "POST", url = server.url("/f").toString(), govde = "tel={deger}&a=1", hedefler = listOf(RuleTarget("", "ek_x")))
        assertTrue(runner.run(rule, mapOf("telefon" to "5 5&5")).ok)
        assertEquals("tel=5%205%265&a=1", server.takeRequest().body.readUtf8())
    }

    @Test
    fun `hatalar sonuc olarak doner`() {
        server.enqueue(MockResponse().setResponseCode(500).setBody("patladi"))
        val rule = ApiRule(id = "1", ad = "t", url = server.url("/").toString(), hedefler = listOf(RuleTarget("", "ek_x")))
        val r = runner.run(rule, emptyMap())
        assertFalse(r.ok)
        assertEquals(500, r.status)
        assertEquals("patladi", r.body)

        assertFalse(runner.run(rule.copy(url = "ftp://x"), emptyMap()).ok)

        server.enqueue(MockResponse().setBody("""{"a":1}"""))
        val missing = runner.run(rule.copy(hedefler = listOf(RuleTarget("b", "ek_x"))), emptyMap())
        assertFalse(missing.ok)
        assertEquals(200, missing.status)
    }

    @Test
    fun `tek istekle birden fazla kutu doldurulur`() {
        val body = """{"ok":true,"data":[{"XXX":"12334567","XXX2":"1245772"}],"meta":{"has_more":false}}"""
        val rule = ApiRule(
            id = "1", ad = "t", kaynak = "telefon", url = server.url("/telefonno/").toString() + "{deger}/?key=k",
            hedefler = listOf(RuleTarget("data[0].XXX", "ek_a"), RuleTarget("data[0].XXX2", "ek_b")),
        )
        server.enqueue(MockResponse().setBody(body))
        val r = runner.run(rule, mapOf("telefon" to "0550000000"))
        assertTrue(r.error, r.ok)
        assertEquals(listOf("ek_a" to "12334567", "ek_b" to "1245772"), r.values.toList())
        assertEquals("/telefonno/0550000000/?key=k", server.takeRequest().path)
        assertEquals(1, server.requestCount)

        // Alanlardan biri yanıtta yoksa hiçbir kutuya yazılmaz
        server.enqueue(MockResponse().setBody("""{"ok":true,"data":[{"XXX":"1"}]}"""))
        val eksik = runner.run(rule, mapOf("telefon" to "0550000000"))
        assertFalse(eksik.ok)
        assertTrue(eksik.values.isEmpty())
        assertTrue(eksik.error!!.contains("data[0].XXX2"))
    }

    @Test
    fun `yanittaki alanlar secilebilir yollarla listelenir`() {
        val nesne = """{"ok":true,"data":{"ADI":"MEHMET","SOYADI":"GÜLER","bos":null,"a.b":"x"},"meta":{"n":3}}"""
        val alanlar = tekiller(ApiRunner.alanlar(nesne))
        assertEquals(
            mapOf("ok" to "true", "data.ADI" to "MEHMET", "data.SOYADI" to "GÜLER", "data.bos" to "", "meta.n" to "3"),
            alanlar,
        )
        // Listelenen her yol extract ile aynı değeri verir
        alanlar.forEach { (yol, deger) -> assertEquals(deger, ApiRunner.extract(nesne, yol)) }

        val dizi = """{"data":[{"XXX":"1","XXX2":"2"},{"XXX":"3"}],"liste":[1,2,3,4,5,6,7]}"""
        val d = tekiller(ApiRunner.alanlar(dizi))
        assertEquals("1", d["data[0].XXX"])
        assertEquals("2", d["data[0].XXX2"])
        assertEquals("3", d["data[1].XXX"])
        assertEquals("5", d["liste[4]"])
        assertFalse(d.containsKey("liste[5]"))
        d.forEach { (yol, deger) -> assertEquals(deger, ApiRunner.extract(dizi, yol)) }

        assertEquals(mapOf("[0].a" to "x"), tekiller(ApiRunner.alanlar("""[{"a":"x"}]""")))
        assertTrue(ApiRunner.alanlar("duz metin").isEmpty())
        assertTrue(ApiRunner.alanlar("42").isEmpty())
        assertTrue(ApiRunner.alanlar("<html>").isEmpty())
        assertEquals(3, ApiRunner.alanlar(dizi, limit = 3).size)

        // Nesne ve diziler de seçilebilir; kendi alanlarından önce gelir
        val hepsi = ApiRunner.alanlar(nesne)
        val gruplar = hepsi.filter { it.grup }.map { it.yol }.toSet()
        assertEquals(setOf("data", "meta"), gruplar)
        assertTrue(hepsi.indexOfFirst { it.yol == "data" } < hepsi.indexOfFirst { it.yol == "data.ADI" })
        hepsi.forEach { assertEquals(it.deger, ApiRunner.extract(nesne, it.yol)) }
        assertEquals(setOf("data", "data[0]", "data[1]", "liste"), ApiRunner.alanlar(dizi).filter { it.grup }.map { it.yol }.toSet())
    }

    private fun tekiller(list: List<YanitAlani>): Map<String, String> = list.filter { !it.grup }.associate { it.yol to it.deger }

    @Test
    fun `nesne secilirse alanlari alt alta yazilir`() {
        val body = """{"ok":true,"data":{"ADI":"MEHMET","SOYADI":"GÜLER","bos":null,"adres":{"il":"İzmir"},"etiket":["a","b"],"kayit":[{"n":1}]}}"""
        assertEquals(
            setOf("ADI = MEHMET", "SOYADI = GÜLER", "bos = ", "adres.il = İzmir", "etiket = a, b", "kayit[0].n = 1"),
            ApiRunner.extract(body, "data").lines().toSet(),
        )
        assertEquals("il = İzmir", ApiRunner.extract(body, "data.adres"))
        assertEquals("a\nb", ApiRunner.extract(body, "data.etiket"))
        // Tekil değerler değişmez
        assertEquals("MEHMET", ApiRunner.extract(body, "data.ADI"))

        // Kayıt listesi: kayıtlar arasında boş satır
        val liste = """{"data":[{"XXX":"1"},{"XXX":"2"}]}"""
        assertEquals("XXX = 1\n\nXXX = 2", ApiRunner.extract(liste, "data"))
        assertEquals("XXX = 1", ApiRunner.extract(liste, "data[0]"))
    }

    @Test
    fun `doldurulmamis hedef satiri atlanir`() {
        val body = """{"data":{"ADI":"MEHMET"}}"""
        val rule = ApiRule(id = "1", hedefler = listOf(RuleTarget(), RuleTarget("data.ADI", "ek_a"), RuleTarget("data.ADI", "")))
        assertEquals(mapOf("ek_a" to "MEHMET", "" to "MEHMET"), ApiRunner.hedefDegerleri(rule, body))
        assertTrue(ApiRunner.hedefDegerleri(ApiRule(id = "2"), body).isEmpty())
    }

    @Test
    fun `sablonla alanlar ayni satirda birlestirilir`() {
        val body = """{"ok":true,"data":{"ADI":"MEHMET","SOYADI":"GÜLER","bos":null,"para":"$1 \\0"}}"""
        assertEquals("MEHMET / GÜLER", ApiRunner.extract(body, "{data.ADI} / {data.SOYADI}"))
        assertEquals("Ad: MEHMET, Soyad: GÜLER", ApiRunner.extract(body, " Ad: { data.ADI }, Soyad: {$.data.SOYADI} "))
        assertEquals("MEHMET /  / true", ApiRunner.extract(body, "{data.ADI} / {data.bos} / {ok}"))
        // Değerdeki özel karakterler olduğu gibi kalır
        assertEquals("$1 \\0!", ApiRunner.extract(body, "{data.para}!"))
        val e = assertThrows(IllegalArgumentException::class.java) { ApiRunner.extract(body, "{data.ADI} / {data.YOK}") }
        assertTrue(e.message!!.contains("\"data.YOK\""))
        assertThrows(IllegalArgumentException::class.java) { ApiRunner.extract("duz metin", "{a}") }

        val rule = ApiRule(id = "1", hedefler = listOf(RuleTarget("data.ADI", "ek_a").yaninaEkle("data.SOYADI")))
        assertEquals(mapOf("ek_a" to "MEHMET / GÜLER"), ApiRunner.hedefDegerleri(rule, body))
    }
}
