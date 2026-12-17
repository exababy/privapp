package com.privapp.personel.data

import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

/** Drive bağlantı bilgilerinin saklandığı yer (cihazda, şifreli). */
interface DriveStore {
    var clientId: String
    var clientSecret: String
    var refreshToken: String
    var folderId: String
    var hesap: String
}

class DriveException(message: String) : IOException(message)

data class DeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    /** Kodun geçerliliğinin bittiği an (epoch ms). */
    val expiresAt: Long,
    /** Yoklama aralığı (saniye). */
    val interval: Int,
)

sealed interface PollResult {
    data object Pending : PollResult
    data object SlowDown : PollResult
    data object Success : PollResult
    data class Failed(val message: String) : PollResult
}

/**
 * Google Drive istemcisi. Araya başka sunucu girmeden doğrudan Google ile konuşur.
 * Yetkilendirme "TV ve sınırlı girişli cihaz" akışı ile yapılır: uygulama bir kod gösterir,
 * kullanıcı google.com/device adresinde kodu girip izin verir. Yalnızca `drive.file` kapsamı
 * istenir; uygulama sadece kendi yüklediği dosyalara erişebilir.
 */
class DriveClient(
    private val http: OkHttpClient,
    private val store: DriveStore,
    private val ep: Endpoints = Endpoints(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    data class Endpoints(
        val deviceCode: String = "https://oauth2.googleapis.com/device/code",
        val token: String = "https://oauth2.googleapis.com/token",
        val api: String = "https://www.googleapis.com/drive/v3",
        val upload: String = "https://www.googleapis.com/upload/drive/v3",
    )

    private var accessToken: String? = null
    private var accessExpiresAt = 0L

    val connected: Boolean get() = store.refreshToken.isNotEmpty()

    fun photoUrl(fileId: String): String = "${ep.api}/files/$fileId?alt=media"

    /** Bu adres Drive API'sine mi gidiyor? (Yetki başlığı yalnızca bu adreslere eklenir.) */
    fun isDriveUrl(url: String): Boolean = url.startsWith(ep.api + "/") || url.startsWith(ep.upload + "/")

    // ---- Yetkilendirme ----

    fun startDeviceFlow(): DeviceCode {
        requireClient()
        val body = FormBody.Builder()
            .add("client_id", store.clientId.trim())
            .add("scope", SCOPE)
            .build()
        http.newCall(Request.Builder().url(ep.deviceCode).post(body).build()).execute().use { resp ->
            val json = parse(resp)
            if (!resp.isSuccessful) throw DriveException(oauthError(json, resp.code))
            return DeviceCode(
                deviceCode = json.getString("device_code"),
                userCode = json.getString("user_code"),
                verificationUrl = json.optString("verification_url").ifEmpty { "https://www.google.com/device" },
                expiresAt = now() + json.optLong("expires_in", 1800) * 1000,
                interval = json.optInt("interval", 5).coerceAtLeast(1),
            )
        }
    }

    /** Kullanıcı kodu onayladı mı diye bir kez yoklar. */
    fun pollOnce(code: DeviceCode): PollResult {
        if (now() >= code.expiresAt) return PollResult.Failed("Kodun süresi doldu, yeniden deneyin")
        val body = FormBody.Builder()
            .add("client_id", store.clientId.trim())
            .add("client_secret", store.clientSecret.trim())
            .add("device_code", code.deviceCode)
            .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
            .build()
        http.newCall(Request.Builder().url(ep.token).post(body).build()).execute().use { resp ->
            val json = parse(resp)
            if (resp.isSuccessful) {
                val refresh = json.optString("refresh_token")
                if (refresh.isEmpty()) return PollResult.Failed("Google yenileme anahtarı vermedi")
                synchronized(this) {
                    store.refreshToken = refresh
                    store.folderId = ""
                    accessToken = json.optString("access_token").ifEmpty { null }
                    accessExpiresAt = now() + json.optLong("expires_in", 3600) * 1000
                }
                return PollResult.Success
            }
            return when (json.optString("error")) {
                "authorization_pending" -> PollResult.Pending
                "slow_down" -> PollResult.SlowDown
                "access_denied" -> PollResult.Failed("İzin verilmedi")
                "expired_token" -> PollResult.Failed("Kodun süresi doldu, yeniden deneyin")
                else -> PollResult.Failed(oauthError(json, resp.code))
            }
        }
    }

    fun disconnect() = synchronized(this) {
        store.refreshToken = ""
        store.folderId = ""
        store.hesap = ""
        accessToken = null
        accessExpiresAt = 0
    }

    /** Geçerli bir erişim anahtarı döndürür; gerekirse yeniler. */
    @Synchronized
    fun token(force: Boolean = false): String {
        if (!connected) throw DriveException("Google Drive bağlı değil. Ayarlar > Google Drive bölümünden bağlanın.")
        val cached = accessToken
        if (!force && cached != null && now() < accessExpiresAt - 60_000) return cached
        requireClient()
        val body = FormBody.Builder()
            .add("client_id", store.clientId.trim())
            .add("client_secret", store.clientSecret.trim())
            .add("refresh_token", store.refreshToken)
            .add("grant_type", "refresh_token")
            .build()
        http.newCall(Request.Builder().url(ep.token).post(body).build()).execute().use { resp ->
            val json = parse(resp)
            if (!resp.isSuccessful) {
                if (json.optString("error") == "invalid_grant") {
                    store.refreshToken = ""
                    accessToken = null
                    throw DriveException("Google Drive izni sona ermiş. Ayarlardan yeniden bağlanın.")
                }
                throw DriveException(oauthError(json, resp.code))
            }
            val t = json.getString("access_token")
            accessToken = t
            accessExpiresAt = now() + json.optLong("expires_in", 3600) * 1000
            return t
        }
    }

    // ---- Dosya işlemleri ----

    /** Bağlı hesabın e-posta adresi (bağlantı testi olarak da kullanılır). */
    fun account(): String {
        authed { Request.Builder().url("${ep.api}/about?fields=user(emailAddress,displayName)").get() }.use { resp ->
            val json = parse(resp)
            if (!resp.isSuccessful) throw DriveException(apiError(json, resp.code))
            val user = json.optJSONObject("user")
            val name = user?.optString("emailAddress").orEmpty().ifEmpty { user?.optString("displayName").orEmpty() }
            store.hesap = name
            return name
        }
    }

    /** JPEG fotoğrafı uygulamanın Drive klasörüne yükler, dosya kimliğini döndürür. */
    fun upload(bytes: ByteArray, name: String): String {
        repeat(2) { attempt ->
            val folder = ensureFolder()
            val meta = JSONObject().put("name", name).put("parents", org.json.JSONArray().put(folder))
            val body = MultipartBody.Builder()
                .setType("multipart/related".toMediaType())
                .addPart(meta.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .addPart(bytes.toRequestBody("image/jpeg".toMediaType()))
                .build()
            authed {
                Request.Builder().url("${ep.upload}/files?uploadType=multipart&fields=id").post(body)
            }.use { resp ->
                val json = parse(resp)
                if (resp.isSuccessful) return json.getString("id")
                // Klasör Drive'dan silinmişse kimliği unutup bir kez daha dene.
                if (resp.code == 404 && attempt == 0) {
                    store.folderId = ""
                } else {
                    throw DriveException(apiError(json, resp.code))
                }
            }
        }
        throw DriveException("Fotoğraf yüklenemedi")
    }

    fun delete(fileId: String) {
        authed { Request.Builder().url("${ep.api}/files/$fileId").delete() }.use { resp ->
            if (!resp.isSuccessful && resp.code != 404) throw DriveException(apiError(parse(resp), resp.code))
        }
    }

    private fun ensureFolder(): String {
        store.folderId.takeIf { it.isNotEmpty() }?.let { return it }
        val q = "name = '$FOLDER' and mimeType = '$FOLDER_MIME' and trashed = false"
        val url = "${ep.api}/files?spaces=drive&fields=files(id)&q=" + URLEncoder.encode(q, "UTF-8")
        authed { Request.Builder().url(url).get() }.use { resp ->
            val json = parse(resp)
            if (!resp.isSuccessful) throw DriveException(apiError(json, resp.code))
            val files = json.optJSONArray("files")
            if (files != null && files.length() > 0) {
                return files.getJSONObject(0).getString("id").also { store.folderId = it }
            }
        }
        val meta = JSONObject().put("name", FOLDER).put("mimeType", FOLDER_MIME)
        authed {
            Request.Builder().url("${ep.api}/files?fields=id")
                .post(meta.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
        }.use { resp ->
            val json = parse(resp)
            if (!resp.isSuccessful) throw DriveException(apiError(json, resp.code))
            return json.getString("id").also { store.folderId = it }
        }
    }

    /** Yetki başlığıyla istek atar; 401 gelirse anahtarı yenileyip bir kez daha dener. */
    private fun authed(build: () -> Request.Builder): Response {
        val first = http.newCall(build().header("Authorization", "Bearer ${token()}").build()).execute()
        if (first.code != 401) return first
        first.close()
        return http.newCall(build().header("Authorization", "Bearer ${token(force = true)}").build()).execute()
    }

    private fun requireClient() {
        if (store.clientId.isBlank() || store.clientSecret.isBlank()) {
            throw DriveException("Önce Google istemci kimliği ve istemci gizli anahtarını girin.")
        }
    }

    private fun parse(resp: Response): JSONObject = try {
        JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
    } catch (_: Exception) {
        JSONObject()
    }

    private fun oauthError(json: JSONObject, code: Int): String {
        val desc = json.optString("error_description").ifEmpty { json.optString("error") }
        return when (json.optString("error")) {
            "invalid_client" -> "İstemci kimliği veya gizli anahtar hatalı (invalid_client)"
            "unauthorized_client" -> "Bu istemci türü desteklenmiyor. \"TV'ler ve sınırlı girişli cihazlar\" türünde istemci oluşturun."
            else -> if (desc.isNotEmpty()) "Google: $desc" else "Google $code hatası verdi"
        }
    }

    private fun apiError(json: JSONObject, code: Int): String {
        val msg = json.optJSONObject("error")?.optString("message").orEmpty()
        return if (msg.isNotEmpty()) "Drive: $msg" else "Drive $code hatası verdi"
    }

    companion object {
        const val SCOPE = "https://www.googleapis.com/auth/drive.file"
        const val FOLDER = "Personel Fotograflari"
        private const val FOLDER_MIME = "application/vnd.google-apps.folder"
    }
}
