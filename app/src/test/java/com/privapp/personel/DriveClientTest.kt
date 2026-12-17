package com.privapp.personel

import com.privapp.personel.data.DriveClient
import com.privapp.personel.data.DriveException
import com.privapp.personel.data.DriveStore
import com.privapp.personel.data.PollResult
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

class DriveClientTest {
    private class MemStore : DriveStore {
        override var clientId = "cid"
        override var clientSecret = "csecret"
        override var refreshToken = ""
        override var folderId = ""
        override var hesap = ""
    }

    private val server = MockWebServer()
    private val store = MemStore()
    private var clock = 1_000_000L
    private lateinit var drive: DriveClient

    @Before
    fun start() {
        server.start()
        val base = server.url("").toString().trimEnd('/')
        drive = DriveClient(
            OkHttpClient(), store,
            DriveClient.Endpoints("$base/device/code", "$base/token", "$base/drive/v3", "$base/upload/drive/v3"),
        ) { clock }
    }

    @After
    fun stop() = server.shutdown()

    private fun json(body: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    @Test
    fun `cihaz kodu akisi ile baglanilir`() {
        server.enqueue(json("""{"device_code":"dc","user_code":"ABCD-EFGH","verification_url":"https://www.google.com/device","expires_in":1800,"interval":5}"""))
        val code = drive.startDeviceFlow()
        assertEquals("ABCD-EFGH", code.userCode)
        assertEquals(5, code.interval)
        val first = server.takeRequest().body.readUtf8()
        assertTrue(first, first.contains("client_id=cid") && first.contains("drive.file"))

        server.enqueue(json("""{"error":"authorization_pending"}""", 428))
        assertEquals(PollResult.Pending, drive.pollOnce(code))
        server.enqueue(json("""{"error":"slow_down"}""", 403))
        assertEquals(PollResult.SlowDown, drive.pollOnce(code))
        server.enqueue(json("""{"access_token":"at1","refresh_token":"rt1","expires_in":3600}"""))
        assertEquals(PollResult.Success, drive.pollOnce(code))
        assertEquals("rt1", store.refreshToken)
        assertTrue(drive.connected)
        // Erişim anahtarı hazır; yeniden istek atılmaz.
        val before = server.requestCount
        assertEquals("at1", drive.token())
        assertEquals(before, server.requestCount)
    }

    @Test
    fun `reddedilen ve suresi dolan kod hata verir`() {
        server.enqueue(json("""{"device_code":"dc","user_code":"X","expires_in":10,"interval":1}"""))
        val code = drive.startDeviceFlow()
        server.enqueue(json("""{"error":"access_denied"}""", 403))
        assertTrue(drive.pollOnce(code) is PollResult.Failed)
        clock += 11_000
        val n = server.requestCount
        assertTrue(drive.pollOnce(code) is PollResult.Failed)
        assertEquals(n, server.requestCount)
    }

    @Test
    fun `anahtar suresi dolunca yenilenir`() {
        store.refreshToken = "rt"
        server.enqueue(json("""{"access_token":"at1","expires_in":3600}"""))
        assertEquals("at1", drive.token())
        assertEquals("at1", drive.token())
        assertEquals(1, server.requestCount)
        clock += 3_590_000
        server.enqueue(json("""{"access_token":"at2","expires_in":3600}"""))
        assertEquals("at2", drive.token())
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("grant_type=refresh_token") && body.contains("refresh_token=rt"))
    }

    @Test
    fun `iptal edilmis izin baglantiyi dusurur`() {
        store.refreshToken = "rt"
        server.enqueue(json("""{"error":"invalid_grant"}""", 400))
        assertThrows(DriveException::class.java) { drive.token() }
        assertFalse(drive.connected)
    }

    @Test
    fun `fotograf yuklenirken klasor bulunur ya da olusturulur`() {
        store.refreshToken = "rt"
        server.enqueue(json("""{"access_token":"at","expires_in":3600}"""))
        server.enqueue(json("""{"files":[]}"""))
        server.enqueue(json("""{"id":"folder1"}"""))
        server.enqueue(json("""{"id":"file1"}"""))
        assertEquals("file1", drive.upload(byteArrayOf(1, 2, 3), "a.jpg"))
        assertEquals("folder1", store.folderId)

        server.takeRequest() // token
        val search = server.takeRequest()
        assertEquals("Bearer at", search.getHeader("Authorization"))
        assertTrue(search.requestUrl!!.queryParameter("q")!!.contains("Personel Fotograflari"))
        val create = server.takeRequest()
        assertTrue(create.body.readUtf8().contains("application/vnd.google-apps.folder"))
        val upload = server.takeRequest()
        assertEquals("multipart", upload.requestUrl!!.queryParameter("uploadType"))
        assertTrue(upload.getHeader("Content-Type")!!.startsWith("multipart/related"))
        val text = upload.body.readUtf8()
        assertTrue(text.contains("\"parents\":[\"folder1\"]") && text.contains("image/jpeg"))

        // İkinci yüklemede klasör yeniden aranmaz.
        server.enqueue(json("""{"id":"file2"}"""))
        assertEquals("file2", drive.upload(byteArrayOf(4), "b.jpg"))
        assertEquals(5, server.requestCount)
    }

    @Test
    fun `silinmis klasor yeniden olusturulur`() {
        store.refreshToken = "rt"
        store.folderId = "eski"
        server.enqueue(json("""{"access_token":"at","expires_in":3600}"""))
        server.enqueue(json("""{"error":{"message":"File not found"}}""", 404))
        server.enqueue(json("""{"files":[{"id":"yeni"}]}"""))
        server.enqueue(json("""{"id":"file1"}"""))
        assertEquals("file1", drive.upload(byteArrayOf(1), "a.jpg"))
        assertEquals("yeni", store.folderId)
    }

    @Test
    fun `401 gelince anahtar yenilenip istek tekrarlanir`() {
        store.refreshToken = "rt"
        server.enqueue(json("""{"access_token":"eski","expires_in":3600}"""))
        server.enqueue(json("""{"error":{"message":"Invalid Credentials"}}""", 401))
        server.enqueue(json("""{"access_token":"yeni","expires_in":3600}"""))
        server.enqueue(MockResponse().setResponseCode(204))
        drive.delete("f1")
        server.takeRequest(); server.takeRequest(); server.takeRequest()
        val retry = server.takeRequest()
        assertEquals("DELETE", retry.method)
        assertEquals("Bearer yeni", retry.getHeader("Authorization"))
    }

    @Test
    fun `hesap bilgisi okunur ve adresler taninir`() {
        store.refreshToken = "rt"
        server.enqueue(json("""{"access_token":"at","expires_in":3600}"""))
        server.enqueue(json("""{"user":{"emailAddress":"a@b.c","displayName":"A"}}"""))
        assertEquals("a@b.c", drive.account())
        assertEquals("a@b.c", store.hesap)
        assertTrue(drive.isDriveUrl(drive.photoUrl("x")))
        assertFalse(drive.isDriveUrl("https://baska.site/drive/v3/files/x"))
    }

    @Test
    fun `baglanmadan islem yapilamaz`() {
        assertThrows(DriveException::class.java) { drive.token() }
        store.clientId = ""
        assertThrows(DriveException::class.java) { drive.startDeviceFlow() }
    }
}
