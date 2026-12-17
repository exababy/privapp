package com.privapp.personel.data

import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URLEncoder

data class ApiResult(
    /** İstek başarılı ve tüm hedefler için değer elde edildiyse true. */
    val ok: Boolean,
    val status: Int = 0,
    val body: String = "",
    /** Yazılacak değerler: hedef kutunun anahtarı -> değer (kuraldaki sırayla). */
    val values: Map<String, String> = emptyMap(),
    val error: String? = null,
    /** Gönderilen son adres (test ekranında gösterilir). */
    val url: String = "",
)

/**
 * API kurallarını çalıştırır. Şablonlarda `{deger}` kaynak kutunun değeri,
 * `{ad_soyad}`, `{telefon}`, `{ek_...}` ise ilgili kutunun değeri ile değiştirilir.
 */
class ApiRunner(private val client: OkHttpClient) {

    /** Engelleyici çağrı; IO iş parçacığında çalıştırılmalıdır. */
    fun run(rule: ApiRule, values: Map<String, String>): ApiResult {
        val vars = values + (DEGER to values[rule.kaynak].orEmpty())
        val url = render(rule.url.trim(), vars, Escape.URL)
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return ApiResult(false, error = "Adres http:// veya https:// ile başlamalı", url = url)
        }
        return try {
            val builder = Request.Builder().url(url)
            var contentType: String? = null
            for (line in rule.basliklar.lines()) {
                val i = line.indexOf(':')
                if (i <= 0) continue
                val name = line.substring(0, i).trim()
                val value = render(line.substring(i + 1).trim(), vars, Escape.NONE)
                if (name.isEmpty()) continue
                if (name.equals("Content-Type", ignoreCase = true)) contentType = value else builder.header(name, value)
            }
            val method = rule.metot.uppercase().ifBlank { "GET" }
            if (method == "GET") {
                builder.get()
            } else {
                val raw = rule.govde.trim()
                val ct = contentType ?: if (raw.startsWith("{") || raw.startsWith("[")) JSON_TYPE else FORM_TYPE
                val escape = when {
                    ct.contains("json", ignoreCase = true) -> Escape.JSON
                    ct.contains("x-www-form-urlencoded", ignoreCase = true) -> Escape.URL
                    else -> Escape.NONE
                }
                builder.method(method, render(raw, vars, escape).toRequestBody(ct.toMediaTypeOrNull()))
            }
            client.newCall(builder.build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return ApiResult(false, resp.code, body, error = "Sunucu ${resp.code} yanıtı verdi", url = url)
                }
                val out = LinkedHashMap<String, String>()
                for (h in rule.hedefler) {
                    out[h.hedef] = try {
                        extract(body, h.yol)
                    } catch (e: Exception) {
                        return ApiResult(false, resp.code, body, error = e.message ?: "Yanıt okunamadı", url = url)
                    }
                }
                ApiResult(true, resp.code, body, out, url = url)
            }
        } catch (e: Exception) {
            ApiResult(false, error = e.message ?: e.javaClass.simpleName, url = url)
        }
    }

    enum class Escape { NONE, URL, JSON }

    companion object {
        const val DEGER = "deger"
        private const val JSON_TYPE = "application/json; charset=utf-8"
        private const val FORM_TYPE = "application/x-www-form-urlencoded"
        private val PLACEHOLDER = Regex("\\{([a-z0-9_]+)\\}")

        /** Bilinen `{anahtar}` yer tutucularını değerleriyle değiştirir; bilinmeyenlere dokunmaz. */
        fun render(template: String, vars: Map<String, String>, escape: Escape): String =
            PLACEHOLDER.replace(template) { m ->
                val v = vars[m.groupValues[1]] ?: return@replace m.value
                when (escape) {
                    Escape.NONE -> v
                    Escape.URL -> URLEncoder.encode(v, "UTF-8").replace("+", "%20")
                    Escape.JSON -> JSONObject.quote(v).let { it.substring(1, it.length - 1) }
                }
            }

        /**
         * Yanıttan değer seçer. [path] boşsa yanıtın tamamı döner. Yol örnekleri:
         * `ad`, `data.ad`, `sonuclar[0].deger`, `[0].ad`.
         */
        fun extract(body: String, path: String): String {
            val p = path.trim().removePrefix("$").removePrefix(".")
            if (p.isEmpty()) return body.trim()
            var cur: Any? = try {
                JSONTokener(body).nextValue()
            } catch (e: Exception) {
                throw IllegalArgumentException("Yanıt JSON değil")
            }
            for (token in tokenize(p)) {
                cur = when (token) {
                    is Int -> (cur as? JSONArray)?.opt(token)
                        ?: throw IllegalArgumentException("Yanıtta \"$path\" bulunamadı")

                    else -> (cur as? JSONObject)?.opt(token as String)
                        ?: throw IllegalArgumentException("Yanıtta \"$path\" bulunamadı")
                }
            }
            return if (cur == null || cur == JSONObject.NULL) "" else cur.toString()
        }

        private fun tokenize(path: String): List<Any> {
            val out = ArrayList<Any>()
            for (part in path.split('.')) {
                if (part.isEmpty()) continue
                var rest = part
                val bracket = rest.indexOf('[')
                if (bracket < 0) {
                    out.add(rest)
                    continue
                }
                if (bracket > 0) out.add(rest.substring(0, bracket))
                rest = rest.substring(bracket)
                Regex("\\[(\\d+)]").findAll(rest).forEach { out.add(it.groupValues[1].toInt()) }
            }
            return out
        }
    }
}
