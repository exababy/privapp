package com.privapp.personel

import com.privapp.personel.data.ApiRule
import com.privapp.personel.data.ApiRunner
import com.privapp.personel.data.RuleTarget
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
}
