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

/** Deneme yanıtında seçilebilecek bir alan. [grup] ise birden fazla alanı alt alta içerir. */
data class YanitAlani(val yol: String, val deger: String, val grup: Boolean = false)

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
                val out = try {
                    hedefDegerleri(rule, body)
                } catch (e: Exception) {
                    return ApiResult(false, resp.code, body, error = e.message ?: "Yanıt okunamadı", url = url)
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
         * `ad`, `data.ad`, `sonuclar[0].deger`, `[0].ad`. Yol bir nesneyi ya da diziyi gösteriyorsa
         * (`data`) içindeki alanlar alt alta `AD = değer` satırları olarak döner.
         * `{data.ADI} / {data.SOYADI}` gibi bir şablon yazılırsa alanlar aynı satırda birleştirilir.
         */
        fun extract(body: String, path: String): String {
            val t = path.trim()
            if (RuleTarget.ALAN.containsMatchIn(t)) {
                // Şablon: her {alan} yanıttaki değeriyle değiştirilir, aradaki metin olduğu gibi kalır
                val root = parse(body)
                return RuleTarget.ALAN.replace(t) { m -> select(root, m.groupValues[1].trim()) }
            }
            if (t.removePrefix("$").removePrefix(".").isEmpty()) return body.trim()
            return select(parse(body), t)
        }

        private fun parse(body: String): Any? = try {
            JSONTokener(body).nextValue()
        } catch (e: Exception) {
            throw IllegalArgumentException("Yanıt JSON değil")
        }

        private fun select(root: Any?, path: String): String {
            var cur = root
            for (token in tokenize(path.removePrefix("$").removePrefix("."))) {
                cur = when (token) {
                    is Int -> (cur as? JSONArray)?.opt(token)
                        ?: throw IllegalArgumentException("Yanıtta \"$path\" bulunamadı")

                    else -> (cur as? JSONObject)?.opt(token as String)
                        ?: throw IllegalArgumentException("Yanıtta \"$path\" bulunamadı")
                }
            }
            return bicimle(cur)
        }

        /** Tekil değeri olduğu gibi, nesne ve dizileri alt alta `AD = değer` satırları olarak yazar. */
        private fun bicimle(node: Any?): String = when (node) {
            null, JSONObject.NULL -> ""
            is JSONObject -> ArrayList<String>().also { satirlar(node, "", it) }.joinToString("\n")
            is JSONArray -> {
                val items = (0 until node.length()).map { node.opt(it) }
                // Kayıt listesi: her kaydın satırları, kayıtlar arasında boş satır
                if (items.all(::tekil)) items.joinToString("\n", transform = ::bicimle)
                else items.joinToString("\n\n", transform = ::bicimle)
            }
            else -> node.toString()
        }

        private fun tekil(node: Any?): Boolean = node !is JSONObject && node !is JSONArray

        private fun satirlar(node: Any?, ad: String, out: MutableList<String>) {
            when (node) {
                is JSONObject -> for (k in node.keys()) satirlar(node.opt(k), if (ad.isEmpty()) k else "$ad.$k", out)
                is JSONArray -> {
                    val items = (0 until node.length()).map { node.opt(it) }
                    if (items.all(::tekil)) out.add("$ad = " + items.joinToString(", ", transform = ::bicimle))
                    else items.forEachIndexed { i, v -> satirlar(v, "$ad[$i]", out) }
                }
                else -> out.add("$ad = ${bicimle(node)}")
            }
        }

        /**
         * Kuralın hedefleri için yanıttan değerleri seçer: hedef kutunun anahtarı -> değer.
         * Henüz doldurulmamış (alanı da kutusu da boş) satırlar atlanır.
         */
        fun hedefDegerleri(rule: ApiRule, body: String): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            for (h in rule.hedefler) {
                if (h.hedef.isBlank() && h.yol.isBlank()) continue
                out[h.hedef] = extract(body, h.yol)
            }
            return out
        }

        /**
         * JSON yanıtındaki alanları, [extract] ile seçilebilecek yollarıyla listeler:
         * `data.ADI` -> `MEHMET`, `data[0].XXX` -> `123`. Nesne ve diziler de (`data`) içindekilerin
         * alt alta yazılmış haliyle, kendi alanlarından önce listelenir. Yanıt JSON nesnesi ya da
         * dizisi değilse boş döner. Dizilerin ilk [DIZI_SINIRI] öğesi, en çok [limit] alan listelenir.
         */
        fun alanlar(body: String, limit: Int = 200): List<YanitAlani> {
            val root = try {
                JSONTokener(body).nextValue()
            } catch (e: Exception) {
                return emptyList()
            }
            if (root !is JSONObject && root !is JSONArray) return emptyList()
            val out = ArrayList<YanitAlani>()
            fun walk(node: Any?, path: String) {
                if (out.size >= limit) return
                when (node) {
                    is JSONObject -> {
                        if (path.isNotEmpty() && node.length() > 0) out.add(YanitAlani(path, bicimle(node), grup = true))
                        for (k in node.keys()) {
                            // Yol olarak yazılamayacak alan adları listelenmez
                            if (k.isEmpty() || k != k.trim() || k.startsWith("$") || k.any { it == '.' || it == '[' || it == ']' }) continue
                            walk(node.opt(k), if (path.isEmpty()) k else "$path.$k")
                        }
                    }
                    is JSONArray -> {
                        if (path.isNotEmpty() && node.length() > 0) out.add(YanitAlani(path, bicimle(node), grup = true))
                        for (i in 0 until minOf(node.length(), DIZI_SINIRI)) walk(node.opt(i), "$path[$i]")
                    }
                    else -> out.add(YanitAlani(path, bicimle(node), grup = false))
                }
            }
            walk(root, "")
            return out.take(limit)
        }

        private const val DIZI_SINIRI = 5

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
